package com.pasoclaro.worker.config;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties
public record WorkerProperties(Aws aws,Storage storage,Compute compute,Documents documents,Ai ai,Limits limits) {
    public record Aws(String region) {}
    public record Storage(Dynamo dynamodb,long sessionLifetimeSeconds) {}
    public record Dynamo(String tableName) {}
    public record Compute(Processor documentProcessor) {}
    public record Processor(int timeoutSeconds,int logicalProcessingSlots,int jobDeadlineSeconds,int claimLeaseSeconds) {}
    public record Documents(String templateId,String templateVersion,String textractOperation,String textLanguage,
        double minSourceWordConfidence,boolean requireAllFieldLabels,boolean requireAllSourceInstructions,
        String instructionMatch,boolean pdfXfaAccepted,int maxAttemptsPerSession) {}
    public record Ai(String modelId,String inferenceMode,String promptVersion,int maxInputCharacters,
        int maxOutputTokens,double temperature,int explanationMaxCharacters,int explanationMaxWords,
        int maxGenerationAttempts,int genericGuideCacheLeaseSeconds,int genericGuideCacheWaitSeconds) {}
    public record Limits(Cumulative cumulativeDemo,Outbound outbound) {}
    public record Cumulative(int maxAnalysisAttempts,int maxBedrockInvocations) {}
    public record Outbound(int sdkAutomaticAttempts,int maxApplicationAttempts,int workerAttemptTimeoutSeconds,
        int workerTotalDeadlineSecondsPerService,int backoffBaseMilliseconds,int backoffMaxMilliseconds) {}
}
