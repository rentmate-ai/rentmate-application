package com.rentmate.analytics;

import com.rentmate.analytics.AnalyticsDtos.AdminAnalyticsDto;
import com.rentmate.analytics.AnalyticsDtos.TrackVisitRequest;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    public AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @PostMapping("/analytics/visit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void trackVisit(
            @Valid @RequestBody TrackVisitRequest req,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        analyticsService.recordVisit(req, principal != null ? principal.userId() : null);
    }

    @GetMapping("/admin/analytics")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<AdminAnalyticsDto> getAdminAnalytics(HttpServletRequest request) {
        return ApiResponse.ok(
                analyticsService.getAdminAnalytics(),
                String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR)));
    }
}
