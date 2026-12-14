package com.pasoclaro.worker.persistence;
import com.pasoclaro.common.document.ObjectReference;
import com.pasoclaro.common.form.GenericGuideCache;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.worker.persistence.WorkerValues.*;
@Repository @Profile("lambda")
public class GuideCacheRepository {
    private final DynamoDbClient db;private final String table;private final JsonMapper json;private final Clock clock;
    public GuideCacheRepository(DynamoDbClient db,@Value("${pasoclaro.table-name:${storage.dynamodb.table-name}}") String table,JsonMapper json,Clock clock){
        this.db=db;this.table=table;this.json=json;this.clock=clock;
    }
    public record Identity(String contextHash,String modelId,String promptVersion,List<String> instructionIds){
        public Identity{
            if(!contextHash.matches("[a-f0-9]{64}") || !promptVersion.matches("[a-z0-9-]+") || instructionIds.size()!=6)
                throw new IllegalArgumentException("Contexto de caché inválido");
            instructionIds=List.copyOf(instructionIds);
        }
    }
    private Map<String,AttributeValue> key(Identity id){
        return Map.of("PK",value("CACHE#GUIDE#taller-demo#v1#"+id.promptVersion()+"#"+id.contextHash()+"#es"),"SK",value("META"));
    }
    public Optional<GenericGuideCache> get(Identity id){return get(id,Duration.ofSeconds(10));}
    public Optional<GenericGuideCache> get(Identity id,Duration budget){
        if(budget.isNegative() || budget.isZero())throw new IllegalStateException("Plazo de caché agotado");
        Duration attempt=budget.compareTo(Duration.ofSeconds(10))<0?budget:Duration.ofSeconds(10);
        var row=db.getItem(b->b.tableName(table).key(key(id)).consistentRead(true)
            .overrideConfiguration(o->o.apiCallTimeout(budget).apiCallAttemptTimeout(attempt))).item();
        if(row.isEmpty())return Optional.empty();
        var plain=plainMap(row);plain.remove("PK");plain.remove("SK");
        var entry=json.convertValue(plain,GenericGuideCache.class);
        if(!entry.contextHash().equals(id.contextHash()) || !entry.modelId().equals(id.modelId())
                || !entry.promptVersion().equals(id.promptVersion()) || !entry.sourceInstructionIds().equals(id.instructionIds()))
            throw new IllegalStateException("Contexto de caché no coincide");
        return Optional.of(entry);
    }
    public boolean acquire(Identity id,String owner,int leaseSeconds){
        if(leaseSeconds<=0 || leaseSeconds>120)throw new IllegalArgumentException("Lease inválida");
        var row=new GenericGuideCache(id.contextHash(),"GENERATING",owner,clock.instant().plusSeconds(leaseSeconds).getEpochSecond(),
            null,id.instructionIds(),id.modelId(),id.promptVersion(),null);
        var values=new LinkedHashMap<>(attributeMap(json.convertValue(row,new TypeReference<Map<String,Object>>(){})));values.putAll(key(id));
        try{
            db.putItem(b->b.tableName(table).item(values)
                .conditionExpression("attribute_not_exists(PK) OR (#status=:generating AND leaseUntil<=:now)")
                .expressionAttributeNames(Map.of("#status","status")).expressionAttributeValues(Map.of(":generating",value("GENERATING"),":now",value(clock.instant().getEpochSecond()))));
            return true;
        }catch(ConditionalCheckFailedException busy){return false;}
    }
    public boolean publish(Identity id,String owner,ObjectReference object,GenericGuideCache.ModelUsage usage){
        String expected="guides/"+id.contextHash()+"/"+object.sha256()+".json";
        if(object.sha256()==null || !object.key().equals(expected))throw new IllegalArgumentException("Objeto genérico fuera de contexto");
        try{
            db.updateItem(b->b.tableName(table).key(key(id))
                .updateExpression("SET #status=:ready, objectReference=:object, modelUsage=:usage REMOVE leaseOwner, leaseUntil")
                .conditionExpression("#status=:generating AND leaseOwner=:owner AND leaseUntil>:now AND contextHash=:context")
                .expressionAttributeNames(Map.of("#status","status"))
                .expressionAttributeValues(Map.of(":ready",value("READY"),":generating",value("GENERATING"),":owner",value(owner),
                    ":now",value(clock.instant().getEpochSecond()),":context",value(id.contextHash()),
                    ":object",value(json.convertValue(object,Object.class)),":usage",value(json.convertValue(usage,Object.class)))));
            return true;
        }catch(ConditionalCheckFailedException superseded){return false;}
    }
    public void release(Identity id,String owner){
        try{db.deleteItem(b->b.tableName(table).key(key(id)).conditionExpression("#status=:generating AND leaseOwner=:owner")
                .expressionAttributeNames(Map.of("#status","status"))
                .expressionAttributeValues(Map.of(":generating",value("GENERATING"),":owner",value(owner))));}
        catch(ConditionalCheckFailedException superseded){/* READY or another owner must survive. */}
    }
}
