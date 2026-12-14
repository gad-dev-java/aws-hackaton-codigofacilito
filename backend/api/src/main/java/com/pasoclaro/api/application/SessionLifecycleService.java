package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.ApiException;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import static com.pasoclaro.api.persistence.DynamoValues.value;

@Service
public class SessionLifecycleService {
    private final DynamoSessionRepository repository;
    private final SessionCleanupService cleanup;
    private final Clock clock;
    public SessionLifecycleService(DynamoSessionRepository repository,SessionCleanupService cleanup,Clock clock) {
        this.repository=repository;this.cleanup=cleanup;this.clock=clock;
    }
    /** Access filter authenticates the original token, including repeated DELETE. */
    public void delete(UUID id) {
        var budget=new CleanupBudget(clock,Duration.ofSeconds(3));
        for(int attempt=0;attempt<5;attempt++){
            budget.remaining();var item=repository.raw(id);
            if(item.isEmpty())throw ApiException.of(404,"SESSION_NOT_FOUND","No se pudo abrir este avance.");
            if(Long.parseLong(item.get("expiresAt").n())<=clock.instant().getEpochSecond())
                throw ApiException.of(410,"SESSION_EXPIRED","El tiempo para recuperar este avance terminó.");
            if("REVOKED".equals(item.get("accessState").s())){
                if(item.containsKey("cleanupNotBefore") && item.containsKey("stateVersion")
                        && item.containsKey("revokedAt") && item.containsKey("cleanupState") && !"PENDING".equals(item.get("cleanupState").s())){
                    cleanup.clean(id);return;
                }
                var marker=new LinkedHashMap<>(item);
                Instant revoked=item.containsKey("revokedAt")?Instant.parse(item.get("revokedAt").s()):clock.instant();
                marker.put("revokedAt",value(revoked.toString()));
                marker.putIfAbsent("cleanupNotBefore",value(revoked.plusSeconds(110).toString()));
                if(!marker.containsKey("cleanupState") || "PENDING".equals(marker.get("cleanupState").s()))
                    marker.put("cleanupState",value("REQUESTED"));
                marker.put("stateVersion",value(version(item)+1));
                if(repository.replaceWithMarker(id,item,marker,budget)){cleanup.clean(id);return;}
            }else{
                Instant revoked=clock.instant(),cutoff=revoked.plusSeconds(110);
                for(var row:repository.dependents(id,budget)){
                    cutoff=later(cutoff,row.get("uploadExpiresAt"));cutoff=later(cutoff,row.get("leaseUntil"));
                }
                var export=item.get("exportLease");
                if(export!=null && export.hasM())cutoff=later(cutoff,export.m().get("leaseUntil"));
                var marker=new LinkedHashMap<>(DynamoSessionRepository.key(id,"META"));
                marker.put("sessionId",value(id.toString()));marker.put("tokenHash",item.get("tokenHash"));
                marker.put("accessState",value("REVOKED"));marker.put("expiresAt",item.get("expiresAt"));
                marker.put("revokedAt",value(revoked.toString()));marker.put("cleanupState",value("REQUESTED"));
                marker.put("cleanupNotBefore",value(cutoff.toString()));marker.put("stateVersion",value(version(item)+1));
                if(repository.replaceWithMarker(id,item,marker,budget)){cleanup.clean(id);return;}
            }
        }
        throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
    }
    private Instant later(Instant current,AttributeValue candidate){
        if(candidate==null || Boolean.TRUE.equals(candidate.nul()))return current;
        Instant value=candidate.n()!=null?Instant.ofEpochSecond(Long.parseLong(candidate.n())):Instant.parse(candidate.s());return value.isAfter(current)?value:current;
    }
    private long version(Map<String,AttributeValue> row){
        return row.containsKey("stateVersion")?Long.parseLong(row.get("stateVersion").n()):0;
    }
}
