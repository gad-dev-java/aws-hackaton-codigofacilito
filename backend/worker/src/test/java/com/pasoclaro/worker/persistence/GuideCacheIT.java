package com.pasoclaro.worker.persistence;
import com.pasoclaro.common.document.ObjectReference;
import com.pasoclaro.common.form.GenericGuideCache;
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
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.worker.persistence.WorkerValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class GuideCacheIT {
    DynamoDbClient db;String table;GuideCacheRepository repo;
    AtomicReference<Instant> now=new AtomicReference<>(Instant.parse("2026-12-13T12:00:00Z"));
    GuideCacheRepository.Identity identity=new GuideCacheRepository.Identity("a".repeat(64),"amazon.nova-lite-v1:0","guia-formulario-v1",
        List.of("instruccion-nombreCompleto","instruccion-domicilio","instruccion-distrito","instruccion-taller","instruccion-turno","instruccion-apoyoPreferido"));
    @BeforeEach void setup(){
        db=DynamoDbClient.builder().region(Region.US_EAST_2).endpointOverride(URI.create("http://127.0.0.1:8000"))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local","local"))).httpClient(UrlConnectionHttpClient.create()).build();
        table="pasoclaro-cache-test-"+UUID.randomUUID();
        db.createTable(b->b.tableName(table).billingMode(BillingMode.PAY_PER_REQUEST)
            .attributeDefinitions(AttributeDefinition.builder().attributeName("PK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("SK").attributeType(ScalarAttributeType.S).build())
            .keySchema(KeySchemaElement.builder().attributeName("PK").keyType(KeyType.HASH).build(),
                KeySchemaElement.builder().attributeName("SK").keyType(KeyType.RANGE).build()));
        var clock=mock(Clock.class);when(clock.instant()).thenAnswer(x->now.get());
        repo=new GuideCacheRepository(db,table,JsonMapper.builder().build(),clock);
    }
    @AfterEach void cleanup(){db.deleteTable(b->b.tableName(table));db.close();}
    ObjectReference object(){return new ObjectReference("guides/"+identity.contextHash()+"/"+"b".repeat(64)+".json","exact-version","b".repeat(64),100);}
    @Test void concurrentContendersHaveOneLeaseAndOnlyOwnerCanPublish() throws Exception{
        try(var pool=Executors.newFixedThreadPool(2)){
            var start=new CountDownLatch(1);
            var a=pool.submit(()->{start.await();return repo.acquire(identity,"owner-A",120);});
            var b=pool.submit(()->{start.await();return repo.acquire(identity,"owner-B",120);});start.countDown();
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(true,false);
        }
        var entry=repo.get(identity).orElseThrow();String owner=entry.leaseOwner();
        assertThat(entry.status()).isEqualTo("GENERATING");
        assertThat(repo.acquire(identity,"another",120)).isFalse();
        assertThat(repo.publish(identity,"another",object(),new GenericGuideCache.ModelUsage(10,20,30))).isFalse();
        repo.release(identity,"another");assertThat(repo.get(identity)).isPresent();
        assertThat(repo.publish(identity,owner,object(),new GenericGuideCache.ModelUsage(10,20,30))).isTrue();
        var ready=repo.get(identity).orElseThrow();
        assertThat(ready.status()).isEqualTo("READY");
        assertThat(ready.objectReference()).isEqualTo(object());
        assertThat(ready.leaseOwner()).isNull();assertThat(ready.leaseUntil()).isNull();
        repo.release(identity,owner);assertThat(repo.get(identity)).contains(ready);
        assertThat(repo.acquire(identity,"new",120)).isFalse();
    }
    @Test void expiredOwnerCannotPublishOrReleaseReplacementAndContextIsChecked(){
        assertThat(repo.acquire(identity,"old",120)).isTrue();now.set(now.get().plusSeconds(120));
        assertThat(repo.publish(identity,"old",object(),new GenericGuideCache.ModelUsage(1,1,2))).isFalse();
        assertThat(repo.acquire(identity,"new",120)).isTrue();repo.release(identity,"old");
        assertThat(repo.get(identity).orElseThrow().leaseOwner()).isEqualTo("new");
        assertThatThrownBy(()->repo.publish(identity,"new",new ObjectReference("guides/"+"c".repeat(64)+"/"+"b".repeat(64)+".json",
            "version","b".repeat(64),100),null)).isInstanceOf(IllegalArgumentException.class);
        var wrong=new GuideCacheRepository.Identity(identity.contextHash(),"another-model",identity.promptVersion(),identity.instructionIds());
        assertThatThrownBy(()->repo.get(wrong)).isInstanceOf(IllegalStateException.class);
        repo.release(identity,"new");assertThat(repo.get(identity)).isEmpty();
    }
    @Test void bedrockCounterReservesLastInvocationAtomicallyWithoutChangingOtherCounters() throws Exception{
        var config=mock(com.pasoclaro.worker.config.WorkerProperties.class,RETURNS_DEEP_STUBS);
        when(config.limits().cumulativeDemo().maxBedrockInvocations()).thenReturn(20);
        var consumption=new WorkerConsumptionRepository(db,table,config);
        var control=Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"),"enabled",value(true),
            "sessionsCreated",value(12),"analysisAttempts",value(13),"bedrockInvocations",value(19));
        db.putItem(b->b.tableName(table).item(control));
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);
            Callable<Boolean> job=()->{gate.await();try{consumption.reserveBedrock();return true;}catch(WorkerConsumptionRepository.Unavailable exhausted){return false;}};
            var a=pool.submit(job);var b=pool.submit(job);gate.countDown();
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(true,false);
        }
        var key=Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"));
        var row=db.getItem(b->b.tableName(table).key(key)).item();
        assertThat(row.get("bedrockInvocations").n()).isEqualTo("20");
        assertThat(row.get("sessionsCreated").n()).isEqualTo("12");
        assertThat(row.get("analysisAttempts").n()).isEqualTo("13");
        db.updateItem(b->b.tableName(table).key(key).updateExpression("SET enabled=:no")
            .expressionAttributeValues(Map.of(":no",value(false))));
        assertThatThrownBy(consumption::reserveBedrock).isInstanceOf(WorkerConsumptionRepository.Unavailable.class);
    }

}
