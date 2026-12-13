package com.pasoclaro.api.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ProblemWriter {
    public static final String REQUEST_ID = "pasoclaro.requestId";
    private final JsonMapper json;
    public ProblemWriter(JsonMapper json) { this.json = json; }
    public ApiProblem problem(HttpServletRequest request, ApiException error) {
        UUID id = request.getAttribute(REQUEST_ID) instanceof UUID value ? value : UUID.randomUUID();
        return new ApiProblem("urn:pasoclaro:problem:" + error.code().toLowerCase(),
                "No se pudo completar la solicitud", error.status(), error.getMessage(),
                "urn:pasoclaro:request:" + id, error.code(), id, error.retryable(),
                error.limitScope(), error.currentRevision(), error.errors());
    }
    public void write(HttpServletRequest request, HttpServletResponse response, ApiException error) throws IOException {
        ApiProblem problem = problem(request, error);
        response.setStatus(error.status());
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Request-Id", problem.requestId().toString());
        if (error.status() == 401) response.setHeader("WWW-Authenticate", "Bearer realm=\"PasoClaro\"");
        if (error.retryable()) response.setHeader("Retry-After", "1");
        json.writeValue(response.getOutputStream(), problem);
    }
}
