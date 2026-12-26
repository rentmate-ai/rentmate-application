package com.rentmate.review;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.review.ReviewDtos.AppFeedbackItemDto;
import com.rentmate.review.ReviewDtos.AppFeedbackListResponse;
import com.rentmate.review.ReviewDtos.CreateAppFeedbackRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/app-feedback")
public class AppFeedbackController {

    private final AppFeedbackService appFeedbackService;

    public AppFeedbackController(AppFeedbackService appFeedbackService) {
        this.appFeedbackService = appFeedbackService;
    }

    @GetMapping
    public ApiResponse<AppFeedbackListResponse> list(
            @RequestParam(required = false) String category, HttpServletRequest request) {
        return ApiResponse.ok(appFeedbackService.listVisible(category), requestId(request));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AppFeedbackItemDto> create(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateAppFeedbackRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(
                appFeedbackService.create(principal, request), requestId(httpRequest));
    }

    @DeleteMapping("/{feedbackId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable String feedbackId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        appFeedbackService.deleteFeedback(feedbackId, principal);
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
