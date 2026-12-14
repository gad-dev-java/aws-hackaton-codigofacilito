package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.WorkerConsumptionRepository;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;
@Component @Profile("lambda")
public class BedrockGuideClient {
    private final BedrockRuntimeClient client;private final WorkerConsumptionRepository consumption;
    private final WorkerProperties config;private final GuideResources resources;
    public BedrockGuideClient(BedrockRuntimeClient client,WorkerConsumptionRepository consumption,WorkerProperties config,GuideResources resources){
        this.client=client;this.consumption=consumption;this.config=config;this.resources=resources;
    }
    public record Result(String text,String stopReason,GenericGuideCache.ModelUsage usage){
        @Override public String toString(){return "BedrockResult[stopReason="+stopReason+",usage="+usage+"]";}
    }
    /** Exactly one external invocation; generation service shares the total retry budget. */
    public Result invoke(Duration remaining,Runnable revalidate){
        if(remaining.isNegative() || remaining.isZero())throw new IllegalStateException("Plazo IA agotado");
        Duration configured=Duration.ofSeconds(config.limits().outbound().workerAttemptTimeoutSeconds());
        Duration timeout=remaining.compareTo(configured)<0?remaining:configured;
        if(resources.system().length()+resources.user().length()>config.ai().maxInputCharacters())throw new IllegalStateException("Prompt demasiado grande");
        var request=ConverseRequest.builder().modelId(config.ai().modelId())
            .system(SystemContentBlock.builder().text(resources.system()).build())
            .messages(Message.builder().role(ConversationRole.USER).content(ContentBlock.builder().text(resources.user()).build()).build())
            .inferenceConfig(InferenceConfiguration.builder().maxTokens(config.ai().maxOutputTokens()).temperature((float)config.ai().temperature()).build())
            .overrideConfiguration(b->b.apiCallAttemptTimeout(timeout).apiCallTimeout(remaining)).build();
        revalidate.run();consumption.reserveBedrock();revalidate.run();
        var response=client.converse(request);
        if(response.output()==null || response.output().message()==null || response.output().message().role()!=ConversationRole.ASSISTANT
                || response.output().message().content().size()!=1 || response.output().message().content().getFirst().text()==null
                || response.usage()==null || response.usage().inputTokens()==null || response.usage().outputTokens()==null
                || response.usage().totalTokens()==null)throw new GeneratedGuideValidator.Invalid();
        var usage=response.usage();
        if(usage.inputTokens()<0 || usage.outputTokens()<0 || usage.totalTokens()!=usage.inputTokens()+usage.outputTokens())throw new GeneratedGuideValidator.Invalid();
        return new Result(response.output().message().content().getFirst().text(),response.stopReasonAsString(),
            new GenericGuideCache.ModelUsage(usage.inputTokens(),usage.outputTokens(),usage.totalTokens()));
    }
}
