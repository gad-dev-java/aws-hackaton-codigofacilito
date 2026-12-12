package com.pasoclaro.api.storage;

import java.time.Instant;
import java.util.Optional;

public interface PrivateObjectStore {
    record StoredObject(String key, String versionId, String sha256, long sizeBytes) {}
    StoredObject put(String key, byte[] bytes, String mediaType);
    byte[] read(String key, String versionId);
    Optional<StoredObject> latest(String key);
    boolean deleteVersions(String prefix, Instant deadline);
}
