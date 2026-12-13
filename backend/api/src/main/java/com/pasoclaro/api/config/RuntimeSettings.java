package com.pasoclaro.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pasoclaro")
public record RuntimeSettings(
        String dynamodbEndpoint, String tableName, String bucketName,
        String objectRoot, String frontendOrigin, boolean enforceRateLimit) {}
