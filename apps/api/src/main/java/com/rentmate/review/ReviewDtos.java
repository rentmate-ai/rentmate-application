package com.rentmate.review;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class ReviewDtos {

    private ReviewDtos() {}

    public record CreateReviewRequest(
            @Min(1) @Max(5) Integer rating,
            @NotBlank @Size(min = 2, max = 1500) String comment) {}

    public record ReviewItemDto(
            String id,
            String listingId,
            String authorUserId,
            String authorDisplayName,
            Integer rating,
            String comment,
            Instant createdAt) {}

    public record ListingReviewsResponse(
            Double averageRating,
            long totalReviews,
            long totalComments,
            List<ReviewItemDto> items) {}

    public record CreateAppFeedbackRequest(
            @Min(1) @Max(5) Integer rating,
            @Size(max = 40) String category,
            @Size(max = 120) String title,
            @NotBlank @Size(min = 3, max = 2000) String comment) {}

    public record AppFeedbackItemDto(
            String id,
            String authorUserId,
            String authorDisplayName,
            Integer rating,
            String category,
            String title,
            String comment,
            Instant createdAt) {}

    public record AppFeedbackListResponse(
            Double averageRating,
            long totalRatings,
            long totalFeedback,
            List<AppFeedbackItemDto> items) {}
}
