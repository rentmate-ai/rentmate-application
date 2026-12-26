package com.rentmate.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.common.exception.BadRequestException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingService;
import com.rentmate.recommendation.ReplacementMatchingService.ReplacementMatchRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

class ReplacementMatchingServiceTest {

    @Test
    void matchesPracticalRoomAndMoveInCriteriaWithoutSensitiveAttributes() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ListingService listingService = mock(ListingService.class);

        ListingDocument replacement = new ListingDocument();
        replacement.setId("rep-1");
        replacement.setListingType(ListingType.REPLACEMENT);
        replacement.setStatus(ListingStatus.ACTIVE);
        replacement.setCurrency("INR");
        replacement.setRentMinor(1300000L);
        replacement.setOccupancyType(OccupancyType.SINGLE);
        replacement.setFurnishing(FurnishingStatus.FURNISHED);
        replacement.setAvailableFrom(LocalDate.of(2027, 1, 1));
        replacement.setAmenities(List.of("WIFI"));
        replacement.setLocationSnapshot(
                new LocationSnapshot("IN", "Maharashtra", "Pune", "Hinjewadi", "411057", null));

        when(mongo.find(any(Query.class), eq(ListingDocument.class)))
                .thenReturn(List.of(replacement));
        when(listingService.toSummaryDto(replacement))
                .thenReturn(
                        new ListingSummaryDto(
                                "rep-1",
                                ListingType.REPLACEMENT,
                                "Replacement in Hinjewadi",
                                ListingStatus.ACTIVE,
                                SourceType.USER_POSTED,
                                1300000L,
                                "INR",
                                BillingPeriod.MONTHLY,
                                "IN",
                                "Pune",
                                "Hinjewadi",
                                FurnishingStatus.FURNISHED,
                                OccupancyType.SINGLE,
                                LocalDate.of(2027, 1, 1),
                                null,
                                Instant.now(),
                                null,
                                null,
                                Instant.now()));

        ReplacementMatchingService service = new ReplacementMatchingService(mongo, listingService);

        assertThatThrownBy(
                        () ->
                                service.findMatches(
                                        new ReplacementMatchRequest(
                                                "IN", "Pune", null, null, 1500000L, null, null, null, null, null),
                                        10))
                .isInstanceOf(BadRequestException.class);

        var matches =
                service.findMatches(
                        new ReplacementMatchRequest(
                                "IN",
                                "Pune",
                                "Hinjewadi",
                                "INR",
                                1500000L,
                                LocalDate.of(2027, 1, 15),
                                OccupancyType.SINGLE,
                                FurnishingStatus.FURNISHED,
                                List.of("WIFI"),
                                null),
                        10);
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).matchScore()).isGreaterThan(80);
        assertThat(matches.get(0).matchReasons())
                .contains("Dedicated replacement/flatmate listing.", "Within your stated budget.");
    }
}
