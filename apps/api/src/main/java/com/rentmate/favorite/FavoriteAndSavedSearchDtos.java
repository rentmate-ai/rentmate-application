package com.rentmate.favorite;

import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.search.SearchDtos.SearchFilter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class FavoriteAndSavedSearchDtos {

    private FavoriteAndSavedSearchDtos() {}

    public record FavoriteItemDto(
            String favoriteId,
            String listingId,
            boolean available,
            Instant savedAt,
            ListingSummaryDto listing) {}

    public record CreateSavedSearchRequest(
            @NotBlank @Size(min = 2, max = 120) String name,
            @NotNull SearchFilter filters,
            boolean notificationEnabled,
            @Size(max = 500) String customPrompt) {}

    public record UpdateSavedSearchRequest(
            @Size(min = 2, max = 120) String name,
            SearchFilter filters,
            Boolean notificationEnabled,
            @Size(max = 500) String customPrompt) {}

    public record SavedSearchDto(
            String id,
            String name,
            String customPrompt,
            SearchFilter filters,
            boolean notificationEnabled,
            Instant lastMatchedAt,
            Instant createdAt,
            Instant updatedAt) {}
}
