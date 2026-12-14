package com.pasoclaro.api.persistence;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import static com.pasoclaro.api.persistence.DynamoValues.value;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class DocumentLimitsIT {
    @Autowired DemoControlRepository controls;
    @Autowired DynamoSessionRepository repo;
    @Autowired DynamoDbClient db;
    @Test void missingCountersCanBeReservedAndLastQuotaHasOnlyOneWinner() throws Exception {
        var key=Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"));
        repo.transact(List.of(controls.reserveBedrock()));
        assertThat(controls.current().bedrockInvocations()).isEqualTo(1);
        db.updateItem(b->b.tableName(repo.tableName()).key(key).updateExpression("SET analysisAttempts=:last,sessionsCreated=:sessions")
            .expressionAttributeValues(Map.of(":last",value(299),":sessions",value(12))));
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);
            Callable<Boolean> action=()->{gate.await();try{repo.transact(List.of(controls.reserveAnalysis()));return true;}catch(TransactionCanceledException ex){return false;}};
            var a=pool.submit(action);var b=pool.submit(action);gate.countDown();
            assertThat(List.of(a.get(),b.get())).containsExactlyInAnyOrder(true,false);
        }
        assertThat(controls.current().analysisAttempts()).isEqualTo(300);
        assertThat(controls.current().sessionsCreated()).isEqualTo(12);
        assertThat(controls.current().bedrockInvocations()).isEqualTo(1);
    }
}
