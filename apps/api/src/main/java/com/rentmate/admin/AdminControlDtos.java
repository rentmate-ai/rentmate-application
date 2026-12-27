package com.rentmate.admin;

import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;

public final class AdminControlDtos {

    private AdminControlDtos() {}

    public record AdminOverviewDto(
            long totalUsers,
            long activeUsers,
            long blockedUsers,
            long totalListings,
            long activeListings,
            long blockedListings,
            long pendingReviewListings,
            long openReports,
            long totalReviews,
            long registeredSources,
            long todayUniqueVisitors,
            long totalPageViews) {

        public AdminOverviewDto(
                long totalUsers,
                long activeUsers,
                long blockedUsers,
                long totalListings,
                long activeListings,
                long blockedListings,
                long pendingReviewListings,
                long openReports,
                long totalReviews,
                long registeredSources) {
            this(
                    totalUsers,
                    activeUsers,
                    blockedUsers,
                    totalListings,
                    activeListings,
                    blockedListings,
                    pendingReviewListings,
                    openReports,
                    totalReviews,
                    registeredSources,
                    0L,
                    0L);
        }
    }

    public record AdminUserDetailDto(
            String id,
            String email,
            String displayName,
            String phoneE164,
            UserStatus status,
            Set<UserRole> roles,
            String countryCode,
            String city,
            boolean emailVerified,
            Instant lastLoginAt,
            Instant createdAt,
            String blockedReason,
            Instant blockedAt,
            String blockedBy,
            long listingsCount,
            long activeListingsCount,
            long reportsAgainstCount) {}

    public record AdminListingDetailDto(
            String id,
            String title,
            ListingType listingType,
            ListingStatus status,
            ModerationStatus moderationStatus,
            SourceType sourceType,
            Long rentMinor,
            String currency,
            String cityName,
            String localityName,
            String ownerUserId,
            String ownerDisplayName,
            String ownerEmail,
            UserStatus ownerStatus,
            long reportCount,
            long reviewCount,
            Instant publishedAt,
            Instant createdAt,
            Instant updatedAt,
            String primaryImageUrl) {}

    public record AdminReviewDetailDto(
            String id,
            String listingId,
            String listingTitle,
            String authorUserId,
            String authorDisplayName,
            Integer rating,
            String comment,
            String status,
            Instant createdAt) {}

    public record BlockUserRequest(
            @Size(max = 1000) String reason, boolean blockListings) {}

    public record BlockListingRequest(@Size(max = 1000) String reason) {}

    public record UpdateUserRolesRequest(@NotEmpty Set<UserRole> roles) {}
}
