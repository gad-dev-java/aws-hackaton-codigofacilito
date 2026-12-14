package com.pasoclaro.worker.persistence;

import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.session.Session;
import com.pasoclaro.worker.application.DocumentEventParser.Event;
import com.pasoclaro.worker.config.WorkerProperties;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.worker.persistence.WorkerValues.*;

/** Conditional documentary updates never rewrite answers, revisions, exports or usage. */
@Repository @Profile("lambda")
public class DocumentJobRepository {
    private final DynamoDbClient db;
    private final String table;
    private final JsonMapper json;
    private final Clock clock;
    private final Supplier<UUID> ids;
    private final WorkerProperties config;
    public DocumentJobRepository(DynamoDbClient db,@Value("${pasoclaro.table-name:${storage.dynamodb.table-name}}") String table,
            JsonMapper json,Clock clock,Supplier<UUID> ids,WorkerProperties config){
        this.db=db;this.table=table;this.json=json;this.clock=clock;this.ids=ids;this.config=config;
    }
    public record Claim(InputDocument document,int slot,String owner){
        @Override public String toString(){return "Claim[documentId="+document.documentId()+",slot="+slot+"]";}
    }
    public static Map<String,AttributeValue> key(UUID id,String sort){return Map.of("PK",value("SESSION#"+id),"SK",value(sort));}
    public Map<String,AttributeValue> raw(UUID id,String sort){return db.getItem(b->b.tableName(table).key(key(id,sort)).consistentRead(true)).item();}
    private <T> T decode(Map<String,AttributeValue> raw,Class<T> type){
        if(raw.isEmpty())return null;
        var plain=plainMap(raw);plain.remove("PK");plain.remove("SK");return json.convertValue(plain,type);
    }
    public InputDocument document(UUID session,UUID document){return decode(raw(session,"DOC#"+document),InputDocument.class);}
    private Session active(Event event){
        var control=db.getItem(b->b.tableName(table).key(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"))).consistentRead(true)).item();
        if(control.isEmpty() || control.get("enabled")==null || !Boolean.TRUE.equals(control.get("enabled").bool()))return null;
        var raw=raw(event.sessionId(),"META");
        if(raw.isEmpty() || !"ACTIVE".equals(raw.get("accessState").s())
                || Long.parseLong(raw.get("expiresAt").n())<=clock.instant().getEpochSecond())return null;
        var session=decode(raw,Session.class);
        return "UPLOAD".equals(session.inputMode()) && session.activeDocument()!=null
                && event.documentId().equals(session.activeDocument().documentId())?session:null;
    }
    public boolean current(InputDocument document,String owner){
        var event=new Event(document.sessionId(),document.documentId(),document.uploadKey(),document.original().versionId(),document.original().sizeBytes());
        var session=active(event);var actual=document(document.sessionId(),document.documentId());
        return session!=null && actual!=null && Objects.equals(owner,actual.leaseOwner()) && actual.leaseUntil()!=null
                && actual.leaseUntil().isAfter(clock.instant()) && actual.deadlineAt().isAfter(clock.instant())
                && !actual.status().terminal() && Objects.equals(actual.original().versionId(),document.original().versionId());
    }
    private boolean eligible(InputDocument d,Event event,String assetHash,String profileHash){
        return d!=null && d.sessionId().equals(event.sessionId()) && d.documentId().equals(event.documentId())
                && d.uploadKey().equals(event.key()) && d.templateAssetHash().equals(assetHash)
                && d.recognitionProfileHash().equals(profileHash) && d.deadlineAt().isAfter(clock.instant())
                && d.expiresAt()>clock.instant().getEpochSecond() && !d.status().terminal()
                && (d.original()==null || d.original().versionId().equals(event.versionId()))
                && (d.leaseUntil()==null || !d.leaseUntil().isAfter(clock.instant()));
    }
    private Instant next(Instant previous){return clock.instant().isAfter(previous)?clock.instant():previous.plusMillis(1);}
    public Optional<Claim> claim(Event event,String assetHash,String profileHash){
        String owner=ids.get().toString();
        for(int retry=0;retry<4;retry++){
            var session=active(event);if(session==null)return Optional.empty();
            var before=document(event.sessionId(),event.documentId());
            if(!eligible(before,event,assetHash,profileHash))return Optional.empty();
            if(before.original()==null){
                var bound=before.toBuilder().original(new ObjectReference(event.key(),event.versionId(),null,event.sizeBytes()))
                    .status(DocumentStatus.QUEUED).updatedAt(next(before.updatedAt())).build();
                if(!writePair(session,before,bound,List.of()))continue;
                before=bound;session=active(event);if(session==null)return Optional.empty();
            }
            for(int slot=1;slot<=config.compute().documentProcessor().logicalProcessingSlots();slot++){
                var now=clock.instant();
                var claimed=before.toBuilder().status(DocumentStatus.ANALYZING).leaseOwner(owner)
                    .leaseUntil(now.plusSeconds(config.compute().documentProcessor().claimLeaseSeconds()))
                    .updatedAt(next(before.updatedAt())).build();
                int chosen=slot;
                var reserve=TransactWriteItem.builder().update(b->b.tableName(table)
                    .key(Map.of("PK",value("CONTROL#WORKER"),"SK",value("SLOT#"+chosen)))
                    .updateExpression("SET #owner=:owner, documentId=:doc, leaseUntil=:until")
                    .conditionExpression("attribute_not_exists(leaseUntil) OR leaseUntil<=:now")
                    .expressionAttributeNames(Map.of("#owner","owner"))
                    .expressionAttributeValues(Map.of(":owner",value(owner),":doc",value(event.documentId().toString()),
                        ":until",value(claimed.leaseUntil().getEpochSecond()),":now",value(now.getEpochSecond())))).build();
                if(writePair(session,before,claimed,List.of(reserve)))return Optional.of(new Claim(claimed,chosen,owner));
            }
            var fresh=active(event);var actual=document(event.sessionId(),event.documentId());
            if(fresh==null || !eligible(actual,event,assetHash,profileHash))return Optional.empty();
            if(fresh.stateVersionValue()!=session.stateVersionValue() || !actual.updatedAt().equals(before.updatedAt()))continue;
            var failed=actual.toBuilder().status(DocumentStatus.FAILED)
                .problem(new DocumentProblem("ANALYSIS_FAILED","No hay capacidad disponible. Puedes volver a intentar.",true,List.of("RETRY_ANALYSIS","CHOOSE_FILE","USE_EXAMPLE")))
                .updatedAt(next(actual.updatedAt())).build();
            if(writePair(fresh,actual,failed,List.of()))return Optional.empty();
        }
        return Optional.empty();
    }
    public TransactWriteItem replace(InputDocument before,InputDocument after){
        var attrs=new LinkedHashMap<>(attributeMap(json.convertValue(after,new TypeReference<Map<String,Object>>(){})));
        if(json.writeValueAsBytes(after).length>16384)throw new IllegalArgumentException("Documento demasiado grande");
        attrs.putAll(key(after.sessionId(),"DOC#"+after.documentId()));
        return TransactWriteItem.builder().put(b->b.tableName(table).item(attrs)
            .conditionExpression("updatedAt=:updated AND #status=:status AND original=:original AND leaseOwner=:owner AND leaseUntil=:lease")
            .expressionAttributeNames(Map.of("#status","status"))
            .expressionAttributeValues(Map.of(":updated",value(before.updatedAt().toString()),":status",value(before.status().name()),
                ":original",value(json.convertValue(before.original(),Object.class)),":owner",value(before.leaseOwner()),
                ":lease",value(before.leaseUntil()==null?null:before.leaseUntil().toString())))).build();
    }
    public Optional<Claim> transition(Claim claim,java.util.function.UnaryOperator<InputDocument> change,
            PreparedGuide.Reference reference,FormTemplateVersion template){
        for(int attempt=0;attempt<5;attempt++){
            var current=document(claim.document().sessionId(),claim.document().documentId());
            if(current==null || !current(current,claim.owner()))return Optional.empty();
            var event=new Event(current.sessionId(),current.documentId(),current.uploadKey(),current.original().versionId(),current.original().sizeBytes());
            var session=active(event);if(session==null)return Optional.empty();
            var changed=change.apply(current);
            if(!current.documentId().equals(changed.documentId()) || !current.sessionId().equals(changed.sessionId())
                    || !current.uploadKey().equals(changed.uploadKey()) || !current.original().versionId().equals(changed.original().versionId())
                    || !current.original().key().equals(changed.original().key()) || current.expiresAt()!=changed.expiresAt()
                    || !current.deadlineAt().equals(changed.deadlineAt()))throw new IllegalArgumentException("Transición cambia identidad documental");
            if(changed.status()==DocumentStatus.READY && (reference==null || !"READY".equals(reference.status())
                    || !"GENERATED".equals(reference.origin()) || !changed.documentId().equals(reference.documentId())
                    || !Objects.equals(changed.guideContextHash(),reference.contextHash()) || reference.contextHash()==null
                    || changed.recognizedSources()==null || changed.recognizedSources().size()!=6))throw new IllegalArgumentException("Guía incompleta");
            var after=changed.toBuilder().updatedAt(next(current.updatedAt())).build();
            if(after.status().terminal())after=after.toBuilder().leaseOwner(null).leaseUntil(null).build();
            if(writePair(session,current,after,List.of(),reference,template))return Optional.of(new Claim(after,claim.slot(),claim.owner()));
        }
        return Optional.empty();
    }
    private boolean writePair(Session before,InputDocument old,InputDocument after,List<TransactWriteItem> extra){
        return writePair(before,old,after,extra,null,null);
    }
    private boolean writePair(Session before,InputDocument old,InputDocument after,List<TransactWriteItem> extra,
            PreparedGuide.Reference ready,FormTemplateVersion template){
        var guide=ready!=null?ready:new PreparedGuide.Reference(after.status().terminal()?"FAILED":"WAITING",null,null,null,null,after.documentId());
        String step="PREPARATION",field=null;
        if(ready!=null && "READY".equals(ready.status())){
            var session=before.toBuilder().activeDocument(after.summary()).guide(ready).build();
            var progress=FormProgress.calculate(session,Objects.requireNonNull(template));
            step=progress.currentStep();field=progress.currentFieldId();
        }
        var values=new LinkedHashMap<String,AttributeValue>();
        values.put(":doc",value(json.convertValue(after.summary(),Object.class)));
        values.put(":guide",value(json.convertValue(guide,Object.class)));
        values.put(":next",value(before.stateVersionValue()+1));values.put(":updated",value(next(before.updatedAt()).toString()));
        values.put(":active",value("ACTIVE"));values.put(":now",value(clock.instant().getEpochSecond()));
        values.put(":id",value(after.documentId().toString()));values.put(":step",value(step));values.put(":none",value(field));
        String version=before.stateVersion()==null?"attribute_not_exists(#version)":"#version=:previous";
        if(before.stateVersion()!=null)values.put(":previous",value(before.stateVersion()));
        var meta=TransactWriteItem.builder().update(b->b.tableName(table).key(key(before.sessionId(),"META"))
            .updateExpression("SET activeDocument=:doc, guide=:guide, #version=:next, updatedAt=:updated, currentStep=:step, currentFieldId=:none")
            .conditionExpression("("+version+") AND accessState=:active AND expiresAt>:now AND activeDocument.documentId=:id")
            .expressionAttributeNames(Map.of("#version","stateVersion")).expressionAttributeValues(values)).build();
        var actions=new ArrayList<TransactWriteItem>();actions.add(meta);actions.add(replace(old,after));actions.addAll(extra);
        try{db.transactWriteItems(b->b.transactItems(actions));return true;}catch(TransactionCanceledException conflict){return false;}
    }
    /** Exact late versions only. A retained first version is kept for explicit retry. */
    public boolean discardLate(Event event){
        for(int attempt=0;attempt<4;attempt++){
            var meta=raw(event.sessionId(),"META");
            if(meta.isEmpty())return true;
            boolean revoked="REVOKED".equals(meta.get("accessState").s());
            if(revoked){
                if(meta.get("cleanupState")==null || !"COMPLETE".equals(meta.get("cleanupState").s()))return true;
                boolean legacy=!meta.containsKey("stateVersion");
                long version=legacy?0:Long.parseLong(meta.get("stateVersion").n());
                var params=new LinkedHashMap<String,AttributeValue>();
                params.put(":revoked",value("REVOKED"));params.put(":complete",value("COMPLETE"));params.put(":partial",value("PARTIAL"));params.put(":next",value(version+1));
                if(!legacy)params.put(":old",value(version));
                try{
                    db.updateItem(b->b.tableName(table).key(key(event.sessionId(),"META"))
                        .updateExpression("SET cleanupState=:partial, stateVersion=:next")
                        .conditionExpression("accessState=:revoked AND cleanupState=:complete AND "+(legacy?"attribute_not_exists(stateVersion)":"stateVersion=:old"))
                        .expressionAttributeValues(params));
                    return true;
                }catch(ConditionalCheckFailedException race){continue;}
            }
            if(Long.parseLong(meta.get("expiresAt").n())<=clock.instant().getEpochSecond())return true;
            var doc=document(event.sessionId(),event.documentId());
            if(doc==null)return true;
            if(doc.original()!=null)return !event.versionId().equals(doc.original().versionId());
            var summary=meta.get("activeDocument");
            boolean active="UPLOAD".equals(meta.get("inputMode").s()) && summary!=null && summary.hasM()
                && event.documentId().toString().equals(summary.m().get("documentId").s());
            return !active || !doc.deadlineAt().isAfter(clock.instant());
        }
        throw new IllegalStateException("No se pudo registrar limpieza tardía");
    }
    public void release(Claim claim){
        try{db.updateItem(b->b.tableName(table).key(Map.of("PK",value("CONTROL#WORKER"),"SK",value("SLOT#"+claim.slot())))
                .updateExpression("REMOVE #owner, documentId, leaseUntil").conditionExpression("#owner=:owner AND documentId=:doc")
                .expressionAttributeNames(Map.of("#owner","owner")).expressionAttributeValues(Map.of(":owner",value(claim.owner()),
                    ":doc",value(claim.document().documentId().toString()))));}
        catch(ConditionalCheckFailedException superseded){/* A newer owner retains the slot. */}
    }
}
