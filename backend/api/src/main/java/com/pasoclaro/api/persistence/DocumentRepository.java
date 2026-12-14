package com.pasoclaro.api.persistence;
import com.pasoclaro.api.config.RuntimeSettings;
import com.pasoclaro.common.document.InputDocument;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
@Repository
public class DocumentRepository {
    private final DynamoDbClient client;
    private final String table;
    private final JsonMapper json;
    public DocumentRepository(DynamoDbClient client,RuntimeSettings settings,JsonMapper json){this.client=client;this.table=settings.tableName();this.json=json;}
    public TransactWriteItem create(InputDocument document){
        if(json.writeValueAsBytes(document).length>16384)throw new IllegalArgumentException("Documento demasiado grande");
        Map<String,Object> values=json.convertValue(document,new TypeReference<>(){});
        var item=new LinkedHashMap<>(DynamoValues.attributeMap(values));
        item.putAll(DynamoSessionRepository.key(document.sessionId(),"DOC#"+document.documentId()));
        return TransactWriteItem.builder().put(b->b.tableName(table).item(item).conditionExpression("attribute_not_exists(PK)")).build();
    }
    public TransactWriteItem replace(InputDocument before,InputDocument after){
        var put=create(after).put().toBuilder().conditionExpression("updatedAt=:updated AND #status=:status AND original=:original AND dispatch=:dispatch AND leaseOwner=:owner AND leaseUntil=:lease")
            .expressionAttributeNames(Map.of("#status","status"))
            .expressionAttributeValues(Map.of(":updated",DynamoValues.value(before.updatedAt().toString()),":status",DynamoValues.value(before.status().name()),
                ":original",DynamoValues.value(json.convertValue(before.original(),Object.class)),":dispatch",DynamoValues.value(before.dispatch()),
                ":owner",DynamoValues.value(before.leaseOwner()),":lease",DynamoValues.value(before.leaseUntil()==null?null:before.leaseUntil().toString()))).build();
        return TransactWriteItem.builder().put(put).build();
    }
    public Optional<InputDocument> get(UUID session,UUID document){
        var raw=client.getItem(b->b.tableName(table).key(DynamoSessionRepository.key(session,"DOC#"+document)).consistentRead(true)).item();
        if(raw.isEmpty())return Optional.empty();
        var plain=DynamoValues.plainMap(raw);plain.remove("PK");plain.remove("SK");
        return Optional.of(json.convertValue(plain,InputDocument.class));
    }
}
