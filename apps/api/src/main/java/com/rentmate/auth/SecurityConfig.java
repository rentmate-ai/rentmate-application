package com.rentmate.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.api.ApiError;
import com.rentmate.common.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;
    private final List<String> allowedOrigins;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            ObjectMapper objectMapper,
            @Value("${rentmate.security.cors-allowed-origins:http://localhost:3000,http://127.0.0.1:3000}")
                    String corsOrigins) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.objectMapper = objectMapper;
        this.allowedOrigins =
                Arrays.stream(corsOrigins.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .headers(
                        headers ->
                                headers.contentSecurityPolicy(
                                                csp ->
                                                        csp.policyDirectives(
                                                                "default-src 'self'; frame-ancestors 'none'"))
                                        .frameOptions(frame -> frame.deny())
                                        .referrerPolicy(
                                                ref ->
                                                        ref.policy(
                                                                org.springframework.security.web.header.writers
                                                                        .ReferrerPolicyHeaderWriter
                                                                        .ReferrerPolicy
                                                                        .STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(
                        exceptions ->
                                exceptions
                                        .authenticationEntryPoint(
                                                (req, res, ex) -> {
                                                    res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                                                    res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                                                    String requestId =
                                                            String.valueOf(req.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
                                                    objectMapper.writeValue(
                                                            res.getWriter(),
                                                            ApiError.of("UNAUTHORIZED", "Authentication required.", requestId));
                                                })
                                        .accessDeniedHandler(
                                                (req, res, ex) -> {
                                                    res.setStatus(HttpServletResponse.SC_FORBIDDEN);
                                                    res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                                                    String requestId =
                                                            String.valueOf(req.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
                                                    objectMapper.writeValue(
                                                            res.getWriter(),
                                                            ApiError.of(
                                                                    "FORBIDDEN",
                                                                    "You are not authorized to perform this action.",
                                                                    requestId));
                                                }))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(HttpMethod.GET, "/api/v1/health", "/actuator/health")
                                        .permitAll()
                                        .requestMatchers(HttpMethod.HEAD, "/api/v1/health", "/actuator/health")
                                        .permitAll()
                                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/auth/signup",
                                                "/api/v1/auth/login",
                                                "/api/v1/auth/google",
                                                "/api/v1/auth/refresh",
                                                "/api/v1/auth/logout",
                                                "/api/v1/auth/verify-email",
                                                "/api/v1/auth/resend-verification",
                                                "/api/v1/auth/forgot-password",
                                                "/api/v1/auth/reset-password",
                                                "/api/v1/analytics/visit")
                                        .permitAll()
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/auth/google/config",
                                                "/api/v1/listings",
                                                "/api/v1/listings/*",
                                                "/api/v1/listings/*/reviews",
                                                "/api/v1/app-feedback",
                                                "/api/v1/listings/*/similar",
                                                "/api/v1/listings/*/compare-data",
                                                "/api/v1/search/**",
                                                "/api/v1/recommendations",
                                                "/api/v1/matches/replacements",
                                                "/api/v1/meta/**")
                                        .permitAll()
                                        .requestMatchers(
                                                "/api/v1/admin/sources/**",
                                                "/api/v1/admin/ingestion-runs/**",
                                                "/api/v1/admin/metrics")
                                        .hasAnyRole("ADMIN", "DATA_OPS")
                                        .requestMatchers("/api/v1/admin/**")
                                        .hasRole("ADMIN")
                                        .anyRequest()
                                        .authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
        config.setExposedHeaders(List.of("X-Request-Id"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
