package com.pasoclaro.api.config;

import java.net.URI;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class WebConfiguration {
    @Bean public CorsConfigurationSource corsConfigurationSource(RuntimeSettings settings) {
        URI origin = URI.create(settings.frontendOrigin());
        if (origin.getHost() == null || origin.getUserInfo() != null || origin.getQuery() != null
                || origin.getFragment() != null || !origin.getPath().isEmpty()
                || !List.of("http", "https").contains(origin.getScheme())) {
            throw new IllegalArgumentException("Se requiere un origen CORS exacto");
        }
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(settings.frontendOrigin()));
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
        cors.setExposedHeaders(List.of("X-Request-Id", "Idempotency-Replayed", "Retry-After", "Content-Disposition", "Location"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", cors);
        return source;
    }
}
