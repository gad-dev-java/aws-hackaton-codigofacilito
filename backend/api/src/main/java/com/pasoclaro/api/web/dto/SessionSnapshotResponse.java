package com.pasoclaro.api.web.dto;

import com.pasoclaro.common.form.FormField;
import com.pasoclaro.common.document.DocumentSummary;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.Answer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record SessionSnapshotResponse(
        UUID sessionId, String status, long revision, Instant createdAt, Instant updatedAt,
        Instant expiresAt, FormDefinition form, InputSource source, Guide guide,
        Map<String, Answer> answers, Progress progress, ExportState export, Integer pollAfterSeconds) {
    public record Created(SessionSnapshotResponse session, String accessToken, String tokenType) {
        @Override public String toString() { return "Created[sessionId=" + session.sessionId() + "]"; }
    }
    public record FormDefinition(
            String templateId, String templateVersion, String title, String language,
            int pageCount, String demoNotice, List<FormField> fields) {}
    public record InputSource(String mode, DocumentSummary document) {}
    public record Guide(String status, String origin, UUID documentId, List<PreparedGuide.Item> items) {}
    public record Progress(
            String currentStep, String currentFieldId, int confirmedCount,
            int requiredConfirmedCount, int totalFields, int requiredFields, boolean canExport) {}
    public record ExportState(String status, ExportResource resource) {}
    public record ExportResource(
            UUID exportId, long revision, String downloadPath, String mediaType,
            String fileName, Instant createdAt, Instant expiresAt) {}
}
