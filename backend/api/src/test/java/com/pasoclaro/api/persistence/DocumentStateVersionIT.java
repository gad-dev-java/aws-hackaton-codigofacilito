package com.pasoclaro.api.persistence;
import com.pasoclaro.api.application.*;
import com.pasoclaro.api.web.dto.SessionRequests.Save;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.Session;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ContextConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import static com.pasoclaro.api.persistence.DynamoValues.value;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class DocumentStateVersionIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired DynamoSessionRepository repo;
    @Autowired DynamoDbClient db;
    @MockitoBean Clock clock;
    final Instant now=Instant.parse("2026-12-13T18:00:00Z");
    @BeforeEach void time(){when(clock.instant()).thenReturn(now);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    @Test void legacyAbsentVersionAndCounterAllowOneWinnerAndRejectStaleDocumentWriter(){
        var created=sessions.create();var id=created.session().sessionId();
        db.updateItem(b->b.tableName(repo.tableName()).key(DynamoSessionRepository.key(id,"META"))
                .updateExpression("REMOVE stateVersion,#usage.documentAttempts").expressionAttributeNames(Map.of("#usage","usage")));
        var before=repo.active(id);
        assertThat(before.stateVersion()).isNull();
        assertThat(before.usage().documentAttempts()).isNull();
        var after=repo.advance(before,before.toBuilder().inputMode("UPLOAD")
                .guide(new PreparedGuide.Reference("WAITING",null,null,null,null,null)).build());
        repo.transact(List.of(repo.compareAndSet(before,after)));
        var stale=repo.advance(before,before.toBuilder().revision(1).build());
        assertThatThrownBy(()->repo.transact(List.of(repo.compareAndSet(before,stale))))
                .isInstanceOf(TransactionCanceledException.class);
        var loaded=repo.active(id);
        assertThat(loaded.stateVersionValue()).isEqualTo(1);
        assertThat(loaded.revision()).isZero();
        assertThat(loaded.inputMode()).isEqualTo("UPLOAD");
        assertThat(loaded.updatedAt()).isEqualTo(now.plusMillis(1));
    }
    @Test void answerKeepsDocumentQuotaAndAdvancesTimeWhenClockDoesNotMove(){
        var id=sessions.create().session().sessionId();
        var before=repo.active(id);
        var marked=repo.advance(before,before.toBuilder().usage(new Session.Usage(0,0,2)).build());
        repo.transact(List.of(repo.compareAndSet(before,marked)));
        answers.save(id,"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString());
        var loaded=repo.active(id);
        assertThat(loaded.stateVersionValue()).isEqualTo(2);
        assertThat(loaded.revision()).isEqualTo(1);
        assertThat(loaded.usage().documentCount()).isEqualTo(2);
        assertThat(loaded.answers().get("nombreCompleto").value()).isEqualTo("Ana Demo");
        assertThat(loaded.updatedAt()).isEqualTo(now.plusMillis(2));
    }
}
