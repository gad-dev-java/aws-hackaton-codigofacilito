package com.pasoclaro.api.storage;

import java.time.Instant;
import java.util.Optional;

public interface PrivateObjectStore {
    record StoredObject(String key, String versionId, String sha256, long sizeBytes) {}
    StoredObject put(String key, byte[] bytes, String mediaType);
    byte[] read(String key, String versionId);
    Optional<StoredObject> latest(String key);
    record ObjectInfo(StoredObject object,String mediaType,java.util.Map<String,String> metadata) {
        public ObjectInfo { metadata=java.util.Map.copyOf(metadata); }
    }
    ObjectInfo headVersion(String key,String versionId);
    StoredObject copyVersion(String sourceKey,String versionId,String destinationKey,String fingerprint);
    default byte[] readBounded(String key,String versionId,int maximum) {
        if(maximum<1)throw new IllegalArgumentException("Límite inválido");
        byte[] bytes=read(key,versionId);
        if(bytes.length>maximum)throw new IllegalArgumentException("Objeto demasiado grande");
        return bytes;
    }
    default StoredObject copyVersion(String sourceKey,String versionId,String destinationKey,String fingerprint,java.time.Duration budget){
        if(budget.isNegative() || budget.isZero())throw new IllegalArgumentException("Plazo de copia agotado");
        return copyVersion(sourceKey,versionId,destinationKey,fingerprint);
    }
    default Optional<StoredObject> completedCopy(String sourceKey,String versionId,String destinationKey,String fingerprint,java.time.Duration budget){
        if(budget.isNegative() || budget.isZero())throw new IllegalArgumentException("Plazo de copia agotado");
        var latest=latest(destinationKey);
        if(latest.isEmpty())return Optional.empty();
        var head=headVersion(destinationKey,latest.get().versionId());
        if(!fingerprint.equals(head.metadata().get("copy-fingerprint")) || !versionId.equals(head.metadata().get("source-version")))
            throw new IllegalStateException("Destino de copia incompatible");
        return Optional.of(head.object());
    }
    default boolean versionsEmpty(String prefix,com.pasoclaro.api.persistence.CleanupBudget budget){return false;}
    default boolean deleteVersions(String prefix,com.pasoclaro.api.persistence.CleanupBudget budget){
        budget.remaining();return deleteVersions(prefix,budget.deadline());
    }
    boolean deleteVersions(String prefix, Instant deadline);
}
