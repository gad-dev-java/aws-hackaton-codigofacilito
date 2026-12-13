package com.pasoclaro.api.persistence;

import java.net.URI;
import java.util.*;
import org.springframework.context.*;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.core.env.MapPropertySource;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import static com.pasoclaro.api.persistence.DynamoValues.value;

/** Isolated, ephemeral test tables. Never resets the application's cumulative demo counter. */
public class LocalTestDatabase implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    @Override public void initialize(ConfigurableApplicationContext context) {
        String name="pasoclaro-test-"+UUID.randomUUID();
        var client=DynamoDbClient.builder().region(Region.US_EAST_1)
                .endpointOverride(URI.create("http://127.0.0.1:8000"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local","local")))
                .httpClient(UrlConnectionHttpClient.create()).build();
        client.createTable(b->b.tableName(name).billingMode(BillingMode.PAY_PER_REQUEST)
                .attributeDefinitions(AttributeDefinition.builder().attributeName("PK").attributeType(ScalarAttributeType.S).build(),
                        AttributeDefinition.builder().attributeName("SK").attributeType(ScalarAttributeType.S).build())
                .keySchema(KeySchemaElement.builder().attributeName("PK").keyType(KeyType.HASH).build(),
                        KeySchemaElement.builder().attributeName("SK").keyType(KeyType.RANGE).build()));
        client.putItem(b->b.tableName(name).item(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"),
                "enabled",value(true),"sessionsCreated",value(0))));
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated-test-table",
                Map.of("pasoclaro.table-name",name)));
        context.addApplicationListener(event->{
            if(event instanceof ContextClosedEvent closed && closed.getApplicationContext()==context) {
                try {client.deleteTable(b->b.tableName(name));}finally {client.close();}
            }
        });
    }
}
