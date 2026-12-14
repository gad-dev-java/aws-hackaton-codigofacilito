package com.pasoclaro.api.persistence;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.config.RuntimeSettings;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.session.DemoControl;
import java.util.Map;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import static com.pasoclaro.api.persistence.DynamoValues.value;

@Repository
public class DemoControlRepository {
    private final DynamoDbClient client;
    private final String table;
    private final DemoProperties config;
    private static final Map<String, AttributeValue> KEY = Map.of("PK", value("CONTROL#DEMO"), "SK", value("LIMITS"));
    public DemoControlRepository(DynamoDbClient client, RuntimeSettings settings, DemoProperties config) {
        this.client = client; this.table = settings.tableName(); this.config = config;
    }
    public DemoControl current() {
        var item = client.getItem(b -> b.tableName(table).key(KEY).consistentRead(true)).item();
        if (item.isEmpty()) throw ApiException.unavailable("DEMO_UNAVAILABLE");
        return new DemoControl(Boolean.TRUE.equals(item.get("enabled").bool()),
                Long.parseLong(item.get("sessionsCreated").n()),number(item,"analysisAttempts"),number(item,"bedrockInvocations"));
    }
    private long number(Map<String,AttributeValue> item,String field) {
        return item.containsKey(field)?Long.parseLong(item.get(field).n()):0;
    }
    public TransactWriteItem reserveAnalysis(){return reserve("analysisAttempts",config.limits().cumulativeDemo().maxAnalysisAttempts());}
    public TransactWriteItem reserveBedrock(){return reserve("bedrockInvocations",config.limits().cumulativeDemo().maxBedrockInvocations());}
    private TransactWriteItem reserve(String field,int maximum) {
        return TransactWriteItem.builder().update(b->b.tableName(table).key(KEY)
            .updateExpression("SET #counter=if_not_exists(#counter,:zero)+:one")
            .conditionExpression("enabled=:yes AND (attribute_not_exists(#counter) OR #counter<:max)")
            .expressionAttributeNames(Map.of("#counter",field))
            .expressionAttributeValues(Map.of(":zero",value(0),":one",value(1),":yes",value(true),":max",value(maximum)))).build();
    }
    public TransactWriteItem reserveSession() {
        return TransactWriteItem.builder().update(b -> b.tableName(table).key(KEY)
                .updateExpression("SET sessionsCreated=sessionsCreated+:one")
                .conditionExpression("enabled=:yes AND sessionsCreated<:max")
                .expressionAttributeValues(Map.of(":one", value(1), ":yes", value(true),
                        ":max", value(config.limits().cumulativeDemo().maxSessionsCreated())))).build();
    }
}
