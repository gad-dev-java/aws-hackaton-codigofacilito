package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.api.web.dto.SessionRequests.Save;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.PreparedGuide;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.*;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.s3.model.S3Exception;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.api.persistence.DynamoValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class RetryAnalysisIT {
    @Autowired TemplateRepository templates;
    @Autowired SessionService sessions;@Autowired AnswerService answers;@Autowired DocumentService service;
    @MockitoSpyBean DynamoSessionRepository repo;
    @Autowired DocumentRepository documents;@Autowired DemoControlRepository controls;@Autowired DynamoDbClient db;@Autowired JsonMapper json;
    @MockitoSpyBean PrivateObjectStore objects;@MockitoBean Clock clock;
    Instant now=Instant.parse("2026-12-13T12:00:00Z");
    @BeforeEach void fixed(){when(clock.instant()).thenReturn(now);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    record Source(UUID session,InputDocument document){}
    Source failed(){
        UUID id=sessions.create().session().sessionId();
        answers.save(id,"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString());
        byte[] bytes=templates.bytes("form.pdf");
        service.authorize(id,new DocumentRequests.Upload("demo.pdf","application/pdf",(long)bytes.length,null),UUID.randomUUID().toString());
        var before=repo.active(id);var doc=documents.get(id,before.activeDocument().documentId()).orElseThrow();
        var object=objects.put(doc.uploadKey(),bytes,"application/pdf");
        doc=doc.toBuilder().original(new ObjectReference(object.key(),object.versionId(),object.sha256(),object.sizeBytes())).status(DocumentStatus.FAILED)
            .problem(new DocumentProblem("ANALYSIS_FAILED","Controlled transient failure",true,List.of("RETRY_ANALYSIS","CHOOSE_FILE","USE_EXAMPLE"))).build();
        var row=new LinkedHashMap<>(attributeMap(json.convertValue(doc,new TypeReference<Map<String,Object>>(){})));row.putAll(DynamoSessionRepository.key(id,"DOC#"+doc.documentId()));
        db.putItem(b->b.tableName(repo.tableName()).item(row));
        var after=sessions.withProgress(before.toBuilder().activeDocument(doc.summary()).guide(new PreparedGuide.Reference("FAILED",null,null,null,null,doc.documentId())).build());
        repo.transact(List.of(repo.compareAndSet(before,repo.advance(before,after))));return new Source(id,doc);
    }
    UUID destination(IntentSupport.Reply reply){return UUID.fromString(json.readTree(reply.body()).get("source").get("document").get("documentId").asText());}
    IntentSupport.Reply retry(Source source,String key){return service.retry(source.session(),new DocumentRequests.Retry(source.document().documentId()),key);}
    void code(Runnable call,String code){assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo(code));}
    @Test void retryCopiesExactRetainedVersionOnceAndPreservesAnswersRevisionAndExpiry(){
        var source=failed();var before=repo.active(source.session());long global=controls.current().analysisAttempts();String key=UUID.randomUUID().toString();
        var response=retry(source,key);assertThat(response.status()).isEqualTo(202);
        var target=documents.get(source.session(),destination(response)).orElseThrow();
        assertThat(target.documentId()).isEqualTo(UUID.nameUUIDFromBytes((source.session()+":"+key+":analysis").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(target.retainedSource()).isEqualTo(source.document().original());assertThat(target.dispatch()).isEqualTo("CONFIRMED");
        assertThat(target.status()).isEqualTo(DocumentStatus.QUEUED);assertThat(target.original()).isNull();
        var copy=objects.latest(target.uploadKey()).orElseThrow();
        assertThat(objects.read(copy.key(),copy.versionId())).isEqualTo(objects.read(source.document().original().key(),source.document().original().versionId()));
        assertThat(repo.active(source.session()).answers()).isEqualTo(before.answers());
        assertThat(repo.active(source.session()).revision()).isEqualTo(before.revision());assertThat(repo.active(source.session()).expiresAt()).isEqualTo(before.expiresAt());
        assertThat(repo.active(source.session()).usage().documentCount()).isEqualTo(2);assertThat(controls.current().analysisAttempts()).isEqualTo(global+1);
        var replay=retry(source,key);assertThat(replay.body()).isEqualTo(response.body());assertThat(replay.replayed()).isTrue();
        assertThat(controls.current().analysisAttempts()).isEqualTo(global+1);
        code(()->retry(source,UUID.randomUUID().toString()),"DOCUMENT_CONFLICT");
        code(()->service.retry(source.session(),new DocumentRequests.Retry(target.documentId()),key),"IDEMPOTENCY_KEY_REUSED");
    }
    @Test void lostCopyResponseIsReconciledWithoutAnotherCopyOrReservation(){
        var source=failed();String key=UUID.randomUUID().toString();
        doAnswer(call->{call.callRealMethod();throw SdkClientException.create("controlled lost response");})
            .when(objects).copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
        var response=retry(source,key);assertThat(response.status()).isEqualTo(202);
        assertThat(documents.get(source.session(),destination(response)).orElseThrow().dispatch()).isEqualTo("CONFIRMED");
        verify(objects).copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
        assertThat(repo.active(source.session()).usage().documentCount()).isEqualTo(2);
    }
    @Test void interruptionAfterCopyCanCompleteDuringExistingIntentLeaseWithoutRecopy(){
        var source=failed();String key=UUID.randomUUID().toString();var crashed=new AtomicBoolean();
        doAnswer(call->{
            List<TransactWriteItem> actions=call.getArgument(0);
            boolean complete=actions.stream().filter(a->a.put()!=null).map(a->a.put().item()).anyMatch(row->
                row.get("SK")!=null && row.get("SK").s().startsWith("IDEMP#") && "COMPLETED".equals(row.get("status").s()));
            if(complete && !crashed.getAndSet(true))throw new AssertionError("controlled interruption before final commit");
            return call.callRealMethod();
        }).when(repo).transact(anyList());
        assertThatThrownBy(()->retry(source,key)).isInstanceOf(AssertionError.class);
        assertThat(repo.intent(source.session(),UUID.fromString(key)).orElseThrow().status()).isEqualTo("IN_PROGRESS");
        var response=retry(source,key);assertThat(response.status()).isEqualTo(202);
        assertThat(repo.active(source.session()).usage().documentCount()).isEqualTo(2);
        verify(objects).copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
    }
    @Test void interruptedBeforeCopyWaitsForLeaseThenReusesSameDestinationAndReservation(){
        var source=failed();String key=UUID.randomUUID().toString();var first=new AtomicBoolean(true);
        doAnswer(call->{if(first.getAndSet(false))throw new AssertionError("controlled interruption before Copy");return call.callRealMethod();})
            .when(objects).copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
        assertThatThrownBy(()->retry(source,key)).isInstanceOf(AssertionError.class);
        UUID id=repo.intent(source.session(),UUID.fromString(key)).orElseThrow().documentOperation().documentId();
        code(()->retry(source,key),"IDEMPOTENCY_IN_PROGRESS");
        when(clock.instant()).thenReturn(now.plusSeconds(36));
        var response=retry(source,key);assertThat(destination(response)).isEqualTo(id);
        assertThat(repo.active(source.session()).usage().documentCount()).isEqualTo(2);
    }
    @Test void fatalCopyFailureClosesIntentAndDoesNotLoseConfirmedProgress(){
        var source=failed();var before=repo.active(source.session());String key=UUID.randomUUID().toString();
        doThrow(S3Exception.builder().statusCode(403).message("PRIVATE IAM DETAIL").build()).when(objects)
            .copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
        var response=retry(source,key);var target=documents.get(source.session(),destination(response)).orElseThrow();
        assertThat(target.status()).isEqualTo(DocumentStatus.FAILED);assertThat(target.dispatch()).isEqualTo("FAILED");
        assertThat(target.problem().code()).isEqualTo("ANALYSIS_DISPATCH_FAILED");assertThat(target.problem().retryable()).isFalse();
        assertThat(response.body()).doesNotContain("PRIVATE IAM DETAIL");
        assertThat(repo.intent(source.session(),UUID.fromString(key)).orElseThrow().status()).isEqualTo("COMPLETED");
        assertThat(repo.active(source.session()).answers()).isEqualTo(before.answers());assertThat(repo.active(source.session()).expiresAt()).isEqualTo(before.expiresAt());
    }
    @Test void laterUploadVersionCannotReplaceTheExactRetainedVersionUsedForRetry(){
        var source=failed();var exact=source.document().original();
        var late=objects.put(source.document().uploadKey(),"LATE_DIFFERENT_VERSION".getBytes(),"application/pdf");
        assertThat(late.versionId()).isNotEqualTo(exact.versionId());
        var response=retry(source,UUID.randomUUID().toString());
        var destination=documents.get(source.session(),destination(response)).orElseThrow();
        var copied=objects.latest(destination.uploadKey()).orElseThrow();
        assertThat(objects.read(copied.key(),copied.versionId())).isEqualTo(objects.read(exact.key(),exact.versionId()));
        assertThat(destination.retainedSource().versionId()).isEqualTo(exact.versionId());
    }
    @Test void crossSessionOriginalIsRejectedBeforeCopyOrAnotherReservation(){
        var source=failed();var before=repo.active(source.session());long global=controls.current().analysisAttempts();
        var bad=source.document().toBuilder().original(new ObjectReference("uploads/"+UUID.randomUUID()+"/"+UUID.randomUUID()+"/original.pdf",
            "foreign-version","a".repeat(64),100)).build();
        var row=new LinkedHashMap<>(attributeMap(json.convertValue(bad,new TypeReference<Map<String,Object>>(){})));
        row.putAll(DynamoSessionRepository.key(source.session(),"DOC#"+bad.documentId()));
        db.putItem(b->b.tableName(repo.tableName()).item(row));
        code(()->retry(new Source(source.session(),bad),UUID.randomUUID().toString()),"DOCUMENT_CONFLICT");
        assertThat(repo.active(source.session()).usage()).isEqualTo(before.usage());
        assertThat(controls.current().analysisAttempts()).isEqualTo(global);
        verify(objects,never()).copyVersion(anyString(),anyString(),anyString(),anyString(),any(Duration.class));
    }
}
