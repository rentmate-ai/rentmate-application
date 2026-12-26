package com.rentmate.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.user.UserPreferencesDocument;
import com.rentmate.user.UserPreferencesRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RecommendationServiceTest {

    @Test
    void groundsMatchReasonsInActualFieldsWithoutCrossCurrencyBudgetMatch() {
        ListingRepository listingRepo = mock(ListingRepository.class);
        UserPreferencesRepository prefsRepo = mock(UserPreferencesRepository.class);
        ListingInteractionRepository interactionRepo = mock(ListingInteractionRepository.class);
        ListingService listingService = mock(ListingService.class);

        ListingDocument inrMatch = new ListingDocument();
        inrMatch.setId("l-inr");
        inrMatch.setStatus(ListingStatus.ACTIVE);
        inrMatch.setListingType(ListingType.PRIVATE_ROOM);
        inrMatch.setCurrency("INR");
        inrMatch.setRentMinor(1400000L);
        inrMatch.setAmenities(List.of("WIFI", "ATTACHED_BATHROOM"));
        inrMatch.setLocationSnapshot(
                new LocationSnapshot("IN", "Telangana", "Hyderabad", "Gachibowli", "500032", null));
        inrMatch.setLastConfirmedAt(Instant.now());

        UserPreferencesDocument prefs = new UserPreferencesDocument();
        prefs.setUserId("u1");
        prefs.setBudgetCurrency("INR");
        prefs.setBudgetMaxMinor(1500000L);
        prefs.setPreferredLocations(List.of("Gachibowli"));
        prefs.setPreferredListingTypes(List.of("PRIVATE_ROOM"));
        prefs.setPreferredAmenities(List.of("WIFI"));

        when(listingRepo.findByStatusAndDeletedAtIsNullOrderByPublishedAtDesc(
                        eq(ListingStatus.ACTIVE), any()))
                .thenReturn(List.of(inrMatch));
        when(prefsRepo.findById("u1")).thenReturn(Optional.of(prefs));
        when(interactionRepo.findTop50ByUserIdOrderByCreatedAtDesc("u1")).thenReturn(List.of());
        when(listingService.toSummaryDto(inrMatch))
                .thenReturn(
                        new ListingSummaryDto(
                                "l-inr",
                                ListingType.PRIVATE_ROOM,
                                "Room in Gachibowli",
                                ListingStatus.ACTIVE,
                                SourceType.USER_POSTED,
                                1400000L,
                                "INR",
                                BillingPeriod.MONTHLY,
                                "IN",
                                "Hyderabad",
                                "Gachibowli",
                                null,
                                null,
                                null,
                                null,
                                Instant.now(),
                                Instant.now(),
                                null,
                                Instant.now()));

        RecommendationService recService =
                new RecommendationService(listingRepo, prefsRepo, interactionRepo, listingService);

        List<RecommendationService.RecommendedListingDto> recs =
                recService.getRecommendations("u1", 5);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).matchReasons())
                .contains(
                        "Matches your preferred location.",
                        "Within your stated budget.",
                        "Matches your preferred listing type.");
    }
}
