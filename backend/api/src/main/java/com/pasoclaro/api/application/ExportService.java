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
    private final PdfService pdf;
    private final PrivateObjectStore objects;
    private final DemoProperties config;
    private final Clock clock;
    public ExportService(DynamoSessionRepository repository,SessionService sessions,IntentSupport intents,
            SessionResponseMapper mapper,PdfService pdf,PrivateObjectStore objects,DemoProperties config,Clock clock) {
        this.repository=repository;this.sessions=sessions;this.intents=intents;this.mapper=mapper;
        this.pdf=pdf;this.objects=objects;this.config=config;this.clock=clock;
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
            if(before.revision()!=request.expectedRevision()) throw ApiException.conflict(before.revision());
            if(!sessions.snapshot(before).progress().canExport())
                throw ApiException.of(422,"FORM_INCOMPLETE","Completa las cinco preguntas obligatorias antes de descargar.");
            var now=clock.instant();
            if(existing.isPresent() && existing.get().leaseUntil()>now.getEpochSecond()) throw intents.pending();
            if(before.hasCurrentExport()) {
                var completed=intents.success(key,hash,200,mapper.export(before,before.export()),before.expiresAt(),
                        existing.map(IdempotentIntent::generationReserved).orElse(false));
                try {
                    repository.transact(List.of(repository.compareAndSet(before,before),
                            repository.putIntent(id,completed,intentCondition(existing),intentValues(existing),intentNames(existing))));
                    return intents.reply(completed);
                } catch(TransactionCanceledException e) { if(attempt==1)throw intents.pending(); else continue; }
            }
            if(before.exportLease()!=null && before.exportLease().leaseUntil()>now.getEpochSecond()) throw intents.pending();
            boolean counted=existing.map(IdempotentIntent::generationReserved).orElse(false);
            if(!counted && before.usage().exportGenerations()>=config.limits().maxExportGenerationsPerSession())
                throw ApiException.quota("SESSION");
            UUID exportId=UUID.nameUUIDFromBytes((id+":"+key).getBytes(StandardCharsets.UTF_8));
            String objectKey="exports/"+id+"/"+exportId+".pdf";
            String owner=UUID.randomUUID().toString();
            long until=now.plusSeconds(config.http().idempotencyLeaseSeconds()).getEpochSecond();
            reserved=before.toBuilder().updatedAt(now)
                    .exportLease(new Session.ExportLease(owner,until,before.revision(),exportId,objectKey))
                    .usage(new Session.Usage(before.usage().confirmedWrites(),before.usage().exportGenerations()+(counted?0:1))).build();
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
            var lease=reserved.exportLease();
            var object=objects.latest(lease.objectKey()).orElseGet(() ->
                    objects.put(lease.objectKey(),pdf.render(repository.active(id).answers(),lease.revision()),"application/pdf"));
            var current=repository.active(id);
            if(current.revision()!=lease.revision()) throw ApiException.conflict(current.revision());
            if(current.exportLease()==null || !lease.owner().equals(current.exportLease().owner())
                    || current.exportLease().leaseUntil()<=clock.instant().getEpochSecond()) throw intents.pending();
            if(object.sizeBytes()>config.http().binaryResponseMaxBytes()) throw ApiException.unavailable("EXPORT_UNAVAILABLE");
            var export=new Export(lease.exportId(),current.revision(),object.key(),object.versionId(),object.sizeBytes(),
                    object.sha256(),clock.instant(),Instant.ofEpochSecond(current.expiresAt()),"READY");
            var after=sessions.withProgress(current.toBuilder().export(export).exportLease(null).updatedAt(clock.instant()).build());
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
        var export=session.export();
        if(export==null || !export.exportId().equals(exportId)) {
            if(objects.latest("exports/"+id+"/"+exportId+".pdf").isPresent())
                throw ApiException.of(409,"EXPORT_OUTDATED","Este PDF corresponde a una revisión anterior. Genera uno actualizado.");
            throw ApiException.of(404,"EXPORT_NOT_FOUND","No se encontró este documento.");
        }
        if(!session.hasCurrentExport()) throw ApiException.of(409,"EXPORT_OUTDATED","Revisa las respuestas y genera un PDF actualizado.");
        byte[] bytes=objects.read(export.objectKey(),export.versionId());
        var current=repository.active(id);
        if(current.revision()!=export.revision()) throw ApiException.of(409,"EXPORT_OUTDATED","Las respuestas cambiaron. Genera un PDF actualizado.");
        if(bytes.length!=export.sizeBytes() || bytes.length>config.http().binaryResponseMaxBytes()
                || !ObjectHashes.sha256(bytes).equals(export.sha256())) throw ApiException.unavailable("EXPORT_UNAVAILABLE");
        return bytes;
    }
}
