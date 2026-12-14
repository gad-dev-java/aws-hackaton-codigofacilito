package com.pasoclaro.api.application;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.pdf.PdfService;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.*;
import com.pasoclaro.api.web.dto.SessionRequests.ExportRequest;
import com.pasoclaro.common.session.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import static com.pasoclaro.api.persistence.DynamoValues.value;

@Service
public class ExportService {
    private final DynamoSessionRepository repository;
    private final SessionService sessions;
    private final IntentSupport intents;
    private final SessionResponseMapper mapper;
    private final TemplateRepository templates;
    private final PdfService pdf;
    private final PrivateObjectStore objects;
    private final DemoProperties config;
    private final Clock clock;
    private final ServiceIds ids;
    public ExportService(DynamoSessionRepository repository,SessionService sessions,IntentSupport intents,
            SessionResponseMapper mapper,TemplateRepository templates,PdfService pdf,PrivateObjectStore objects,DemoProperties config,Clock clock,ServiceIds ids) {
        this.repository=repository;this.sessions=sessions;this.intents=intents;this.mapper=mapper;
        this.templates=templates;this.pdf=pdf;this.objects=objects;this.config=config;this.clock=clock;this.ids=ids;
    }
    public IntentSupport.Reply export(UUID id,ExportRequest request,String rawKey) {
        UUID key=intents.key(rawKey);
        String hash=intents.hash("POST","/sessions/"+id+"/export",request);
        Session reserved=null;
        IdempotentIntent pending=null;
        for(int attempt=0;attempt<2;attempt++) {
            var before=repository.active(id);
            var existing=intents.existing(before,key,hash);
            if(existing.isPresent() && "COMPLETED".equals(existing.get().status())) return intents.completed(existing.get());
            sessions.requireMutations();
            sessions.requireReady(before);
            if(before.revision()!=request.expectedRevision()) throw ApiException.conflict(before.revision());
            validateAnswers(before);
            var now=clock.instant();
            if(existing.isPresent() && existing.get().leaseUntil()>now.getEpochSecond()) throw intents.pending();
            if(before.hasCurrentExport(templates.pdfAssetHash())) {
                var completed=intents.success(key,hash,200,mapper.export(before,before.export()),before.expiresAt(),
                        existing.map(IdempotentIntent::generationReserved).orElse(false));
                try {
                    repository.transact(List.of(repository.compareAndSet(before,repository.advance(before,before)),
                            repository.putIntent(id,completed,intentCondition(existing),intentValues(existing),intentNames(existing))));
                    return intents.reply(completed);
                } catch(TransactionCanceledException e) { if(attempt==1)throw intents.pending(); else continue; }
            }
            if(before.exportLease()!=null && before.exportLease().leaseUntil()>now.getEpochSecond()) throw intents.pending();
            boolean counted=existing.map(IdempotentIntent::generationReserved).orElse(false);
            if(!counted && before.usage().exportGenerations()>=config.limits().maxExportGenerationsPerSession())
                throw ApiException.quota("SESSION");
            UUID exportId=UUID.nameUUIDFromBytes((id+":"+key+":"+templates.pdfAssetHash()).getBytes(StandardCharsets.UTF_8));
            String objectKey="exports/"+id+"/"+exportId+".pdf";
            String owner=ids.next().toString();
            long until=now.plusSeconds(config.http().idempotencyLeaseSeconds()).getEpochSecond();
            reserved=before.toBuilder().updatedAt(now)
                    .exportLease(new Session.ExportLease(owner,until,before.revision(),exportId,objectKey))
                    .usage(before.usage().withExportGeneration(!counted)).build();
            reserved=repository.advance(before,reserved);
            pending=new IdempotentIntent(key,hash,"PENDING",owner,until,0,null,true,before.expiresAt());
            try {
                repository.transact(List.of(repository.compareAndSet(before,reserved),
                        repository.putIntent(id,pending,intentCondition(existing),intentValues(existing),intentNames(existing))));
                break;
            } catch(TransactionCanceledException e) {
                reserved=null;pending=null;
                if(attempt==1)throw intents.pending();
            }
        }
        if(reserved==null || pending==null) throw intents.pending();
        try {
            sessions.requireReady(repository.active(id));
            var lease=reserved.exportLease();
            var object=objects.latest(lease.objectKey()).orElseGet(() ->
                    objects.put(lease.objectKey(),pdf.render(repository.active(id).answers(),lease.revision()),"application/pdf"));
            var current=repository.active(id);
            sessions.requireReady(current);
            if(current.revision()!=lease.revision()) throw ApiException.conflict(current.revision());
            if(current.exportLease()==null || !lease.owner().equals(current.exportLease().owner())
                    || current.exportLease().leaseUntil()<=clock.instant().getEpochSecond()) throw intents.pending();
            if(object.sizeBytes()>config.http().binaryResponseMaxBytes()) throw ApiException.unavailable("EXPORT_UNAVAILABLE");
            var export=new Export(lease.exportId(),current.revision(),object.key(),object.versionId(),object.sizeBytes(),
                    object.sha256(),clock.instant(),Instant.ofEpochSecond(current.expiresAt()),"READY",templates.pdfAssetHash());
            var after=sessions.withProgress(current.toBuilder().export(export).exportLease(null).updatedAt(clock.instant()).build());
            after=repository.advance(current,after);
            var completed=intents.success(key,hash,200,mapper.export(after,export),after.expiresAt(),true);
            repository.transact(List.of(repository.compareAndSet(current,after),
                    repository.putIntent(id,completed,"#state=:pending AND leaseOwner=:owner AND leaseUntil>:now AND requestHash=:hash",
                            Map.of(":pending",value("PENDING"),":owner",value(lease.owner()),":now",value(clock.instant().getEpochSecond()),":hash",value(hash)),
                            Map.of("#state","status"))));
            return intents.reply(completed);
        } catch(TransactionCanceledException e) {
            var fresh=repository.active(id);
            var recorded=intents.existing(fresh,key,hash);
            if(recorded.isPresent() && "COMPLETED".equals(recorded.get().status())) return intents.completed(recorded.get());
            if(fresh.revision()!=request.expectedRevision()) throw ApiException.conflict(fresh.revision());
            throw intents.pending();
        } catch(ApiException e) { throw e; }
        catch(Exception e) { throw ApiException.unavailable("EXPORT_UNAVAILABLE"); }
    }
    private void validateAnswers(Session session) {
        var template=templates.template();
        var errors=new ArrayList<ApiProblem.FieldError>();
        for(var field:template.fields()) {
            var answer=session.answers().get(field.id());
            if(answer==null && !field.required()) continue;
            var checked=templates.validator().validate(template,field.id(),answer==null?null:answer.value());
            if(!checked.valid()) {
                errors.add(new ApiProblem.FieldError(field.id(),"/answers/"+field.id(),checked.code(),checked.message()));
            } else if(answer==null || !answer.confirmed() || !field.id().equals(answer.fieldId())
                    || !Objects.equals(checked.value(),answer.value()) || !checked.displayValue().equals(answer.displayValue())) {
                errors.add(new ApiProblem.FieldError(field.id(),"/answers/"+field.id(),"INCONSISTENT_ANSWER",
                        "Revisa y confirma esta respuesta antes de generar el PDF."));
            }
        }
        if(!errors.isEmpty()) throw new ApiException(422,"VALIDATION_ERROR",
                "Revisa las respuestas indicadas antes de generar el PDF.",false,null,null,errors);
    }
    private String intentCondition(Optional<IdempotentIntent> existing) {
        return existing.isEmpty()?"attribute_not_exists(PK)":"#state=:pending AND leaseOwner=:owner AND leaseUntil=:until AND requestHash=:hash";
    }
    private Map<String,software.amazon.awssdk.services.dynamodb.model.AttributeValue> intentValues(Optional<IdempotentIntent> existing) {
        return existing.map(i -> Map.of(":pending",value("PENDING"),":owner",value(i.leaseOwner()),
                ":until",value(i.leaseUntil()),":hash",value(i.requestHash()))).orElse(Map.of());
    }
    private Map<String,String> intentNames(Optional<IdempotentIntent> existing) {
        return existing.isEmpty()?Map.of():Map.of("#state","status");
    }
    public byte[] content(UUID id,UUID exportId) {
        var session=repository.active(id);
        sessions.requireReady(session);
        var export=session.export();
        if(export==null || !export.exportId().equals(exportId)) {
            if(objects.latest("exports/"+id+"/"+exportId+".pdf").isPresent())
                throw ApiException.of(409,"EXPORT_OUTDATED","Este PDF corresponde a una revisión anterior. Genera uno actualizado.");
            throw ApiException.of(404,"EXPORT_NOT_FOUND","No se encontró este documento.");
        }
        if(!session.hasCurrentExport(templates.pdfAssetHash())) throw ApiException.of(409,"EXPORT_OUTDATED","Revisa las respuestas y genera un PDF actualizado.");
        byte[] bytes=objects.readBounded(export.objectKey(),export.versionId(),config.http().binaryResponseMaxBytes());
        var current=repository.active(id);
        sessions.requireReady(current);
        if(current.revision()!=export.revision() || !current.hasCurrentExport(templates.pdfAssetHash())) throw ApiException.of(409,"EXPORT_OUTDATED","Las respuestas cambiaron. Genera un PDF actualizado.");
        if(bytes.length!=export.sizeBytes() || bytes.length>config.http().binaryResponseMaxBytes()
                || !ObjectHashes.sha256(bytes).equals(export.sha256())) throw ApiException.unavailable("EXPORT_UNAVAILABLE");
        return bytes;
    }
}
