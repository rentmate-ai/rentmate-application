package com.rentmate.favorite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.FavoriteItemDto;
import com.rentmate.favorite.FavoriteAndSavedSearchDtos.UpdateSavedSearchRequest;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.search.SearchService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FavoriteAndSavedSearchServiceTest {

    @Test
    void marksUnavailableFavoritesAndEnforcesSavedSearchOwnership() {
        FavoriteRepository favRepo = mock(FavoriteRepository.class);
        ListingRepository listingRepo = mock(ListingRepository.class);
        ListingService listingService = mock(ListingService.class);
        FavoriteService favService = new FavoriteService(favRepo, listingRepo, listingService);

        ListingDocument rented = new ListingDocument();
        rented.setId("l-rented");
        rented.setStatus(ListingStatus.RENTED);

        when(favRepo.findByUserIdOrderByCreatedAtDesc("u1"))
                .thenReturn(List.of(new FavoriteDocument("f1", "u1", "l-rented", Instant.now())));
        when(listingRepo.findAllById(List.of("l-rented"))).thenReturn(List.of(rented));
        when(listingService.toSummaryDto(rented))
                .thenReturn(
                        new ListingSummaryDto(
                                "l-rented",
                                ListingType.PRIVATE_ROOM,
                                "Old room",
                                ListingStatus.RENTED,
                                SourceType.USER_POSTED,
                                1000000L,
                                "INR",
                                BillingPeriod.MONTHLY,
                                "IN",
                                "Pune",
                                "Kharadi",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null));

        List<FavoriteItemDto> favorites = favService.listFavorites("u1");
        assertThat(favorites).hasSize(1);
        assertThat(favorites.get(0).available()).isFalse();

        SavedSearchRepository savedRepo = mock(SavedSearchRepository.class);
        SavedSearchService savedService =
                new SavedSearchService(savedRepo, mock(SearchService.class));
        SavedSearchDocument ownedByU1 = new SavedSearchDocument();
        ownedByU1.setId("ss-1");
        ownedByU1.setUserId("u1");
        when(savedRepo.findById("ss-1")).thenReturn(Optional.of(ownedByU1));
        when(savedRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(
                        () ->
                                savedService.update(
                                        "u2",
                                        "ss-1",
                                        new UpdateSavedSearchRequest("Hijack", null, false, null)))
                .isInstanceOf(ForbiddenException.class);
    }
}
