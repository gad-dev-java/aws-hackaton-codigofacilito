package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.ApiException;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import static com.pasoclaro.api.persistence.DynamoValues.value;

@Service
public class SessionLifecycleService {
    private final DynamoSessionRepository repository;
    private final SessionCleanupService cleanup;
    private final Clock clock;
    public SessionLifecycleService(DynamoSessionRepository repository,SessionCleanupService cleanup,Clock clock) {
        this.repository=repository;this.cleanup=cleanup;this.clock=clock;
    }
    /** The HTTP access filter already checked the same token, including repeated DELETE. */
    public void delete(UUID id) {
        var item=repository.raw(id);
        if(item.isEmpty())throw ApiException.of(404,"SESSION_NOT_FOUND","No se pudo abrir este avance.");
        if(Long.parseLong(item.get("expiresAt").n())<=clock.instant().getEpochSecond())
            throw ApiException.of(410,"SESSION_EXPIRED","El tiempo para recuperar este avance terminó.");
        if(!"REVOKED".equals(item.get("accessState").s())) {
            var marker=new LinkedHashMap<>(DynamoSessionRepository.key(id,"META"));
            marker.put("sessionId",value(id.toString()));marker.put("tokenHash",item.get("tokenHash"));
            marker.put("accessState",value("REVOKED"));marker.put("expiresAt",item.get("expiresAt"));
            marker.put("revokedAt",value(clock.instant().toString()));
            boolean inFlight=item.get("exportLease")!=null && item.get("exportLease").hasM();
            marker.put("cleanupState",value(inFlight?"PARTIAL":"PENDING"));
            repository.replaceWithMarker(id,marker,item.get("tokenHash").s());
        }
        cleanup.clean(id);
    }
}
