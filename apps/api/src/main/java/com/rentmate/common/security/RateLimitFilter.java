package com.rentmate.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.api.ApiError;
import com.rentmate.common.api.RequestIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sliding-window rate limiter for authentication, inquiry, and reporting endpoints.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private record WindowCounter(long windowStartEpochSec, int count) {}

    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final int maxRequestsPerMinute;
    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RateLimitFilter(
            ObjectMapper objectMapper,
            @Value("${rentmate.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${rentmate.security.rate-limit.max-per-minute:30}") int maxRequestsPerMinute) {
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled || !isRateLimitedEndpoint(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientKey = resolveClientIp(request) + ":" + bucketName(request.getRequestURI());
        long currentMinute = Instant.now().getEpochSecond() / 60;

        WindowCounter updated =
                counters.compute(
                        clientKey,
                        (k, prev) -> {
                            if (prev == null || prev.windowStartEpochSec() != currentMinute) {
                                return new WindowCounter(currentMinute, 1);
                            }
                            return new WindowCounter(currentMinute, prev.count() + 1);
                        });

        if (updated.count() > maxRequestsPerMinute) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            String requestId = String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
            objectMapper.writeValue(
                    response.getWriter(),
                    ApiError.of(
                            "RATE_LIMIT_EXCEEDED",
                            "Too many requests. Please try again shortly.",
                            requestId));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isRateLimitedEndpoint(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        return uri.startsWith("/api/v1/auth/")
                || uri.endsWith("/inquiries")
                || "/api/v1/reports".equals(uri);
    }

    private String bucketName(String uri) {
        if (uri.startsWith("/api/v1/auth/")) return "auth";
        if (uri.endsWith("/inquiries")) return "inquiry";
        return "report";
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
