package com.rentmate.common.api;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health(HttpServletRequest request) {
        String requestId = String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
        return ApiResponse.ok(
                Map.of(
                        "service", "rentmate-api",
                        "status", "UP",
                        "database", "mongodb",
                        "timestamp", Instant.now().toString()),
                requestId);
    }
}
