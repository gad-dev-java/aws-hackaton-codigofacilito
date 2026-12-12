package com.pasoclaro.common.session;

import java.time.Instant;
import java.util.UUID;

public record Export(
        UUID exportId, long revision, String objectKey, String versionId,
        long sizeBytes, String sha256, Instant createdAt, Instant expiresAt, String status) {
    public Export outdated() {
        return new Export(exportId, revision, objectKey, versionId, sizeBytes,
                sha256, createdAt, expiresAt, "OUTDATED");
    }
    public String downloadPath(UUID sessionId) {
        return "/sessions/" + sessionId + "/exports/" + exportId + "/content";
    }
    public String mediaType() { return "application/pdf"; }
    public String fileName() { return "inscripcion-taller-demo-v1.pdf"; }
}
