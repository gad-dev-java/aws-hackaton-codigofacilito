package com.pasoclaro.api.web;

import java.util.List;

public final class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final boolean retryable;
    private final Long currentRevision;
    private final String limitScope;
    private final List<ApiProblem.FieldError> errors;
    public ApiException(int status, String code, String message, boolean retryable,
            Long currentRevision, String limitScope, List<ApiProblem.FieldError> errors) {
        super(message); this.status = status; this.code = code; this.retryable = retryable;
        this.currentRevision = currentRevision; this.limitScope = limitScope; this.errors = errors;
    }
    public static ApiException of(int status, String code, String message) {
        return new ApiException(status, code, message, false, null, null, null);
    }
    public static ApiException unavailable(String code) {
        return new ApiException(503, code, "No pudimos completar la operación. Tu avance confirmado se conserva.",
                true, null, null, null);
    }
    public static ApiException conflict(long revision) {
        return new ApiException(409, "REVISION_CONFLICT", "Hay una versión más reciente. Revisa el avance guardado.",
                false, revision, null, null);
    }
    public static ApiException quota(String scope) {
        return new ApiException(429, "RATE_LIMITED", "Se alcanzó el límite de esta demostración.",
                false, null, scope, null);
    }
    public int status() { return status; }
    public String code() { return code; }
    public boolean retryable() { return retryable; }
    public Long currentRevision() { return currentRevision; }
    public String limitScope() { return limitScope; }
    public List<ApiProblem.FieldError> errors() { return errors; }
}
