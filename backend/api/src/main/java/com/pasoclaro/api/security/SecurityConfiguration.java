package com.pasoclaro.api.security;

import com.pasoclaro.api.persistence.DynamoSessionRepository;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.ProblemWriter;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfiguration {
    @Bean
    public SecurityFilterChain security(HttpSecurity http, DynamoSessionRepository sessions,
            SessionTokenService tokens, Clock clock, ProblemWriter writer, Environment environment) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable).httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable).logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable).cors(cors -> {})
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new SessionAccessFilter(sessions, tokens, clock, writer),
                        UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> writer.write(request, response,
                                ApiException.of(401, "UNAUTHORIZED", "Falta una autorización de sesión válida.")))
                        .accessDeniedHandler((request, response, error) -> writer.write(request, response,
                                ApiException.of(403, "ACCESS_DENIED", "No se permite esta operación."))))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                            .requestMatchers("/actuator/health", "/error").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/v1/sessions").permitAll();
                    if (environment.matchesProfiles("local"))
                        auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    auth.requestMatchers("/api/v1/sessions/**").authenticated().anyRequest().denyAll();
                });
        return http.build();
    }
}
