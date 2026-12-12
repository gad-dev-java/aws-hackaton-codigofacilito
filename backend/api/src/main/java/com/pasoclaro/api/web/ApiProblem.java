package com.pasoclaro.api.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiProblem(
        String type, String title, int status, String detail, String instance,
        String code, UUID requestId, boolean retryable, String limitScope,
        Long currentRevision, List<FieldError> errors) {
    public record FieldError(String fieldId, String pointer, String code, String message) {}
}
