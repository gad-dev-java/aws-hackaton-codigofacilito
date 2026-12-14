package com.pasoclaro.worker.config;
import java.time.*;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
@Configuration
@EnableConfigurationProperties(WorkerProperties.class)
public class WorkerConfiguration {
    @Bean public tools.jackson.databind.json.JsonMapper workerObjectMapper(){return tools.jackson.databind.json.JsonMapper.builder().build();}
    @Bean public Clock clock(){return Clock.systemUTC();}
    @Bean public Supplier<UUID> workerIds(){return UUID::randomUUID;}
    @Bean @Profile("lambda") public AwsCredentialsProvider credentials(){return DefaultCredentialsProvider.builder().build();}
    private ClientOverrideConfiguration options(WorkerProperties p){
        if(!"us-east-2".equals(p.aws().region()))throw new IllegalArgumentException("Región no permitida");
        return ClientOverrideConfiguration.builder()
            .apiCallAttemptTimeout(Duration.ofSeconds(p.limits().outbound().workerAttemptTimeoutSeconds()))
            .apiCallTimeout(Duration.ofSeconds(p.limits().outbound().workerTotalDeadlineSecondsPerService()))
            .retryStrategy(StandardRetryStrategy.builder().maxAttempts(1).build()).build();
    }
    private UrlConnectionHttpClient.Builder transport(){return UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(2)).socketTimeout(Duration.ofSeconds(10));}
    @Bean @Profile("lambda") public DynamoDbClient dynamo(WorkerProperties p,AwsCredentialsProvider c){return DynamoDbClient.builder().region(Region.of(p.aws().region())).credentialsProvider(c).httpClientBuilder(transport()).overrideConfiguration(options(p)).build();}
    @Bean @Profile("lambda") public S3Client s3(WorkerProperties p,AwsCredentialsProvider c){return S3Client.builder().region(Region.of(p.aws().region())).credentialsProvider(c).httpClientBuilder(transport()).overrideConfiguration(options(p)).build();}
    @Bean @Profile("lambda") public TextractClient textract(WorkerProperties p,AwsCredentialsProvider c){return TextractClient.builder().region(Region.of(p.aws().region())).credentialsProvider(c).httpClientBuilder(transport()).overrideConfiguration(options(p)).build();}
    @Bean @Profile("lambda") public BedrockRuntimeClient bedrock(WorkerProperties p,AwsCredentialsProvider c){return BedrockRuntimeClient.builder().region(Region.of(p.aws().region())).credentialsProvider(c).httpClientBuilder(transport()).overrideConfiguration(options(p)).build();}
}
