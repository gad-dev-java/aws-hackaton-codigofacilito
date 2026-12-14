package com.pasoclaro.api.web.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class SessionRequests {
    private SessionRequests() {}
    public record Create(
            @NotBlank @Pattern(regexp = "taller-demo") String templateId,
            @NotBlank @Pattern(regexp = "v1") String templateVersion,
            @NotBlank @Pattern(regexp = "EXAMPLE|UPLOAD") String inputMode) {}
    public record Save(
            @com.fasterxml.jackson.annotation.JsonProperty(required=true) @Size(max = 1024) String value,
            @NotNull @AssertTrue Boolean confirmed,
            @NotNull @PositiveOrZero Long expectedRevision) {}
    public record ExportRequest(
            @NotNull @PositiveOrZero Long expectedRevision,
            @NotNull @AssertTrue Boolean reviewConfirmed) {}
}
