package com.pasoclaro.api.config;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.LambdaLogger;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class HttpApiV2SmokeTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Configuration(proxyBeanMethods = false)
    @Profile("smoke")
    @Import({com.pasoclaro.api.Application.class, PdfProbe.class})
    static class SmokeApplication {}

    @RestController @Profile("smoke")
    public static class PdfProbe {
        static final byte[] PDF = pdf();
        @Bean @Order(0)
        SecurityFilterChain probeSecurity(HttpSecurity http) throws Exception {
            return http.securityMatcher("/__smoke/pdf").csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }
        @PostMapping(value = "/__smoke/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
        public byte[] pdfResponse() { return PDF; }
        private static byte[] pdf() {
            try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
                document.addPage(new PDPage()); document.save(output); return output.toByteArray();
            } catch (Exception e) { throw new IllegalStateException(e); }
        }
    }
    @Test void realAdapterStartsReturnsJsonProblemAndExactPdfBytes() throws Exception {
        var container = com.amazonaws.serverless.proxy.spring.SpringBootLambdaContainerHandler
                .getHttpApiV2ProxyHandler(SmokeApplication.class, "local", "smoke");
        container.getContainerConfig().addBinaryContentTypes("application/pdf");
        var handler = new StreamLambdaHandler(container);
        var health = invoke(handler, "GET", "/actuator/health", Map.of());
        assertThat(((Number) health.get("statusCode")).intValue()).isEqualTo(200);
        var healthBody = JSON.readValue((String) health.get("body"), Map.class);
        assertThat(healthBody.get("status")).isEqualTo("UP");

        var denied = invoke(handler, "GET", "/api/v1/sessions/11111111-1111-4111-8111-111111111111",
                Map.of("authorization", "Bearer invalid"));
        assertThat(((Number) denied.get("statusCode")).intValue()).isEqualTo(401);
        Map<String, Object> problem = JSON.readValue((String) denied.get("body"), new TypeReference<>() {});
        assertThat(problem).containsEntry("code", "UNAUTHORIZED");
        assertThat(problem).doesNotContainKeys("limitScope", "currentRevision", "errors");

        var missing = invoke(handler, "GET", "/api/v1/sessions/11111111-1111-4111-8111-111111111111",
                Map.of("authorization", "Bearer " + new com.pasoclaro.api.security.SessionTokenService().issue().token()));
        assertThat(((Number) missing.get("statusCode")).intValue()).isEqualTo(404);

        var pdf = invoke(handler, "POST", "/__smoke/pdf", Map.of());
        assertThat(((Number) pdf.get("statusCode")).intValue()).isEqualTo(200);
        assertThat(pdf.get("isBase64Encoded")).isEqualTo(true);
        byte[] actual = Base64.getDecoder().decode((String) pdf.get("body"));
        assertThat(actual).isEqualTo(PdfProbe.PDF);
        try (var document = Loader.loadPDF(actual)) { assertThat(document.getNumberOfPages()).isEqualTo(1); }
    }
    private Map<String, Object> invoke(StreamLambdaHandler handler, String method, String path,
            Map<String, String> extraHeaders) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>(extraHeaders);
        headers.put("host", "localhost");
        headers.put("content-type", "application/json");
        var context = Map.of("accountId", "000000000000", "apiId", "local",
                "domainName", "localhost", "domainPrefix", "localhost",
                "requestId", UUID.randomUUID().toString(), "stage", "$default",
                "timeEpoch", System.currentTimeMillis(),
                "http", Map.of("method", method, "path", path, "protocol", "HTTP/1.1",
                        "sourceIp", "127.0.0.1", "userAgent", "PasoClaro-Smoke"));
        var event = Map.of("version", "2.0", "routeKey", "$default", "rawPath", path,
                "rawQueryString", "", "headers", headers, "requestContext", context,
                "body", "", "isBase64Encoded", false);
        Context lambda = mock(Context.class);
        when(lambda.getLogger()).thenReturn(mock(LambdaLogger.class));
        when(lambda.getRemainingTimeInMillis()).thenReturn(30_000);
        when(lambda.getFunctionName()).thenReturn("pasoclaro-smoke");
        when(lambda.getAwsRequestId()).thenReturn(UUID.randomUUID().toString());
        var output = new ByteArrayOutputStream();
        handler.handleRequest(new ByteArrayInputStream(JSON.writeValueAsBytes(event)), output, lambda);
        return JSON.readValue(output.toByteArray(), new TypeReference<>() {});
    }
}
