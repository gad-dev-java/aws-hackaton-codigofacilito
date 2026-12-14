package com.pasoclaro.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties
public record DemoProperties(Aws aws, Http http, Storage storage, Limits limits, Operations operations,
        Compute compute,Documents documents,Ai ai) {
    public record Aws(String region) {}
    public record Http(
            String basePath, String localFrontendOrigin, double throttleRatePerSecond,
            int throttleBurst, int requestJsonMaxBytes, int binaryResponseMaxBytes,
            int idempotencyLeaseSeconds,int pollIntervalSeconds,int pollScreenWaitSeconds) {}
    public record Storage(
            Dynamo dynamodb, long sessionLifetimeSeconds, S3 s3,
            int uploadAuthorizationSeconds,long uploadMaxBytes,int uploadMaxPages) {}
    public record Dynamo(String tableName, int metaMaxBytes, int idempotencyBodyMaxBytes) {}
    public record S3(boolean publicAccessBlocked, boolean versioningEnabled) {}
    public record Limits(
            int maxConfirmedWritesPerSession, int maxExportGenerationsPerSession,
            Cumulative cumulativeDemo, Outbound outbound) {}
    public record Cumulative(int maxSessionsCreated,int maxAnalysisAttempts,int maxBedrockInvocations) {}
    public record Outbound(
            int sdkAutomaticAttempts, int maxApplicationAttempts, int apiAttemptTimeoutSeconds,
            int apiTotalDeadlineSeconds, int backoffBaseMilliseconds, int backoffMaxMilliseconds,
            int workerAttemptTimeoutSeconds,int workerTotalDeadlineSecondsPerService) {}
    public record Compute(Processor documentProcessor) {}
    public record Processor(int timeoutSeconds,int logicalProcessingSlots,int jobDeadlineSeconds,int claimLeaseSeconds) {}
    public record Documents(String templateId,String templateVersion,String textractOperation,String textLanguage,
            double minSourceWordConfidence,boolean requireAllFieldLabels,boolean requireAllSourceInstructions,
            String instructionMatch,boolean pdfXfaAccepted,int maxAttemptsPerSession) {}
    public record Ai(String modelId,String inferenceMode,String promptVersion,int maxInputCharacters,
            int maxOutputTokens,double temperature,int explanationMaxCharacters,int explanationMaxWords,
            int maxGenerationAttempts,int genericGuideCacheLeaseSeconds,int genericGuideCacheWaitSeconds) {}
    public record Operations(boolean mutationsEnabledByDefault) {}
}
