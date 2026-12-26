package com.rentmate.admin;

import com.rentmate.admin.AdminControlDtos.AdminListingDetailDto;
import com.rentmate.admin.AdminControlDtos.AdminOverviewDto;
import com.rentmate.admin.AdminControlDtos.AdminReviewDetailDto;
import com.rentmate.admin.AdminControlDtos.AdminUserDetailDto;
import com.rentmate.admin.AdminControlDtos.BlockListingRequest;
import com.rentmate.admin.AdminControlDtos.BlockUserRequest;
import com.rentmate.admin.AdminControlDtos.UpdateUserRolesRequest;
import com.rentmate.audit.AuditEventDocument;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.review.ReviewService;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminControlController {

    private final AdminControlService adminControlService;
    private final ReviewService reviewService;

    public AdminControlController(
            AdminControlService adminControlService, ReviewService reviewService) {
        this.adminControlService = adminControlService;
        this.reviewService = reviewService;
    }

    @GetMapping("/overview")
    public ApiResponse<AdminOverviewDto> overview(HttpServletRequest request) {
        return ApiResponse.ok(adminControlService.getOverview(), requestId(request));
    }

    @GetMapping("/users")
    public ApiResponse<List<AdminUserDetailDto>> listUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) UserRole role,
            HttpServletRequest request) {
        return ApiResponse.ok(adminControlService.listUsers(q, status, role), requestId(request));
    }

    @PostMapping("/users/{userId}/block")
    public ApiResponse<AdminUserDetailDto> blockUser(
            @PathVariable String userId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestBody(required = false) BlockUserRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                adminControlService.blockUser(userId, admin, req), requestId(request));
    }

    @PostMapping("/users/{userId}/unblock")
    public ApiResponse<AdminUserDetailDto> unblockUser(
            @PathVariable String userId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            HttpServletRequest request) {
        return ApiResponse.ok(
                adminControlService.unblockUser(userId, admin), requestId(request));
    }

    @PatchMapping("/users/{userId}/roles")
    public ApiResponse<AdminUserDetailDto> updateUserRoles(
            @PathVariable String userId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @Valid @RequestBody UpdateUserRolesRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                adminControlService.updateUserRoles(userId, admin, req.roles()), requestId(request));
    }

    @GetMapping("/listings")
    public ApiResponse<List<AdminListingDetailDto>> listListings(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ListingStatus status,
            HttpServletRequest request) {
        return ApiResponse.ok(adminControlService.listAllListings(q, status), requestId(request));
    }

    @PostMapping("/listings/{listingId}/block")
    public ApiResponse<AdminListingDetailDto> blockListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestBody(required = false) BlockListingRequest req,
            HttpServletRequest request) {
        String reason = req != null ? req.reason() : null;
        return ApiResponse.ok(
                adminControlService.blockListing(listingId, admin, reason), requestId(request));
    }

    @PostMapping("/listings/{listingId}/unblock")
    public ApiResponse<AdminListingDetailDto> unblockListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestBody(required = false) BlockListingRequest req,
            HttpServletRequest request) {
        String reason = req != null ? req.reason() : null;
        return ApiResponse.ok(
                adminControlService.unblockListing(listingId, admin, reason), requestId(request));
    }

    @DeleteMapping("/listings/{listingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestParam(required = false) String reason) {
        adminControlService.deleteListing(listingId, admin, reason);
    }

    @GetMapping("/reviews")
    public ApiResponse<List<AdminReviewDetailDto>> listReviews(HttpServletRequest request) {
        return ApiResponse.ok(adminControlService.listReviews(), requestId(request));
    }

    @DeleteMapping("/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(
            @PathVariable String reviewId,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        reviewService.deleteReview(reviewId, admin);
    }

    @GetMapping("/audit-logs")
    public ApiResponse<List<AuditEventDocument>> listAuditLogs(HttpServletRequest request) {
        return ApiResponse.ok(adminControlService.listAuditLogs(), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
