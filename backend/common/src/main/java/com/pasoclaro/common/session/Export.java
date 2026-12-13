package com.pasoclaro.common.session;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;

public record Export(
        UUID exportId, long revision, String objectKey, String versionId,
        long sizeBytes, String sha256, Instant createdAt, Instant expiresAt, String status,
        @JsonInclude(JsonInclude.Include.NON_NULL) String templateAssetHash) {
    public Export outdated() {
        return new Export(exportId, revision, objectKey, versionId, sizeBytes,
                sha256, createdAt, expiresAt, "OUTDATED", templateAssetHash);
    }
    public String downloadPath(UUID sessionId) {
        return "/sessions/" + sessionId + "/exports/" + exportId + "/content";
    }
    public String mediaType() { return "application/pdf"; }
    public String fileName() { return "inscripcion-taller-demo-v1.pdf"; }
}
