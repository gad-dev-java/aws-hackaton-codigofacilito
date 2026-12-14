package com.pasoclaro.api.application;
import com.pasoclaro.api.config.*;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.*;
import com.pasoclaro.api.web.dto.*;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
@Service
public class DocumentService {
    private final DynamoSessionRepository sessions;
    private final DocumentRepository documents;
    private final DemoControlRepository limits;
    private final SessionService service;
    private final IntentSupport intents;
    private final UploadAuthorizer authorizer;
    private final TemplateRepository templates;
    private final RecognitionProfileRepository profiles;
    private final DemoProperties config;
    private final Clock clock;
    private final ServiceIds ids;
    private final PrivateObjectStore objects;
    private final DocumentStatusProjector projector;
    public DocumentService(DynamoSessionRepository sessions,DocumentRepository documents,DemoControlRepository limits,
            SessionService service,IntentSupport intents,UploadAuthorizer authorizer,TemplateRepository templates,
            RecognitionProfileRepository profiles,DemoProperties config,Clock clock,ServiceIds ids,PrivateObjectStore objects,DocumentStatusProjector projector){
        this.sessions=sessions;this.documents=documents;this.limits=limits;this.service=service;this.intents=intents;
        this.authorizer=authorizer;this.templates=templates;this.profiles=profiles;this.config=config;this.clock=clock;this.ids=ids;this.objects=objects;this.projector=projector;
    }
    public record Authorized(UUID documentId,S3PostPolicySigner.Authorization upload,SessionSnapshotResponse session){
        @Override public String toString(){return "Authorized[documentId="+documentId+"]";}
    }
    public IntentSupport.Reply authorize(UUID id,DocumentRequests.Upload request,String rawKey){
        UUID key=intents.key(rawKey);
        String hash=intents.hash("POST","/sessions/"+id+"/upload",request);
        for(int attempt=0;attempt<2;attempt++){
            var before=sessions.active(id);
            var existing=intents.existing(before,key,hash);
            if(existing.isPresent())return intents.completed(existing.get());
            service.requireMutations();
            UUID active=before.activeDocument()==null?null:before.activeDocument().documentId();
            if(!Objects.equals(active,request.expectedDocumentId()))throw ApiException.of(409,"DOCUMENT_CONFLICT","Hay otra captura activa. Revisa el avance antes de cambiarla.");
            if(before.usage().documentCount()>=config.documents().maxAttemptsPerSession())throw ApiException.quota("SESSION");
            if(limits.current().analysisAttempts()>=config.limits().cumulativeDemo().maxAnalysisAttempts())throw ApiException.quota("DEMO");
            var now=clock.instant();
            if(before.exportLease()!=null && before.exportLease().leaseUntil()>now.getEpochSecond())throw intents.pending();
            UUID docId=ids.next();
            String ext=switch(request.contentType()){case "application/pdf"->"pdf";case "image/jpeg"->"jpg";case "image/png"->"png";default->throw new IllegalArgumentException("Tipo no admitido");};
            String uploadKey="uploads/"+id+"/"+docId+"/original."+ext;
            var grant=authorizer.authorize(uploadKey,request.contentType(),request.fileSizeBytes(),Instant.ofEpochSecond(before.expiresAt()));
            var document=InputDocument.builder().sessionId(id).documentId(docId).templateId(before.templateId()).templateVersion(before.templateVersion())
                .templateAssetHash(templates.pdfAssetHash()).recognitionProfileHash(profiles.hash()).fileName(request.fileName())
                .contentType(request.contentType()).declaredSizeBytes(request.fileSizeBytes()).uploadKey(uploadKey).uploadExpiresAt(grant.expiresAt())
                .dispatch("NONE").status(DocumentStatus.AWAITING_UPLOAD).createdAt(now).updatedAt(now)
                .deadlineAt(now.plusSeconds(config.compute().documentProcessor().jobDeadlineSeconds())).expiresAt(before.expiresAt()).build();
            var after=sessions.advance(before,service.withProgress(before.toBuilder().inputMode("UPLOAD").activeDocument(document.summary())
                .guide(new PreparedGuide.Reference("WAITING",null,null,null,null,docId))
                .usage(new Session.Usage(before.usage().confirmedWrites(),before.usage().exportGenerations(),before.usage().documentCount()+1)).build()));
            var reply=intents.success(key,hash,201,new Authorized(docId,grant,service.snapshot(after)),before.expiresAt(),false);
            var complete=new IdempotentIntent(reply.idempotencyKey(),reply.requestHash(),reply.status(),reply.leaseOwner(),reply.leaseUntil(),
                reply.responseStatus(),reply.body(),reply.generationReserved(),reply.expiresAt(),new IdempotentIntent.DocumentOperation(docId,true,null));
            try{
                sessions.transact(List.of(sessions.compareAndSet(before,after),documents.create(document),limits.reserveAnalysis(),
                    sessions.putIntent(id,complete,"attribute_not_exists(PK)",Map.of(),Map.of())));
                return intents.reply(complete);
            }catch(TransactionCanceledException race){
                var fresh=sessions.active(id);
                var replay=intents.existing(fresh,key,hash);
                if(replay.isPresent())return intents.completed(replay.get());
                service.requireMutations();
                if(limits.current().analysisAttempts()>=config.limits().cumulativeDemo().maxAnalysisAttempts())throw ApiException.quota("DEMO");
                if(attempt==1)throw intents.pending();
            }
        }
        throw intents.pending();
    }
    public IntentSupport.Reply retry(UUID id,DocumentRequests.Retry request,String rawKey){
        UUID key=intents.key(rawKey);
        String hash=intents.hash("POST","/sessions/"+id+"/analysis/retry",request);
        for(int attempt=0;attempt<3;attempt++){
            var before=sessions.active(id);var existing=intents.existing(before,key,hash);
            if(existing.isPresent()){
                if("COMPLETED".equals(existing.get().status()))return intents.completed(existing.get());
                return dispatch(id,existing.get(),false);
            }
            service.requireMutations();
            if(before.activeDocument()==null || !before.activeDocument().documentId().equals(request.expectedDocumentId()))throw conflict();
            var source=documents.get(id,request.expectedDocumentId()).orElseThrow(()->ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
            if(!id.equals(source.sessionId()))throw conflict();
            source=projector.effective(source);
            var now=clock.instant();
            if(source.leaseUntil()!=null && source.leaseUntil().isAfter(now))throw inProgress();
            if(!source.status().terminal())throw inProgress();
            var retained=source.original()!=null?source.original():source.retainedSource();
            if(source.status()!=DocumentStatus.FAILED || source.problem()==null || !source.problem().retryable() || retained==null)
                throw ApiException.of(409,"ANALYSIS_NOT_RETRYABLE","Elige otra captura o usa el ejemplo para continuar.");
            if(!retained.key().startsWith("uploads/"+id+"/"))throw conflict();
            if(before.usage().documentCount()>=config.documents().maxAttemptsPerSession())throw ApiException.quota("SESSION");
            if(limits.current().analysisAttempts()>=config.limits().cumulativeDemo().maxAnalysisAttempts())throw ApiException.quota("DEMO");
            if(before.exportLease()!=null && before.exportLease().leaseUntil()>now.getEpochSecond())throw intents.pending();
            UUID destination=UUID.nameUUIDFromBytes((id+":"+key+":analysis").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String ext=source.contentType().equals("application/pdf")?"pdf":source.contentType().equals("image/png")?"png":"jpg";
            String destinationKey="uploads/"+id+"/"+destination+"/original."+ext;
            String fingerprint=ObjectHashes.sha256((id+"\\n"+retained.key()+"\\n"+retained.versionId()+"\\n"+destination+"\\n"+hash).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var target=InputDocument.builder().sessionId(id).documentId(destination).templateId(before.templateId()).templateVersion(before.templateVersion())
                .templateAssetHash(templates.pdfAssetHash()).recognitionProfileHash(profiles.hash()).fileName(source.fileName()).contentType(source.contentType())
                .declaredSizeBytes(retained.sizeBytes()).uploadKey(destinationKey).uploadExpiresAt(now).retainedSource(retained).dispatch("PENDING")
                .copyFingerprint(fingerprint).status(DocumentStatus.QUEUED).createdAt(now).updatedAt(now)
                .deadlineAt(now.plusSeconds(config.compute().documentProcessor().jobDeadlineSeconds())).expiresAt(before.expiresAt()).build();
            var after=sessions.advance(before,service.withProgress(before.toBuilder().inputMode("UPLOAD").activeDocument(target.summary())
                .guide(new PreparedGuide.Reference("WAITING",null,null,null,null,destination))
                .usage(new Session.Usage(before.usage().confirmedWrites(),before.usage().exportGenerations(),before.usage().documentCount()+1)).build()));
            var pending=new IdempotentIntent(key,hash,"IN_PROGRESS",ids.next().toString(),now.plusSeconds(config.http().idempotencyLeaseSeconds()).getEpochSecond(),
                0,null,false,before.expiresAt(),new IdempotentIntent.DocumentOperation(destination,true,fingerprint));
            try{
                sessions.transact(List.of(sessions.compareAndSet(before,after),documents.create(target),limits.reserveAnalysis(),
                    sessions.putIntent(id,pending,"attribute_not_exists(PK)",Map.of(),Map.of())));
                return dispatch(id,pending,true);
            }catch(TransactionCanceledException race){
                if(attempt==2){
                    var fresh=sessions.active(id);var replay=intents.existing(fresh,key,hash);
                    if(replay.isPresent())return "COMPLETED".equals(replay.get().status())?intents.completed(replay.get()):dispatch(id,replay.get(),false);
                    service.requireMutations();
                    if(limits.current().analysisAttempts()>=config.limits().cumulativeDemo().maxAnalysisAttempts())throw ApiException.quota("DEMO");
                    throw intents.pending();
                }
            }
        }
        throw intents.pending();
    }
    private ApiException conflict(){return ApiException.of(409,"DOCUMENT_CONFLICT","Hay otra captura activa. Revisa el avance antes de cambiarla.");}
    private ApiException inProgress(){return new ApiException(409,"REQUEST_IN_PROGRESS","La captura todavía se está procesando. Consulta su estado antes de reintentar.",true,null,null,null);}
    private Duration copyRemaining(long end){
        long nanos=end-System.nanoTime();
        if(nanos<=0)throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
        return Duration.ofNanos(nanos);
    }
    private boolean transientCopy(RuntimeException error){
        return error instanceof software.amazon.awssdk.core.exception.SdkClientException
            || error instanceof software.amazon.awssdk.core.exception.SdkServiceException sdk && (sdk.isThrottlingException() || sdk.statusCode()>=500);
    }
    private IdempotentIntent renewDispatch(UUID id,Session before,IdempotentIntent pending){
        service.requireMutations();
        var renewed=new IdempotentIntent(pending.idempotencyKey(),pending.requestHash(),"IN_PROGRESS",ids.next().toString(),
            clock.instant().plusSeconds(config.http().idempotencyLeaseSeconds()).getEpochSecond(),0,null,false,pending.expiresAt(),pending.documentOperation());
        sessions.transact(List.of(sessions.compareAndSet(before,sessions.advance(before,before)),
            sessions.putIntent(id,renewed,"#status=:pending AND leaseOwner=:owner AND leaseUntil=:lease AND requestHash=:hash",
                Map.of(":pending",com.pasoclaro.api.persistence.DynamoValues.value("IN_PROGRESS"),":owner",com.pasoclaro.api.persistence.DynamoValues.value(pending.leaseOwner()),
                    ":lease",com.pasoclaro.api.persistence.DynamoValues.value(pending.leaseUntil()),":hash",com.pasoclaro.api.persistence.DynamoValues.value(pending.requestHash())),
                Map.of("#status","status"))));
        return renewed;
    }
    private IntentSupport.Reply dispatch(UUID id,IdempotentIntent pending,boolean mayCopy){
        var before=sessions.active(id);
        var current=sessions.intent(id,pending.idempotencyKey()).orElseThrow(()->ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
        if("COMPLETED".equals(current.status()))return intents.completed(current);
        pending=current;service.requireMutations();
        var operation=pending.documentOperation();
        if(operation==null)throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
        var target=documents.get(id,operation.documentId()).orElseThrow(()->ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
        if(!id.equals(target.sessionId()) || !Objects.equals(operation.copyFingerprint(),target.copyFingerprint()) || target.retainedSource()==null
            || !target.retainedSource().key().startsWith("uploads/"+id+"/"))throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
        if(before.activeDocument()==null || !before.activeDocument().documentId().equals(target.documentId()))return finishDispatch(id,pending,null,null);
        if("CONFIRMED".equals(target.dispatch()) || "FAILED".equals(target.dispatch()))return finishDispatch(id,pending,target.dispatch(),target.problem());
        if(!target.deadlineAt().isAfter(clock.instant()))return finishDispatch(id,pending,"FAILED",dispatchProblem(true));
        long end=System.nanoTime()+Duration.ofSeconds(config.limits().outbound().apiTotalDeadlineSeconds()).toNanos();
        var source=target.retainedSource();
        var proof=objects.completedCopy(source.key(),source.versionId(),target.uploadKey(),target.copyFingerprint(),copyRemaining(end));
        if(proof.isPresent())return finishDispatch(id,pending,"CONFIRMED",null);
        if(!mayCopy){
            if(pending.leaseUntil()>clock.instant().getEpochSecond())throw intents.pending();
            try{pending=renewDispatch(id,before,pending);}catch(TransactionCanceledException race){throw intents.pending();}
        }
        for(int attempt=1;attempt<=config.limits().outbound().maxApplicationAttempts();attempt++){
            var access=sessions.active(id);
            if(access.activeDocument()==null || !access.activeDocument().documentId().equals(target.documentId()))return finishDispatch(id,pending,null,null);
            try{
                objects.copyVersion(source.key(),source.versionId(),target.uploadKey(),target.copyFingerprint(),copyRemaining(end));
                return finishDispatch(id,pending,"CONFIRMED",null);
            }catch(RuntimeException error){
                // A copy can have committed even when the response was lost. Reconcile before another Copy.
                try{
                    if(objects.completedCopy(source.key(),source.versionId(),target.uploadKey(),target.copyFingerprint(),copyRemaining(end)).isPresent())
                        return finishDispatch(id,pending,"CONFIRMED",null);
                }catch(ApiException exhausted){throw exhausted;}
                catch(RuntimeException unavailable){throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");}
                boolean retryable=transientCopy(error);
                if(!retryable || attempt>=config.limits().outbound().maxApplicationAttempts())return finishDispatch(id,pending,"FAILED",dispatchProblem(retryable));
                Duration wait=Duration.ofMillis(config.limits().outbound().backoffBaseMilliseconds());
                if(copyRemaining(end).compareTo(wait)<=0)throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
                try{Thread.sleep(wait);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");}

            }
        }
        throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
    }
    private DocumentProblem dispatchProblem(boolean retryable){
        return new DocumentProblem("ANALYSIS_DISPATCH_FAILED","No pudimos iniciar el nuevo análisis. Tu avance confirmado se conserva.",retryable,
            retryable?List.of("RETRY_ANALYSIS","CHOOSE_FILE","USE_EXAMPLE"):List.of("CHOOSE_FILE","USE_EXAMPLE"));
    }

    private IntentSupport.Reply finishDispatch(UUID id,IdempotentIntent pending,String dispatch,DocumentProblem problem){
        for(int attempt=0;attempt<4;attempt++){
            var before=sessions.active(id);
            var remembered=sessions.intent(id,pending.idempotencyKey()).orElseThrow(()->ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
            if("COMPLETED".equals(remembered.status()))return intents.completed(remembered);
            pending=remembered;
            var operation=pending.documentOperation();
            var target=documents.get(id,operation.documentId()).orElseThrow(()->ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
            boolean current=before.activeDocument()!=null && before.activeDocument().documentId().equals(target.documentId());
            var after=before;InputDocument changed=null;
            if(current && dispatch!=null){
                String outcome=target.original()!=null?"CONFIRMED":dispatch;
                var builder=target.toBuilder().dispatch(outcome).updatedAt(clock.instant().isAfter(target.updatedAt())?clock.instant():target.updatedAt().plusMillis(1));
                if("FAILED".equals(outcome) && !target.status().terminal())builder.status(DocumentStatus.FAILED).problem(problem).leaseOwner(null).leaseUntil(null);
                changed=builder.build();
                var reference=changed.status()==DocumentStatus.FAILED && changed.problem()!=null
                    ?new PreparedGuide.Reference("FAILED",null,null,null,null,target.documentId()):before.guide();
                after=service.withProgress(before.toBuilder().activeDocument(changed.summary()).guide(reference).build());
            }
            after=sessions.advance(before,after);
            var complete=new IdempotentIntent(pending.idempotencyKey(),pending.requestHash(),"COMPLETED",null,0,202,
                intents.success(pending.idempotencyKey(),pending.requestHash(),202,service.snapshot(after),pending.expiresAt(),false).body(),false,
                pending.expiresAt(),pending.documentOperation());
            var actions=new ArrayList<software.amazon.awssdk.services.dynamodb.model.TransactWriteItem>();
            actions.add(sessions.compareAndSet(before,after));
            if(changed!=null)actions.add(documents.replace(target,changed));
            actions.add(sessions.putIntent(id,complete,"#status=:pending AND leaseOwner=:owner AND leaseUntil=:lease AND requestHash=:hash",
                Map.of(":pending",com.pasoclaro.api.persistence.DynamoValues.value("IN_PROGRESS"),
                    ":owner",com.pasoclaro.api.persistence.DynamoValues.value(pending.leaseOwner()),":lease",com.pasoclaro.api.persistence.DynamoValues.value(pending.leaseUntil()),
                    ":hash",com.pasoclaro.api.persistence.DynamoValues.value(pending.requestHash())),Map.of("#status","status")));
            try{sessions.transact(actions);return intents.reply(complete);}
            catch(TransactionCanceledException race){if(attempt==3)throw intents.pending();}
        }
        throw intents.pending();
    }

    public IntentSupport.Reply example(UUID id,DocumentRequests.Example request,String rawKey){
        UUID key=intents.key(rawKey);
        String hash=intents.hash("POST","/sessions/"+id+"/example",request);
        for(int attempt=0;attempt<3;attempt++){
            var before=sessions.active(id);var existing=intents.existing(before,key,hash);
            if(existing.isPresent())return intents.completed(existing.get());
            service.requireMutations();
            UUID active=before.activeDocument()==null?null:before.activeDocument().documentId();
            if(!Objects.equals(active,request.expectedDocumentId()))throw conflict();
            var after=sessions.advance(before,service.withProgress(before.toBuilder().inputMode("EXAMPLE").activeDocument(null)
                .guide(service.guideReference()).build()));
            var complete=intents.success(key,hash,200,service.snapshot(after),before.expiresAt(),false);
            try{
                sessions.transact(List.of(sessions.compareAndSet(before,after),sessions.putIntent(id,complete,"attribute_not_exists(PK)",Map.of(),Map.of())));
                return intents.reply(complete);
            }catch(TransactionCanceledException race){
                if(attempt==2){
                    var fresh=sessions.active(id);var replay=intents.existing(fresh,key,hash);
                    if(replay.isPresent())return intents.completed(replay.get());
                    throw intents.pending();
                }
            }
        }
        throw intents.pending();
    }

}
