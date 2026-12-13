package com.pasoclaro.api.web;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.config.RuntimeSettings;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component @Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestPolicyFilter extends OncePerRequestFilter {
    private final DemoProperties config;
    private final RuntimeSettings settings;
    private final Clock clock;
    private final ProblemWriter writer;
    private double tokens;
    private long lastMillis;
    public RequestPolicyFilter(DemoProperties config, RuntimeSettings settings, Clock clock, ProblemWriter writer) {
        this.config = config; this.settings = settings; this.clock = clock; this.writer = writer;
        tokens = config.http().throttleBurst(); lastMillis = clock.millis();
    }
    private synchronized boolean acquire() {
        long now = clock.millis();
        tokens = Math.min(config.http().throttleBurst(),
                tokens + Math.max(0, now - lastMillis) * config.http().throttleRatePerSecond() / 1000);
        lastMillis = now;
        if (tokens < 1) return false;
        tokens -= 1; return true;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        UUID id = UUID.randomUUID(); request.setAttribute(ProblemWriter.REQUEST_ID, id);
        response.setHeader("X-Request-Id", id.toString());
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (request.getRequestURI().startsWith("/api/v1/") && !"OPTIONS".equals(request.getMethod())) {
            if (settings.enforceRateLimit() && !acquire()) {
                writer.write(request, response, new ApiException(429, "RATE_LIMITED",
                        "Espera un momento antes de reintentar.", true, null, "REQUEST_RATE", null)); return;
            }
            int maximum = config.http().requestJsonMaxBytes();
            if (request.getContentLengthLong() > maximum) {
                writer.write(request, response, ApiException.of(413, "PAYLOAD_TOO_LARGE", "La solicitud es demasiado grande.")); return;
            }
            if (request.getContentType() != null
                    && request.getContentType().toLowerCase(Locale.ROOT).startsWith("application/json")) {
                byte[] bytes = request.getInputStream().readNBytes(maximum + 1);
                if (bytes.length > maximum) {
                    writer.write(request, response, ApiException.of(413, "PAYLOAD_TOO_LARGE", "La solicitud es demasiado grande.")); return;
                }
                request = new BufferedRequest(request, bytes);
            }
        }
        chain.doFilter(request, response);
    }
    private static final class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] bytes;
        BufferedRequest(HttpServletRequest request, byte[] bytes) { super(request); this.bytes = bytes; }
        @Override public int getContentLength() { return bytes.length; }
        @Override public long getContentLengthLong() { return bytes.length; }
        @Override public ServletInputStream getInputStream() {
            var input = new ByteArrayInputStream(bytes);
            return new ServletInputStream() {
                @Override public int read() { return input.read(); }
                @Override public boolean isFinished() { return input.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    try {
                        if (!isFinished()) listener.onDataAvailable();
                        if (isFinished()) listener.onAllDataRead();
                    } catch (IOException e) { listener.onError(e); }
                }
            };
        }
        @Override public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
