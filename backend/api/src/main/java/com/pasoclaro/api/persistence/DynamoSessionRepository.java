package com.pasoclaro.api.persistence;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.config.RuntimeSettings;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.session.IdempotentIntent;
import com.pasoclaro.common.session.Session;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkServiceException;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.api.persistence.DynamoValues.*;

@Repository
public class DynamoSessionRepository {
    private final DynamoDbClient client;
    private final JsonMapper json;
    private final Clock clock;
    private final DemoProperties config;
    private final String table;
    private final DynamoDbTable<SessionItem> sessions;
    private final DynamoDbTable<IdempotencyItem> intents;

    public DynamoSessionRepository(DynamoDbClient client, DynamoDbEnhancedClient enhanced,
            JsonMapper json, Clock clock, DemoProperties config, RuntimeSettings settings) {
        this.client = client; this.json = json; this.clock = clock; this.config = config;
        table = settings.tableName();
        sessions = enhanced.table(table, TableSchema.fromBean(SessionItem.class));
        intents = enhanced.table(table, TableSchema.fromBean(IdempotencyItem.class));
    }
    public String tableName() { return table; }
    public static String partition(UUID id) { return "SESSION#" + id; }
    public static Map<String, AttributeValue> key(UUID id, String sortKey) {
        return Map.of("PK", value(partition(id)), "SK", value(sortKey));
    }
    public Optional<SessionItem> metadata(UUID id) {
        return Optional.ofNullable(sessions.getItem(b -> b.consistentRead(true)
                .key(Key.builder().partitionValue(partition(id)).sortValue("META").build())));
    }
    public Map<String, AttributeValue> raw(UUID id) {
        return client.getItem(b -> b.tableName(table).key(key(id, "META")).consistentRead(true)).item();
    }
    public Session active(UUID id) {
        Map<String, AttributeValue> raw = raw(id);
        if (raw.isEmpty()) throw ApiException.of(404, "SESSION_NOT_FOUND", "No se pudo abrir este avance.");
        if (Long.parseLong(raw.get("expiresAt").n()) <= clock.instant().getEpochSecond())
            throw ApiException.of(410, "SESSION_EXPIRED", "El tiempo para recuperar este avance terminó.");
        if (!"ACTIVE".equals(raw.get("accessState").s()))
            throw ApiException.of(410, "SESSION_REVOKED", "Este avance fue borrado.");
        var plain = plainMap(raw);
        plain.remove("PK"); plain.remove("SK");
        return json.convertValue(plain, Session.class);
    }
    public Optional<IdempotentIntent> intent(UUID sessionId, UUID id) {
        var raw=client.getItem(b->b.tableName(table).key(key(sessionId,"IDEMP#"+id)).consistentRead(true)).item();
        if(raw.isEmpty())return Optional.empty();
        var plain=plainMap(raw);plain.remove("PK");plain.remove("SK");
        return Optional.of(json.convertValue(plain,IdempotentIntent.class));
    }
    private Map<String, AttributeValue> attributes(Object object, int limit) {
        String encoded = json.writeValueAsString(object);
        if (encoded.getBytes(StandardCharsets.UTF_8).length > limit)
            throw new IllegalStateException("El elemento excede el límite de aplicación");
        Map<String, Object> map = json.convertValue(object, new TypeReference<>() {});
        return attributeMap(map);
    }
    public TransactWriteItem create(Session session) {
        var attrs = new LinkedHashMap<>(attributes(session, config.storage().dynamodb().metaMaxBytes()));
        attrs.putAll(key(session.sessionId(), "META"));
        return TransactWriteItem.builder().put(b -> b.tableName(table).item(attrs)
                .conditionExpression("attribute_not_exists(PK)")).build();
    }
    public TransactWriteItem update(Session session, String condition,
            Map<String, AttributeValue> conditionValues, Map<String, String> conditionNames) {
        var attrs = attributes(session, config.storage().dynamodb().metaMaxBytes());
        var names = new LinkedHashMap<>(conditionNames);
        var values = new LinkedHashMap<>(conditionValues);
        var sets = new java.util.ArrayList<String>();
        int index = 0;
        for (var entry : attrs.entrySet()) {
            String name = "#v" + index, param = ":v" + index++;
            names.put(name, entry.getKey()); values.put(param, entry.getValue());
            sets.add(name + "=" + param);
        }
        return TransactWriteItem.builder().update(b -> b.tableName(table).key(key(session.sessionId(), "META"))
                .updateExpression("SET " + String.join(",", sets)).conditionExpression(condition)
                .expressionAttributeNames(names).expressionAttributeValues(values)).build();
    }
    public TransactWriteItem putIntent(UUID sessionId, IdempotentIntent intent,
            String condition, Map<String, AttributeValue> conditionValues, Map<String, String> conditionNames) {
        if (intent.body() != null && intent.body().getBytes(StandardCharsets.UTF_8).length
                > config.storage().dynamodb().idempotencyBodyMaxBytes())
            throw new IllegalStateException("Respuesta recordada demasiado grande");
        var attrs = new LinkedHashMap<>(attributes(intent, config.storage().dynamodb().idempotencyBodyMaxBytes()));
        attrs.putAll(key(sessionId, "IDEMP#" + intent.idempotencyKey()));
        var put = Put.builder().tableName(table).item(attrs).conditionExpression(condition);
        if (!conditionValues.isEmpty()) put.expressionAttributeValues(conditionValues);
        if (!conditionNames.isEmpty()) put.expressionAttributeNames(conditionNames);
        return TransactWriteItem.builder().put(put.build()).build();
    }
    public void transact(List<TransactWriteItem> actions) {
        String token = UUID.randomUUID().toString();
        var limits = config.limits().outbound();
        long start = System.nanoTime();
        for (int attempt = 1; ; attempt++) {
            try {
                client.transactWriteItems(b -> b.transactItems(actions).clientRequestToken(token));
                return;
            } catch (TransactionCanceledException | IdempotentParameterMismatchException conflict) {
                throw conflict;
            } catch (SdkServiceException error) {
                if (attempt >= limits.maxApplicationAttempts()
                        || !(error.isThrottlingException() || error.statusCode() >= 500)) throw error;
            } catch (SdkClientException error) {
                if (attempt >= limits.maxApplicationAttempts()) throw error;
            }
            if (Duration.ofNanos(System.nanoTime() - start).toSeconds() >= limits.apiTotalDeadlineSeconds())
                throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
            try { Thread.sleep(limits.backoffBaseMilliseconds()); }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt(); throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
            }
        }
    }
    /** Protect every independently mutable part, including leases and counters at the same revision. */
    public Session advance(Session before,Session after) {
        var minimum=before.updatedAt().plusMillis(1);
        var now=clock.instant();
        return after.toBuilder().stateVersion(before.stateVersionValue()+1)
                .updatedAt(now.isAfter(minimum)?now:minimum).build();
    }
    public TransactWriteItem compareAndSet(Session before, Session after) {
        var original=attributes(before,config.storage().dynamodb().metaMaxBytes());
        var values=new LinkedHashMap<String,AttributeValue>();
        if(after.stateVersion()==null || after.stateVersionValue()!=before.stateVersionValue()+1)
            throw new IllegalArgumentException("META debe avanzar su versión de estado");
        values.put(":oldRevision",value(before.revision()));
        String versionCondition=before.stateVersion()==null?"attribute_not_exists(#stateVersion)":"#stateVersion=:oldStateVersion";
        if(before.stateVersion()!=null)values.put(":oldStateVersion",value(before.stateVersion()));
        values.put(":oldUsage",original.get("usage"));
        values.put(":oldLease",original.get("exportLease"));
        values.put(":oldExport",original.get("export"));
        values.put(":active",value("ACTIVE"));
        values.put(":now",value(clock.instant().getEpochSecond()));
        values.put(":hash",value(before.tokenHash()));
        return update(after,
                "("+versionCondition+") AND #revision=:oldRevision AND #usage=:oldUsage AND exportLease=:oldLease AND #export=:oldExport"
                +" AND accessState=:active AND expiresAt>:now AND tokenHash=:hash", values,
                Map.of("#revision","revision","#usage","usage","#export","export","#stateVersion","stateVersion"));
    }
    /** Every lease/reservation writer advances META, so a losing revoker must recalculate. */
    public boolean replaceWithMarker(UUID id,Map<String,AttributeValue> before,Map<String,AttributeValue> marker,CleanupBudget budget) {
        var values=new LinkedHashMap<String,AttributeValue>();
        values.put(":hash",before.get("tokenHash"));values.put(":access",before.get("accessState"));
        values.put(":now",value(clock.instant().getEpochSecond()));
        var version=before.get("stateVersion");
        String guard=version==null?"attribute_not_exists(#version)":"#version=:version";
        if(version!=null)values.put(":version",version);
        var remaining=budget.remaining();
        try {
            client.putItem(b->b.tableName(table).item(marker)
                .conditionExpression("tokenHash=:hash AND accessState=:access AND expiresAt>:now AND ("+guard+")")
                .expressionAttributeNames(Map.of("#version","stateVersion")).expressionAttributeValues(values)
                .overrideConfiguration(o->o.apiCallTimeout(remaining).apiCallAttemptTimeout(remaining)));
            return true;
        } catch(ConditionalCheckFailedException conflict){return false;}
    }
    public List<Map<String,AttributeValue>> dependents(UUID id,CleanupBudget budget) {
        var result=new java.util.ArrayList<Map<String,AttributeValue>>();
        Map<String,AttributeValue> last=Map.of();
        do {
            var remaining=budget.remaining();var start=last;
            var page=client.query(b->b.tableName(table).consistentRead(true).keyConditionExpression("PK=:pk")
                .expressionAttributeValues(Map.of(":pk",value(partition(id)))).exclusiveStartKey(start.isEmpty()?null:start).limit(25)
                .overrideConfiguration(o->o.apiCallTimeout(remaining).apiCallAttemptTimeout(remaining)));
            for(var row:page.items()){
                String sort=row.get("SK").s();
                if(sort.startsWith("DOC#") || sort.startsWith("IDEMP#"))result.add(row);
            }
            last=page.lastEvaluatedKey();
        }while(last!=null && !last.isEmpty());
        budget.remaining();return result;
    }
    public boolean deleteDependents(UUID id,CleanupBudget budget) {
        for(var row:dependents(id,budget)){
            var remaining=budget.remaining();
            client.deleteItem(b->b.tableName(table).key(Map.of("PK",row.get("PK"),"SK",row.get("SK")))
                .overrideConfiguration(o->o.apiCallTimeout(remaining).apiCallAttemptTimeout(remaining)));
        }
        return dependents(id,budget).isEmpty();
    }
}
