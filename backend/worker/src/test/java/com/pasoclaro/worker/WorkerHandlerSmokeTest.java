package com.pasoclaro.worker;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification;
import com.pasoclaro.worker.application.DocumentJobHandler;
import com.pasoclaro.worker.config.WorkerProperties;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="spring.profiles.active=local-test")
class WorkerHandlerSmokeTest {
    @Autowired @Qualifier("processDocument") Consumer<S3Event> function;
    @Autowired WorkerProperties properties;
    @MockitoBean DocumentJobHandler jobs;
    @Test void nonWebFunctionUsesTypedPortAndIgnoresTestEvents(){
        function.accept(new S3Event(List.of()));
        verifyNoInteractions(jobs);
        var event=mock(S3Event.class);
        when(event.getRecords()).thenReturn(List.of(mock(S3EventNotification.S3EventNotificationRecord.class)));
        function.accept(event);verify(jobs).process(event);
        assertThat(properties.aws().region()).isEqualTo("us-east-2");
        assertThat(properties.compute().documentProcessor().claimLeaseSeconds()).isEqualTo(110);
    }
}
