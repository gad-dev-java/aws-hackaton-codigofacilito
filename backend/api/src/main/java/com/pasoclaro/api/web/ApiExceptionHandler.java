package com.pasoclaro.api.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import software.amazon.awssdk.core.exception.SdkException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class);
    private final ProblemWriter writer;
    public ApiExceptionHandler(ProblemWriter writer) { this.writer = writer; }
    private ResponseEntity<ApiProblem> response(HttpServletRequest request, ApiException error) {
        var builder = ResponseEntity.status(error.status()).header("Cache-Control", "no-store")
                .header("Content-Type", "application/problem+json");
        if (error.retryable()) builder.header("Retry-After", "1");
        return builder.body(writer.problem(request, error));
    }
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiProblem> business(HttpServletRequest request, ApiException error) {
        return response(request, error);
    }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiProblem> invalid(HttpServletRequest request, MethodArgumentNotValidException error) {
        var errors = error.getBindingResult().getFieldErrors().stream().map(field -> {
            String code = List.of("confirmed", "reviewConfirmed").contains(field.getField())
                    ? "REQUIRED_CONFIRMATION" : "INVALID_VALUE";
            return new ApiProblem.FieldError(null, "/" + field.getField(), code, "Revisa este dato antes de continuar.");
        }).toList();
        return response(request, new ApiException(422, "VALIDATION_FAILED", "Revisa los datos indicados.",
                false, null, null, errors));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingRequestHeaderException.class, ConstraintViolationException.class})
    ResponseEntity<ApiProblem> malformed(HttpServletRequest request, Exception ignored) {
        return response(request, ApiException.of(400, "INVALID_REQUEST", "La solicitud no tiene el formato esperado."));
    }
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiProblem> media(HttpServletRequest request) {
        return response(request, ApiException.of(415, "UNSUPPORTED_MEDIA_TYPE", "Utiliza una solicitud JSON."));
    }
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiProblem> method(HttpServletRequest request) {
        return response(request, ApiException.of(405, "METHOD_NOT_ALLOWED", "Este método no está disponible."));
    }
    @ExceptionHandler(SdkException.class)
    ResponseEntity<ApiProblem> dependency(HttpServletRequest request) {
        return response(request, ApiException.unavailable("DEPENDENCY_UNAVAILABLE"));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiProblem> unexpected(HttpServletRequest request, Exception error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        LOG.error("requestId={} exceptionType={} causeType={}", request.getAttribute(ProblemWriter.REQUEST_ID),
                error.getClass().getName(), root.getClass().getName());
        return response(request, new ApiException(500, "INTERNAL_ERROR",
                "No pudimos completar la operación. Tu avance confirmado se conserva.", true, null, null, null));
    }
}
