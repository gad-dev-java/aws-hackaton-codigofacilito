package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.*;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import static com.pasoclaro.api.persistence.DynamoValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class DocumentCleanupIT {
    @Autowired SessionService sessions;@Autowired SessionLifecycleService lifecycle;
    @MockitoSpyBean DynamoSessionRepository repo;@Autowired DynamoDbClient db;
    @MockitoSpyBean PrivateObjectStore objects;@MockitoBean Clock clock;
    Instant now;final Instant start=Instant.parse("2026-12-14T12:00:00Z");
    @BeforeEach void fixed(){now=start;when(clock.instant()).thenAnswer(call->now);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    void put(UUID id,String sort,Map<String,AttributeValue> fields){
        var row=new LinkedHashMap<>(fields);row.putAll(DynamoSessionRepository.key(id,sort));
        db.putItem(b->b.tableName(repo.tableName()).item(row));
    }
    List<Map<String,AttributeValue>> rows(UUID id){
        return repo.dependents(id,new CleanupBudget(clock,Duration.ofSeconds(3)));
    }
    @Test void paginatedRowsAndAllPrivateVersionsAreDeletedButDatesAndGenericCacheArePreserved(){
        UUID id=sessions.create().session().sessionId();long expiry=repo.active(id).expiresAt();
        for(int i=0;i<34;i++)put(id,(i%2==0?"DOC#":"IDEMP#")+String.format("%03d",i),
            Map.of("uploadExpiresAt",value(start.plusSeconds(140).toString()),"leaseUntil",value(start.plusSeconds(130).toString())));
        for(String area:List.of("uploads","analyses","exports")){
            objects.put(area+"/"+id+"/test","one".getBytes(),"application/octet-stream");
            objects.put(area+"/"+id+"/test","two".getBytes(),"application/octet-stream");
        }
        String generic="guides/"+"a".repeat(64)+"/test.json";
        var cached=objects.put(generic,"{}".getBytes(),"application/json");
        lifecycle.delete(id);
        var first=repo.raw(id);assertThat(first).doesNotContainKeys("answers","guide","export");
        assertThat(first.get("cleanupNotBefore").s()).isEqualTo(start.plusSeconds(140).toString());
        assertThat(first.get("expiresAt").n()).isEqualTo(Long.toString(expiry));assertThat(rows(id)).isEmpty();
        assertThat(first.get("cleanupState").s()).isEqualTo("PARTIAL");
        now=start.plusSeconds(139);lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        now=start.plusSeconds(140);lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
        now=start.plusSeconds(170);lifecycle.delete(id);
        assertThat(repo.raw(id).get("cleanupNotBefore")).isEqualTo(first.get("cleanupNotBefore"));
        assertThat(repo.raw(id).get("revokedAt")).isEqualTo(first.get("revokedAt"));
        assertThat(repo.raw(id).get("expiresAt")).isEqualTo(first.get("expiresAt"));
        assertThat(objects.read(generic,cached.versionId())).isEqualTo("{}".getBytes());
    }
    @Test void legacyMarkerMigrationInitializesOnlyOnceAndDoesNotTrustOldComplete(){
        UUID id=sessions.create().session().sessionId();var before=repo.raw(id);
        put(id,"META",Map.of("sessionId",value(id.toString()),"tokenHash",before.get("tokenHash"),
            "expiresAt",before.get("expiresAt"),"accessState",value("REVOKED"),"revokedAt",value(start.toString()),"cleanupState",value("COMPLETE")));
        now=start.plusSeconds(30);lifecycle.delete(id);
        assertThat(repo.raw(id).get("cleanupNotBefore").s()).isEqualTo(start.plusSeconds(110).toString());
        assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        now=start.plusSeconds(110);lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
    }
    @Test void legacyPendingWithoutRevokedAtUsesClockOnlyOnce(){
        UUID id=sessions.create().session().sessionId();var before=repo.raw(id);
        put(id,"META",Map.of("sessionId",value(id.toString()),"tokenHash",before.get("tokenHash"),
            "expiresAt",before.get("expiresAt"),"accessState",value("REVOKED"),"cleanupState",value("PENDING")));
        lifecycle.delete(id);now=start.plusSeconds(80);lifecycle.delete(id);
        assertThat(repo.raw(id).get("revokedAt").s()).isEqualTo(start.toString());
        assertThat(repo.raw(id).get("cleanupNotBefore").s()).isEqualTo(start.plusSeconds(110).toString());
    }
    @Test void failedDeletionAndResidualInspectionRemainPartialUntilANewSuccessfulPass(){
        UUID id=sessions.create().session().sessionId();lifecycle.delete(id);now=start.plusSeconds(110);
        doReturn(false).when(objects).versionsEmpty(eq("analyses/"+id+"/"),any(CleanupBudget.class));
        lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        doCallRealMethod().when(objects).versionsEmpty(eq("analyses/"+id+"/"),any(CleanupBudget.class));
        lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
        objects.put("uploads/"+id+"/late","late".getBytes(),"image/png");
        doThrow(new IllegalStateException("controlled")).when(objects).deleteVersions(eq("uploads/"+id+"/"),any(CleanupBudget.class));
        lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        doCallRealMethod().when(objects).deleteVersions(eq("uploads/"+id+"/"),any(CleanupBudget.class));
        lifecycle.delete(id);assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
        assertThat(repo.raw(id).get("cleanupNotBefore").s()).isEqualTo(start.plusSeconds(110).toString());
    }
    @Test void concurrentLeaseCommittedBeforeRevocationForcesRecalculation(){
        UUID id=sessions.create().session().sessionId();var first=new AtomicBoolean(true);
        doAnswer(call->{
            if(first.getAndSet(false)){
                var before=repo.active(id);repo.transact(List.of(repo.compareAndSet(before,repo.advance(before,before))));
                put(id,"DOC#late",Map.of("leaseUntil",value(start.plusSeconds(180).toString())));
            }
            return call.callRealMethod();
        }).when(repo).replaceWithMarker(eq(id),anyMap(),anyMap(),any(CleanupBudget.class));
        lifecycle.delete(id);
        assertThat(repo.raw(id).get("cleanupNotBefore").s()).isEqualTo(start.plusSeconds(180).toString());
        assertThat(rows(id)).isEmpty();
    }
    @Test void staleCleanupCannotOverwriteWorkerPartialOrExtendTheCutoff(){
        UUID id=sessions.create().session().sessionId();lifecycle.delete(id);now=start.plusSeconds(110);lifecycle.delete(id);
        var before=repo.raw(id);var partial=new LinkedHashMap<>(before);
        partial.put("cleanupState",value("PARTIAL"));partial.put("stateVersion",value(Long.parseLong(before.get("stateVersion").n())+1));
        assertThat(repo.replaceWithMarker(id,before,partial,new CleanupBudget(clock,Duration.ofSeconds(3)))).isTrue();
        assertThat(repo.replaceWithMarker(id,before,before,new CleanupBudget(clock,Duration.ofSeconds(3)))).isFalse();
        assertThat(repo.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        assertThat(repo.raw(id).get("cleanupNotBefore")).isEqualTo(before.get("cleanupNotBefore"));
    }
}
