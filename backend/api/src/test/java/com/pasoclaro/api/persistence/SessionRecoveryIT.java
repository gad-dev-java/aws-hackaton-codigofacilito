package com.pasoclaro.api.persistence;

import com.pasoclaro.api.application.*;
import com.pasoclaro.api.config.*;
import com.pasoclaro.api.web.dto.SessionRequests.Save;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class SessionRecoveryIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired DynamoDbClient client;
    @Autowired DynamoDbEnhancedClient enhanced;
    @Autowired JsonMapper json;
    @Autowired Clock clock;
    @Autowired DemoProperties config;
    @Autowired RuntimeSettings settings;
    @Test void aNewRepositoryRecoversThreeConfirmedFieldsWithoutProcessMemory() {
        var created=sessions.create();var id=created.session().sessionId();
        answers.save(id,"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString());
        answers.save(id,"domicilio",new Save("Calle Demo 123",true,1L),UUID.randomUUID().toString());
        answers.save(id,"distrito",new Save("sur",true,2L),UUID.randomUUID().toString());
        var reopened=new DynamoSessionRepository(client,enhanced,json,clock,config,settings).active(id);
        assertThat(reopened.revision()).isEqualTo(3);
        assertThat(reopened.answers().get("nombreCompleto").value()).isEqualTo("Ana Demo");
        assertThat(reopened.answers().get("taller")).isNull();
        assertThat(sessions.snapshot(reopened).progress().currentFieldId()).isEqualTo("taller");
    }
}
