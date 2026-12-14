package com.pasoclaro.worker.persistence;

import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.*;
import com.pasoclaro.worker.application.DocumentEventParser;
import com.pasoclaro.worker.application.DocumentEventParser.Event;
import com.pasoclaro.worker.config.WorkerProperties;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification;
import java.net.URI;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.worker.persistence.WorkerValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentClaimIT {
    DynamoDbClient db;DocumentJobRepository repo;String table;
    JsonMapper json=JsonMapper.builder().build();
    AtomicReference<Instant> now=new AtomicReference<>(Instant.parse("2026-12-13T12:00:00Z"));
    Clock clock;
    @BeforeEach void setup(){
        db=DynamoDbClient.builder().region(Region.US_EAST_2).endpointOverride(URI.create("http://127.0.0.1:8000"))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local","local")))
            .httpClient(UrlConnectionHttpClient.create()).build();
        table="pasoclaro-worker-test-"+UUID.randomUUID();
        db.createTable(b->b.tableName(table).billingMode(BillingMode.PAY_PER_REQUEST)
            .attributeDefinitions(AttributeDefinition.builder().attributeName("PK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("SK").attributeType(ScalarAttributeType.S).build())
            .keySchema(KeySchemaElement.builder().attributeName("PK").keyType(KeyType.HASH).build(),
                KeySchemaElement.builder().attributeName("SK").keyType(KeyType.RANGE).build()));
        db.putItem(b->b.tableName(table).item(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"),"enabled",value(true))));
        var config=mock(WorkerProperties.class,RETURNS_DEEP_STUBS);
        when(config.compute().documentProcessor().logicalProcessingSlots()).thenReturn(2);
        when(config.compute().documentProcessor().claimLeaseSeconds()).thenReturn(110);
        clock=mock(Clock.class);when(clock.instant()).thenAnswer(x->now.get());
        repo=new DocumentJobRepository(db,table,json,clock,UUID::randomUUID,config);
    }
    @AfterEach void cleanup(){db.deleteTable(b->b.tableName(table));db.close();}
    void put(UUID id,String sort,Object record){
        var item=new LinkedHashMap<>(attributeMap(json.convertValue(record,new TypeReference<Map<String,Object>>(){})));
        item.putAll(DocumentJobRepository.key(id,sort));db.putItem(b->b.tableName(table).item(item));
    }
    Event fixture(){
        UUID session=UUID.randomUUID(),document=UUID.randomUUID();
        String key="uploads/"+session+"/"+document+"/original.pdf";var time=now.get();
        var doc=InputDocument.builder().sessionId(session).documentId(document).templateId("taller-demo").templateVersion("v1")
            .templateAssetHash("a".repeat(64)).recognitionProfileHash("b".repeat(64)).fileName("demo.pdf").contentType("application/pdf")
            .declaredSizeBytes(100).uploadKey(key).uploadExpiresAt(time.plusSeconds(60)).dispatch("NONE")
            .status(DocumentStatus.AWAITING_UPLOAD).createdAt(time).updatedAt(time).deadlineAt(time.plusSeconds(300))
            .expiresAt(time.plusSeconds(86400).getEpochSecond()).build();
        var answers=new LinkedHashMap<String,Answer>();answers.put("nombreCompleto",new Answer("nombreCompleto","Ana Demo","Ana Demo",true,1,time));
        var meta=Session.builder().sessionId(session).accessState("ACTIVE").tokenHash("private-test").createdAt(time).updatedAt(time)
            .expiresAt(doc.expiresAt()).templateId("taller-demo").templateVersion("v1").inputMode("UPLOAD").activeDocument(doc.summary())
            .guide(new PreparedGuide.Reference("WAITING",null,null,null,null,document)).revision(1).stateVersion(0L)
            .answers(answers).usage(new Session.Usage(1,2,1)).currentStep("PREPARATION").build();
        put(session,"META",meta);put(session,"DOC#"+document,doc);
        return new Event(session,document,key,"version-A",100);
    }
    Optional<DocumentJobRepository.Claim> claim(Event e){return repo.claim(e,"a".repeat(64),"b".repeat(64));}

    @Test void concurrentDuplicateHasOneOwnerAndFirstVersionNeverChanges() throws Exception {
        var event=fixture();var before=repo.raw(event.sessionId(),"META");
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);
            Callable<Optional<DocumentJobRepository.Claim>> action=()->{gate.await();return claim(event);};
            var a=pool.submit(action);var b=pool.submit(action);gate.countDown();
            var outcomes=List.of(a.get(),b.get());
            assertThat(outcomes.stream().filter(Optional::isPresent)).hasSize(1);
            var won=outcomes.stream().flatMap(Optional::stream).findFirst().orElseThrow();
            assertThat(repo.current(won.document(),won.owner())).isTrue();
            assertThat(claim(new Event(event.sessionId(),event.documentId(),event.key(),"version-B",100))).isEmpty();
            var current=repo.document(event.sessionId(),event.documentId());
            assertThat(current.original().versionId()).isEqualTo("version-A");
            assertThat(current.original().sha256()).isNull();
            assertThat(current.status()).isEqualTo(DocumentStatus.ANALYZING);
            var after=repo.raw(event.sessionId(),"META");
            for(String field:List.of("answers","revision","usage","expiresAt","tokenHash"))assertThat(after.get(field)).isEqualTo(before.get(field));
            assertThat(after.get("stateVersion").n()).isEqualTo("2");
            assertThat(after.get("currentStep").s()).isEqualTo("PREPARATION");
            repo.release(won);assertThat(claim(event)).isEmpty(); // DOC lease still protects execution.
        }
    }

    @Test void slotsExpireAndOldOwnerCannotReleaseReplacement(){
        var a=claim(fixture()).orElseThrow();var b=claim(fixture()).orElseThrow();
        var third=fixture();assertThat(claim(third)).isEmpty();
        var failed=repo.document(third.sessionId(),third.documentId());
        assertThat(failed.status()).isEqualTo(DocumentStatus.FAILED);
        assertThat(failed.original().versionId()).isEqualTo("version-A");
        assertThat(failed.problem().retryable()).isTrue();
        now.set(now.get().plusSeconds(111));
        var replacement=claim(fixture()).orElseThrow();
        assertThat(replacement.slot()).isEqualTo(a.slot());
        repo.release(a);
        var slot=db.getItem(x->x.tableName(table).key(Map.of("PK",value("CONTROL#WORKER"),"SK",value("SLOT#"+replacement.slot())))).item();
        assertThat(slot.get("owner").s()).isEqualTo(replacement.owner());
        assertThat(repo.current(a.document(),a.owner())).isFalse();
        repo.release(b);repo.release(replacement);
    }

    @Test void changedContextRevokedOrExpiredSessionDoesNotBind(){
        var changed=fixture();assertThat(repo.claim(changed,"c".repeat(64),"b".repeat(64))).isEmpty();
        assertThat(repo.document(changed.sessionId(),changed.documentId()).original()).isNull();
        db.updateItem(b->b.tableName(table).key(DocumentJobRepository.key(changed.sessionId(),"META"))
            .updateExpression("SET accessState=:revoked").expressionAttributeValues(Map.of(":revoked",value("REVOKED"))));
        assertThat(claim(changed)).isEmpty();
        var expired=fixture();now.set(now.get().plusSeconds(301));assertThat(claim(expired)).isEmpty();
        assertThat(repo.document(expired.sessionId(),expired.documentId()).original()).isNull();
    }

    S3EventNotification event(String body){
        var r=json.readTree(body).get("Records").get(0);var s=r.get("s3");var o=s.get("object");
        var bucket=new S3EventNotification.S3BucketEntity(s.get("bucket").get("name").asText(),null,null);
        var object=new S3EventNotification.S3ObjectEntity(o.get("key").asText(),o.get("size").asLong(),null,o.get("versionId").asText());
        var entity=new S3EventNotification.S3Entity(null,bucket,object,"1.0");
        return new S3EventNotification(List.of(new S3EventNotification.S3EventNotificationRecord(r.get("awsRegion").asText(),
            r.get("eventName").asText(),r.get("eventSource").asText(),"2026-12-13T12:00:00Z",r.get("eventVersion").asText(),null,null,entity,null)));
    }
    @Test void parserDecodesOnceAndRejectsProvenanceOrVersionWithoutPayloadLogging(){
        var e=fixture();var parser=new DocumentEventParser("private-test","us-east-2");
        String body="""
            {"Records":[{"eventVersion":"2.1","eventSource":"aws:s3","awsRegion":"us-east-2","eventName":"ObjectCreated:Copy",
            "s3":{"bucket":{"name":"private-test"},"object":{"key":"%s","versionId":"version-A","size":100}}}]}
            """.formatted(e.key().replace("/","%2F"));
        var record=event(body).getRecords().getFirst();
        assertThat(parser.parse(record)).contains(e);
        for(String invalid:List.of(body.replace("us-east-2","us-east-1"),body.replace("aws:s3","other"),
                body.replace("version-A","null"),body.replace("%2F","%252F"),body.replace("private-test","other"),
                body.replace("2.1","3.0"),body.replace("ObjectCreated:Copy","ObjectRemoved:Delete"))){
            assertThat(parser.parse(event(invalid).getRecords().getFirst())).isEmpty();
        }
        assertThat(parser.parse(null)).isEmpty();
    }
    @Test void revokedLateVersionReopensCleanupStateWithoutRenewingCutoffOrExpiry(){
        var event=fixture();var before=repo.raw(event.sessionId(),"META");String cutoff=now.get().plusSeconds(110).toString();
        db.updateItem(b->b.tableName(table).key(DocumentJobRepository.key(event.sessionId(),"META"))
            .updateExpression("SET accessState=:revoked, cleanupState=:complete, cleanupNotBefore=:cutoff")
            .expressionAttributeValues(Map.of(":revoked",value("REVOKED"),":complete",value("COMPLETE"),":cutoff",value(cutoff))));
        assertThat(repo.discardLate(event)).isTrue();
        var after=repo.raw(event.sessionId(),"META");
        assertThat(after.get("cleanupState").s()).isEqualTo("PARTIAL");
        assertThat(after.get("cleanupNotBefore").s()).isEqualTo(cutoff);
        assertThat(after.get("expiresAt")).isEqualTo(before.get("expiresAt"));
        assertThat(after.get("tokenHash")).isEqualTo(before.get("tokenHash"));
        assertThat(after.get("stateVersion").n()).isEqualTo("1");
        assertThat(repo.discardLate(event)).isTrue();
        assertThat(repo.raw(event.sessionId(),"META")).isEqualTo(after);
    }
    @Test void extraVersionIsDiscardedButFirstRetainedVersionSurvives(){
        var event=fixture();var won=claim(event).orElseThrow();
        assertThat(repo.discardLate(new Event(event.sessionId(),event.documentId(),event.key(),"later-version",100))).isTrue();
        assertThat(repo.discardLate(event)).isFalse();repo.release(won);
    }

}
