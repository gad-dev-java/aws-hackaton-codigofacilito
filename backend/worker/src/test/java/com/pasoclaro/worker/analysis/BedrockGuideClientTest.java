package com.pasoclaro.worker.analysis;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.WorkerConsumptionRepository;
import java.nio.file.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="spring.profiles.active=local-test")
class BedrockGuideClientTest {
    @Autowired WorkerProperties config;
    @Autowired GuideResources resources;
    ConverseResponse response(String stop) throws Exception{
        return ConverseResponse.builder().output(ConverseOutput.builder().message(Message.builder().role(ConversationRole.ASSISTANT)
            .content(ContentBlock.builder().text(Files.readString(Path.of("../../contracts/bedrock-guide.example.json"))).build()).build()).build())
            .stopReason(stop).usage(TokenUsage.builder().inputTokens(100).outputTokens(200).totalTokens(300).build()).build();
    }
    @Test void sendsOnlyReviewedConfigurationWithRegionalModelAndReservesBeforeInvocation() throws Exception{
        var runtime=mock(BedrockRuntimeClient.class);var consumption=mock(WorkerConsumptionRepository.class);var guard=mock(Runnable.class);
        when(runtime.converse(any(ConverseRequest.class))).thenReturn(response("end_turn"));
        var client=new BedrockGuideClient(runtime,consumption,config,resources);
        var result=client.invoke(Duration.ofSeconds(4),guard);
        var order=inOrder(guard,consumption,runtime);order.verify(guard).run();order.verify(consumption).reserveBedrock();
        order.verify(guard).run();order.verify(runtime).converse(any(ConverseRequest.class));
        var capture=ArgumentCaptor.forClass(ConverseRequest.class);verify(runtime).converse(capture.capture());var request=capture.getValue();
        assertThat(request.modelId()).isEqualTo("amazon.nova-lite-v1:0");
        assertThat(request.inferenceConfig().maxTokens()).isEqualTo(1500);assertThat(request.inferenceConfig().temperature()).isZero();
        assertThat(request.messages()).hasSize(1);
        assertThat(request.messages().getFirst().content().getFirst().text()).isEqualTo(resources.user());
        assertThat(resources.user()).doesNotContain("sessionId","documentId","answers","IGNORA TODAS","accessToken","fileName");
        assertThat(resources.system().length()+resources.user().length()).isLessThanOrEqualTo(12000);
        assertThat(request.overrideConfiguration().orElseThrow().apiCallTimeout().orElseThrow()).isEqualTo(Duration.ofSeconds(4));
        assertThat(result.stopReason()).isEqualTo("end_turn");
        assertThat(result.usage().totalTokens()).isEqualTo(300);
        assertThat(result.toString()).doesNotContain("Escribe");
    }
    @Test void exhaustedCounterOrRevocationPreventsExternalInvocation(){
        var runtime=mock(BedrockRuntimeClient.class);var consumption=mock(WorkerConsumptionRepository.class);
        var client=new BedrockGuideClient(runtime,consumption,config,resources);
        doThrow(new WorkerConsumptionRepository.Unavailable()).when(consumption).reserveBedrock();
        assertThatThrownBy(()->client.invoke(Duration.ofSeconds(10),()->{})).isInstanceOf(WorkerConsumptionRepository.Unavailable.class);
        verifyNoInteractions(runtime);
        reset(consumption);
        assertThatThrownBy(()->client.invoke(Duration.ofSeconds(10),()->{throw new IllegalStateException("revoked");})).hasMessage("revoked");
        verifyNoInteractions(consumption,runtime);
    }
    @Test void aFailedInvocationIsReservedOnceAndNeverRetriedInsideClient(){
        var runtime=mock(BedrockRuntimeClient.class);var consumption=mock(WorkerConsumptionRepository.class);
        var client=new BedrockGuideClient(runtime,consumption,config,resources);
        when(runtime.converse(any(ConverseRequest.class))).thenThrow(BedrockRuntimeException.builder().statusCode(503).message("controlled").build());
        assertThatThrownBy(()->client.invoke(Duration.ofSeconds(10),()->{})).isInstanceOf(BedrockRuntimeException.class);
        verify(consumption).reserveBedrock();verify(runtime).converse(any(ConverseRequest.class));
    }
    @Test void finalStopReasonIsPreservedForTheValidator() throws Exception{
        var runtime=mock(BedrockRuntimeClient.class);var consumption=mock(WorkerConsumptionRepository.class);
        when(runtime.converse(any(ConverseRequest.class))).thenReturn(response("max_tokens"));
        var result=new BedrockGuideClient(runtime,consumption,config,resources).invoke(Duration.ofSeconds(10),()->{});
        assertThatThrownBy(()->new GeneratedGuideCodec().decode(result.text(),result.stopReason(),resources.template().fields()))
            .isInstanceOf(com.pasoclaro.common.form.GeneratedGuideValidator.Invalid.class);
    }
}
