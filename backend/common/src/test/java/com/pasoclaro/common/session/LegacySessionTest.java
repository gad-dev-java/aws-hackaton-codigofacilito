package com.pasoclaro.common.session;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
class LegacySessionTest {
    final JsonMapper json=JsonMapper.builder().build();
    @Test void legacyMissingCountersAndVersionKeepTheirPhysicalShape() {
        var session=json.readValue("{\"sessionId\":\"11111111-1111-4111-8111-111111111111\",\"usage\":{\"confirmedWrites\":2,\"exportGenerations\":1}}",Session.class);
        var encoded=json.readTree(json.writeValueAsString(session));
        assertThat(encoded.has("stateVersion")).isFalse();
        assertThat(encoded.path("usage").has("documentAttempts")).isFalse();
        assertThat(session.usage().confirmedWrites()).isEqualTo(2);
    }
    @Test void uploadedDocumentSummaryIsNotDeserializedAsUuid() {
        var session=json.readValue("{\"stateVersion\":1,\"inputMode\":\"UPLOAD\",\"activeDocument\":{\"documentId\":\"22222222-2222-4222-8222-222222222222\",\"status\":\"AWAITING_UPLOAD\",\"fileName\":\"prueba.pdf\",\"contentType\":\"application/pdf\",\"fileSizeBytes\":100}}",Session.class);
        assertThat(json.readTree(json.writeValueAsString(session)).path("stateVersion").asInt()).isEqualTo(1);
        assertThat(json.writeValueAsString(session)).contains("AWAITING_UPLOAD");
    }
}
