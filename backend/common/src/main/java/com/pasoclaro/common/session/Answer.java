package com.pasoclaro.common.session;

import java.time.Instant;
import java.util.Objects;

public record Answer(
        String fieldId, String value, String displayValue,
        boolean confirmed, long revision, Instant updatedAt) {
    public Answer {
        Objects.requireNonNull(fieldId);
        Objects.requireNonNull(displayValue);
        Objects.requireNonNull(updatedAt);
        if (!confirmed || revision < 1) throw new IllegalArgumentException("Respuesta no confirmada");
    }
    @Override public String toString() { return "Answer[fieldId=" + fieldId + ",revision=" + revision + "]"; }
}
