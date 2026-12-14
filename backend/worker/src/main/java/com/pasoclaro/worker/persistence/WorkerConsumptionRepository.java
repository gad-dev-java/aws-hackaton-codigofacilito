package com.pasoclaro.worker.persistence;
import com.pasoclaro.worker.config.WorkerProperties;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import static com.pasoclaro.worker.persistence.WorkerValues.*;
@Repository @Profile("lambda")
public class WorkerConsumptionRepository {
    private final DynamoDbClient db;private final String table;private final WorkerProperties config;
    public WorkerConsumptionRepository(DynamoDbClient db,@Value("${pasoclaro.table-name:${storage.dynamodb.table-name}}") String table,WorkerProperties config){
        this.db=db;this.table=table;this.config=config;
    }
    public static final class Unavailable extends RuntimeException{public Unavailable(){super("Consumo de IA no disponible");}}
    public void reserveBedrock(){
        try{db.updateItem(b->b.tableName(table).key(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS")))
            .updateExpression("SET bedrockInvocations=if_not_exists(bedrockInvocations,:zero)+:one")
            .conditionExpression("enabled=:yes AND (attribute_not_exists(bedrockInvocations) OR bedrockInvocations<:max)")
            .expressionAttributeValues(Map.of(":zero",value(0),":one",value(1),":yes",value(true),":max",value(config.limits().cumulativeDemo().maxBedrockInvocations()))));}
        catch(ConditionalCheckFailedException unavailable){throw new Unavailable();}
    }
}
