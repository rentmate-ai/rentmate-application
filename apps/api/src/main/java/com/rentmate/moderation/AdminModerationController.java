package com.rentmate.moderation;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.moderation.ModerationDtos.ModerationDecisionRequest;
import com.rentmate.moderation.ModerationDtos.ReportDto;
import com.rentmate.moderation.ModerationDtos.ResolveReportRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminModerationController {

    private final ModerationService moderationService;

    public AdminModerationController(ModerationService moderationService) {
        this.moderationService = moderationService;
    }

    @GetMapping("/listings/review-queue")
    public ApiResponse<List<ListingSummaryDto>> reviewQueue(HttpServletRequest request) {
        return ApiResponse.ok(moderationService.getReviewQueue(), requestId(request));
    }

    @PostMapping("/listings/{listingId}/approve")
    public ApiResponse<ListingDetailDto> approveListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestBody(required = false) ModerationDecisionRequest req,
            HttpServletRequest request) {
        String reason = req != null ? req.reason() : null;
        return ApiResponse.ok(
                moderationService.approveListing(listingId, admin, reason), requestId(request));
    }

    @PostMapping("/listings/{listingId}/reject")
    public ApiResponse<ListingDetailDto> rejectListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestBody(required = false) ModerationDecisionRequest req,
            HttpServletRequest request) {
        String reason = req != null ? req.reason() : null;
        return ApiResponse.ok(
                moderationService.rejectListing(listingId, admin, reason), requestId(request));
    }

    @GetMapping("/reports")
    public ApiResponse<List<ReportDto>> reports(
            @RequestParam(required = false) ReportStatus status, HttpServletRequest request) {
        return ApiResponse.ok(moderationService.listReports(status), requestId(request));
    }

    @PostMapping("/reports/{reportId}/resolve")
    public ApiResponse<ReportDto> resolveReport(
            @PathVariable String reportId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @Valid @RequestBody ResolveReportRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                moderationService.resolveReport(reportId, admin, req), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
