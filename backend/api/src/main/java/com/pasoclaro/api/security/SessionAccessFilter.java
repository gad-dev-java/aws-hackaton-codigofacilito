package com.pasoclaro.api.security;

import com.pasoclaro.api.persistence.DynamoSessionRepository;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import software.amazon.awssdk.core.exception.SdkException;

public class SessionAccessFilter extends OncePerRequestFilter {
    private static final Pattern BEARER = Pattern.compile("Bearer ([A-Za-z0-9_-]{43})", Pattern.CASE_INSENSITIVE);
    private final DynamoSessionRepository sessions;
    private final SessionTokenService tokens;
    private final Clock clock;
    private final ProblemWriter writer;
    public SessionAccessFilter(DynamoSessionRepository sessions, SessionTokenService tokens, Clock clock, ProblemWriter writer) {
        this.sessions = sessions; this.tokens = tokens; this.clock = clock; this.writer = writer;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equals(request.getMethod()) || !request.getRequestURI().startsWith("/api/v1/sessions/");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String header = request.getHeader("Authorization");
            var matcher = BEARER.matcher(header == null ? "" : header);
            if (!matcher.matches()) throw ApiException.of(401, "UNAUTHORIZED", "Falta una autorización de sesión válida.");
            String remainder = request.getRequestURI().substring("/api/v1/sessions/".length());
            String rawId = remainder.split("/", -1)[0];
            UUID id;
            try {
                id = UUID.fromString(rawId);
                if (!id.toString().equalsIgnoreCase(rawId)) throw new IllegalArgumentException();
            } catch (IllegalArgumentException e) { throw ApiException.of(400, "INVALID_SESSION_ID", "El identificador no es válido."); }
            var item = sessions.metadata(id).orElseThrow(() ->
                    ApiException.of(404, "SESSION_NOT_FOUND", "No se pudo abrir este avance."));
            if (!tokens.matches(matcher.group(1), item.getTokenHash()))
                throw ApiException.of(404, "SESSION_NOT_FOUND", "No se pudo abrir este avance.");
            if (item.getExpiresAt() <= clock.instant().getEpochSecond())
                throw ApiException.of(410, "SESSION_EXPIRED", "El tiempo para recuperar este avance terminó.");
            boolean delete = "DELETE".equals(request.getMethod()) && remainder.equals(rawId);
            if (!"ACTIVE".equals(item.getAccessState()) && !delete)
                throw ApiException.of(410, "SESSION_REVOKED", "Este avance fue borrado.");
            request.setAttribute("pasoclaro.sessionId", id);
            request.setAttribute("pasoclaro.access", item);
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(id, null, List.of()));
            chain.doFilter(request, response);
        } catch (ApiException error) { writer.write(request, response, error); }
        catch (SdkException error) { writer.write(request, response, ApiException.unavailable("DEPENDENCY_UNAVAILABLE")); }
    }
}
