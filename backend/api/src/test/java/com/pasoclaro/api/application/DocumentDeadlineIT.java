package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.common.document.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.api.persistence.DynamoValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class DocumentDeadlineIT {
    @Autowired SessionService sessions;@Autowired DocumentService uploads;@Autowired DocumentStatusProjector projector;
    @Autowired DynamoSessionRepository repo;@Autowired DocumentRepository documents;@Autowired DemoControlRepository controls;
    @Autowired DynamoDbClient db;@Autowired JsonMapper json;
    @MockitoBean Clock clock;
    Instant now=Instant.parse("2026-12-13T12:00:00Z");
    @BeforeEach void time(){when(clock.instant()).thenReturn(now);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    UUID upload(){
        UUID id=sessions.create("UPLOAD").session().sessionId();
        uploads.authorize(id,new DocumentRequests.Upload("demo.pdf","application/pdf",100L,null),UUID.randomUUID().toString());return id;
    }
    @Test void deadlineProjectionDoesNotWriteOrRenewExpiryAndOffersNoRetryWithoutOriginal(){
        UUID id=upload();var before=repo.raw(id);var count=controls.current().analysisAttempts();
        when(clock.instant()).thenReturn(now.plusSeconds(299));assertThat(sessions.get(id).source().document().status()).isEqualTo(DocumentStatus.AWAITING_UPLOAD);
        when(clock.instant()).thenReturn(now.plusSeconds(300));var snapshot=sessions.get(id);
        assertThat(snapshot.source().document().status()).isEqualTo(DocumentStatus.FAILED);
        assertThat(snapshot.source().document().problem().retryable()).isFalse();
        assertThat(snapshot.source().document().problem().actions()).containsExactly("CHOOSE_FILE","USE_EXAMPLE");
        assertThat(snapshot.guide().status()).isEqualTo("FAILED");assertThat(snapshot.guide().items()).isEmpty();
        assertThat(snapshot.status()).isEqualTo("PREPARING");assertThat(snapshot.progress().currentStep()).isEqualTo("PREPARATION");
        assertThat(repo.raw(id)).isEqualTo(before);assertThat(controls.current().analysisAttempts()).isEqualTo(count);
        when(clock.instant()).thenReturn(now.plusSeconds(301));sessions.get(id);assertThat(repo.raw(id)).isEqualTo(before);
    }
    @Test void retainedVersionAllowsExplicitRetryAndReadyDocumentIsNeverExpiredByJobDeadline(){
        UUID id=upload();var meta=repo.active(id);var doc=documents.get(id,meta.activeDocument().documentId()).orElseThrow();
        var original=new ObjectReference(doc.uploadKey(),"exact-version","a".repeat(64),100);
        db.updateItem(b->b.tableName(repo.tableName()).key(DynamoSessionRepository.key(id,"DOC#"+doc.documentId()))
            .updateExpression("SET original=:original").expressionAttributeValues(Map.of(":original",value(json.convertValue(original,Object.class)))));
        var raw=repo.raw(id);when(clock.instant()).thenReturn(now.plusSeconds(300));
        assertThat(sessions.get(id).source().document().problem().retryable()).isTrue();assertThat(repo.raw(id)).isEqualTo(raw);
        var ready=doc.toBuilder().status(DocumentStatus.READY).original(original).build();
        assertThat(projector.effective(ready)).isSameAs(ready);
    }
}
