package com.pasoclaro.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties
public record DemoProperties(Aws aws, Http http, Storage storage, Limits limits, Operations operations) {
    public record Aws(String region) {}
    public record Http(
            String basePath, String localFrontendOrigin, double throttleRatePerSecond,
            int throttleBurst, int requestJsonMaxBytes, int binaryResponseMaxBytes,
            int idempotencyLeaseSeconds) {}
    public record Storage(
            Dynamo dynamodb, long sessionLifetimeSeconds, S3 s3) {}
    public record Dynamo(String tableName, int metaMaxBytes, int idempotencyBodyMaxBytes) {}
    public record S3(boolean publicAccessBlocked, boolean versioningEnabled) {}
    public record Limits(
            int maxConfirmedWritesPerSession, int maxExportGenerationsPerSession,
            Cumulative cumulativeDemo, Outbound outbound) {}
    public record Cumulative(int maxSessionsCreated) {}
    public record Outbound(
            int sdkAutomaticAttempts, int maxApplicationAttempts, int apiAttemptTimeoutSeconds,
            int apiTotalDeadlineSeconds, int backoffBaseMilliseconds, int backoffMaxMilliseconds) {}
    public record Operations(boolean mutationsEnabledByDefault) {}
}
