package com.pasoclaro.common.session;

import com.pasoclaro.common.form.PreparedGuide;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;

@Builder(toBuilder = true)
public record Session(
        UUID sessionId, String tokenHash, Instant createdAt, Instant updatedAt, long expiresAt,
        String accessState, String templateId, String templateVersion, String inputMode,
        UUID activeDocument, PreparedGuide.Reference guide, long revision,
        Map<String, Answer> answers, String currentStep, String currentFieldId, Export export,
        Usage usage, ExportLease exportLease, Instant revokedAt, String cleanupState) {
    public Session {
        if (answers != null) answers = Collections.unmodifiableMap(new LinkedHashMap<>(answers));
    }
    public record Usage(int confirmedWrites, int exportGenerations) {}
    public record ExportLease(
            String owner, long leaseUntil, long revision, UUID exportId, String objectKey) {}
    public boolean hasCurrentExport(String templateAssetHash) {
        return templateAssetHash != null && export != null && "READY".equals(export.status()) && export.revision() == revision
                && java.util.Objects.equals(export.templateAssetHash(),templateAssetHash);
    }
    @Override public String toString() {
        return "Session[sessionId=" + sessionId + ",revision=" + revision + ",accessState=" + accessState + "]";
    }
}
