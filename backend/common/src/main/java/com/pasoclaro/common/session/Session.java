package com.pasoclaro.common.session;

import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.document.DocumentSummary;
import com.fasterxml.jackson.annotation.JsonInclude;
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
        DocumentSummary activeDocument, PreparedGuide.Reference guide, long revision,
        Map<String, Answer> answers, String currentStep, String currentFieldId, Export export,
        Usage usage, ExportLease exportLease, Instant revokedAt, String cleanupState, @JsonInclude(JsonInclude.Include.NON_NULL) Long stateVersion) {
    public Session {
        if (answers != null) answers = Collections.unmodifiableMap(new LinkedHashMap<>(answers));
    }
    public record Usage(int confirmedWrites, int exportGenerations,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer documentAttempts) {
        public Usage(int confirmedWrites,int exportGenerations){this(confirmedWrites,exportGenerations,null);}
        public int documentCount(){return documentAttempts==null?0:documentAttempts;}
        public Usage withConfirmedWrite(){return new Usage(confirmedWrites+1,exportGenerations,documentAttempts);}
        public Usage withExportGeneration(boolean add){return new Usage(confirmedWrites,exportGenerations+(add?1:0),documentAttempts);}
    }
    public long stateVersionValue(){return stateVersion==null?0:stateVersion;}
    public record ExportLease(
            String owner, long leaseUntil, long revision, UUID exportId, String objectKey) {}
    public boolean guideReady() {
        if(guide==null || !"READY".equals(guide.status()))return false;
        if("EXAMPLE".equals(inputMode))return activeDocument==null && "PREPARED".equals(guide.origin()) && guide.documentId()==null;
        return "UPLOAD".equals(inputMode) && activeDocument!=null
            && activeDocument.status()==com.pasoclaro.common.document.DocumentStatus.READY
            && activeDocument.documentId().equals(guide.documentId())
            && "GENERATED".equals(guide.origin()) && guide.contextHash()!=null;
    }
    public boolean hasCurrentExport(String templateAssetHash) {
        return guideReady() && templateAssetHash != null && export != null && "READY".equals(export.status()) && export.revision() == revision
                && java.util.Objects.equals(export.templateAssetHash(),templateAssetHash);
    }
    @Override public String toString() {
        return "Session[sessionId=" + sessionId + ",revision=" + revision + ",accessState=" + accessState + "]";
    }
}
