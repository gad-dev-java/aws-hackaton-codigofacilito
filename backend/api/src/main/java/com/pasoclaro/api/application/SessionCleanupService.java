package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.PrivateObjectStore;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import static com.pasoclaro.api.persistence.DynamoValues.value;

@Service
public class SessionCleanupService {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(SessionCleanupService.class);
    private final DynamoSessionRepository repository;
    private final PrivateObjectStore objects;
    private final Clock clock;
    public SessionCleanupService(DynamoSessionRepository repository,PrivateObjectStore objects,Clock clock) {
        this.repository=repository;this.objects=objects;this.clock=clock;
    }
    public void clean(UUID id) {
        Map<String,software.amazon.awssdk.services.dynamodb.model.AttributeValue> marker=null;
        try {
            marker=repository.raw(id);
            if(marker.isEmpty() || !"REVOKED".equals(marker.get("accessState").s())
                    || !marker.containsKey("cleanupNotBefore"))return;
            var budget=new CleanupBudget(clock,Duration.ofSeconds(3));
            boolean complete=repository.deleteDependents(id,budget);
            for(String area:List.of("uploads","analyses","exports")){
                complete=objects.deleteVersions(area+"/"+id+"/",budget) && complete;
            }
            complete=complete && !clock.instant().isBefore(Instant.parse(marker.get("cleanupNotBefore").s()));
            if(complete){
                complete=repository.dependents(id,budget).isEmpty();
                for(String area:List.of("uploads","analyses","exports"))
                    complete=objects.versionsEmpty(area+"/"+id+"/",budget) && complete;
            }
            changeState(id,marker,complete?"COMPLETE":"PARTIAL",budget);
        } catch(RuntimeException error) {
            LOG.warn("cleanupPhase=session exceptionType={}",error.getClass().getSimpleName());
            // A failed pass must also downgrade an earlier COMPLETE; dates and TTL stay immutable.
            if(marker!=null && !marker.isEmpty() && marker.containsKey("stateVersion"))try{
                changeState(id,marker,"PARTIAL",new CleanupBudget(clock,Duration.ofMillis(500)));
            }catch(RuntimeException ignored){/* Never undo committed revocation. */}
        }
    }
    private void changeState(UUID id,Map<String,software.amazon.awssdk.services.dynamodb.model.AttributeValue> marker,
            String state,CleanupBudget budget){
        var next=new LinkedHashMap<>(marker);next.put("cleanupState",value(state));
        next.put("stateVersion",value(Long.parseLong(marker.get("stateVersion").n())+1));
        repository.replaceWithMarker(id,marker,next,budget);
    }
}
