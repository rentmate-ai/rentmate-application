package com.rentmate.review;

import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.review.ReviewDtos.CreateReviewRequest;
import com.rentmate.review.ReviewDtos.ListingReviewsResponse;
import com.rentmate.review.ReviewDtos.ReviewItemDto;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/listings/{listingId}/reviews")
    public ApiResponse<ListingReviewsResponse> listForListing(
            @PathVariable String listingId, HttpServletRequest request) {
        return ApiResponse.ok(reviewService.listForListing(listingId), requestId(request));
    }

    @PostMapping("/listings/{listingId}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReviewItemDto> createForListing(
            @PathVariable String listingId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateReviewRequest req,
            HttpServletRequest request) {
        return ApiResponse.ok(
                reviewService.createForListing(listingId, principal, req), requestId(request));
    }

    @DeleteMapping("/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(
            @PathVariable String reviewId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        reviewService.deleteReview(reviewId, principal);
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
