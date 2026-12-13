package com.pasoclaro.api.config;

import com.pasoclaro.api.application.ServiceIds;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableConfigurationProperties({DemoProperties.class, RuntimeSettings.class})
public class AwsClientConfiguration {
    @Bean public Clock clock() { return Clock.systemUTC(); }
    @Bean public ServiceIds serviceIds() { return java.util.UUID::randomUUID; }

    @Bean @Profile("local")
    public AwsCredentialsProvider localCredentials() {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local"));
    }
    @Bean @Profile("lambda")
    public AwsCredentialsProvider roleCredentials() { return DefaultCredentialsProvider.builder().build(); }

    private ClientOverrideConfiguration overrides(DemoProperties config) {
        var limits = config.limits().outbound();
        return ClientOverrideConfiguration.builder()
                .apiCallAttemptTimeout(Duration.ofSeconds(limits.apiAttemptTimeoutSeconds()))
                .apiCallTimeout(Duration.ofSeconds(limits.apiTotalDeadlineSeconds()))
                .retryStrategy(StandardRetryStrategy.builder().maxAttempts(limits.sdkAutomaticAttempts()).build())
                .build();
    }
    private UrlConnectionHttpClient.Builder transport(DemoProperties config) {
        return UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(2))
                .socketTimeout(Duration.ofSeconds(config.limits().outbound().apiAttemptTimeoutSeconds()));
    }
    @Bean
    public DynamoDbClient dynamoDbClient(
            DemoProperties config, RuntimeSettings settings, AwsCredentialsProvider credentials) {
        var builder = DynamoDbClient.builder().region(Region.of(config.aws().region()))
                .credentialsProvider(credentials).httpClientBuilder(transport(config))
                .overrideConfiguration(overrides(config));
        if (settings.dynamodbEndpoint() != null) {
            URI endpoint = URI.create(settings.dynamodbEndpoint());
            if (!"http".equals(endpoint.getScheme()) || endpoint.getPort() != 8000
                    || !("localhost".equals(endpoint.getHost()) || "127.0.0.1".equals(endpoint.getHost()))
                    || endpoint.getUserInfo() != null || endpoint.getQuery() != null
                    || endpoint.getFragment() != null
                    || !(endpoint.getPath().isEmpty() || "/".equals(endpoint.getPath()))) {
                throw new IllegalArgumentException("Endpoint local no permitido");
            }
            builder.endpointOverride(endpoint);
        }
        return builder.build();
    }
    @Bean
    public DynamoDbEnhancedClient enhancedClient(DynamoDbClient client) {
        return DynamoDbEnhancedClient.builder().dynamoDbClient(client).build();
    }
    @Bean @Profile("lambda")
    public S3Client s3Client(DemoProperties config, AwsCredentialsProvider credentials, RuntimeSettings settings) {
        if (settings.bucketName() == null || settings.bucketName().isBlank())
            throw new IllegalArgumentException("Falta el bucket privado");
        return S3Client.builder().region(Region.of(config.aws().region()))
                .credentialsProvider(credentials).httpClientBuilder(transport(config))
                .overrideConfiguration(overrides(config)).build();
    }
}
