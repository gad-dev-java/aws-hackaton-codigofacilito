package com.pasoclaro.api.application;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.DynamoSessionRepository;
import com.pasoclaro.api.storage.PrivateObjectStore;
import java.time.*;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SessionCleanupService {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(SessionCleanupService.class);
    private final DynamoSessionRepository repository;
    private final PrivateObjectStore objects;
    private final Clock clock;
    private final DemoProperties config;
    public SessionCleanupService(DynamoSessionRepository repository,PrivateObjectStore objects,Clock clock,DemoProperties config) {
        this.repository=repository;this.objects=objects;this.clock=clock;this.config=config;
    }
    public void clean(UUID id) {
        try {
            var marker=repository.raw(id);
            if(marker.isEmpty() || !"REVOKED".equals(marker.get("accessState").s()))return;
            var deadline=clock.instant().plusSeconds(3);
            boolean rows=false,files=false;
            try {rows=repository.deleteIntents(id,deadline);}catch(RuntimeException error) {
                LOG.warn("cleanupPhase=intents exceptionType={}",error.getClass().getSimpleName());
            }
            try {files=objects.deleteVersions("exports/"+id+"/",deadline);}catch(RuntimeException error) {
                LOG.warn("cleanupPhase=objects exceptionType={}",error.getClass().getSimpleName());
            }
            // An upload already in flight can finish after the first listing. Keep that state conservative.
            boolean possibleLateUpload="PARTIAL".equals(marker.get("cleanupState").s())
                    && clock.instant().isBefore(Instant.parse(marker.get("revokedAt").s()).plusSeconds(config.http().idempotencyLeaseSeconds()));
            repository.cleanupState(id,rows && files && !possibleLateUpload?"COMPLETE":"PARTIAL");
        } catch(RuntimeException error) {
            LOG.warn("cleanupPhase=marker exceptionType={}",error.getClass().getSimpleName());
            // Revocation is already committed. A later DELETE and lifecycle/TTL can resume physical cleanup.
        }
    }
}
