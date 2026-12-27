package com.rentmate.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.common.exception.BadRequestException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingService;
import com.rentmate.property.PropertyRepository;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.search.SearchDtos.SearchSort;
import java.time.Instant;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

class SearchServiceTest {

    private MongoTemplate mongoTemplate;
    private ListingService listingService;
    private SearchService searchService;

    @BeforeEach
    void setUp() {
        mongoTemplate = mock(MongoTemplate.class);
        listingService = mock(ListingService.class);
        PropertyRepository propertyRepository = mock(PropertyRepository.class);
        searchService = new SearchService(mongoTemplate, listingService, propertyRepository);
    }

    @Test
    void rejectsRentFilterWithoutExplicitCurrency() {
        SearchFilter missingCurrency =
                new SearchFilter(
                        null, "IN", "Hyderabad", null, null, null, null, null, null, null, null,
                        null, null, null, null, null, 1500000L, null, null, null, null, null, null,
                        null, SearchSort.PRICE_ASC);

        assertThatThrownBy(() -> searchService.searchListings(missingCurrency, null, 20))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Explicit currency");
    }

    @Test
    void rejectsMismatchedLatitudeLongitudeAndInvalidRentRange() {
        SearchFilter singleCoord =
                new SearchFilter(
                        null, "IN", null, null, null, 12.97, null, 5.0, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null, null, null,
                        SearchSort.RELEVANCE);

        assertThatThrownBy(() -> searchService.searchListings(singleCoord, null, 20))
                .isInstanceOf(BadRequestException.class);

        SearchFilter invertedRent =
                new SearchFilter(
                        null, "IN", null, null, null, null, null, null, null, null, null, null,
                        null, null, "INR", 2000000L, 1000000L, null, null, null, null, null, null,
                        null, SearchSort.RELEVANCE);

        assertThatThrownBy(() -> searchService.searchListings(invertedRent, null, 20))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void enforcesHardActiveFilterAndCursorPagination() {
        ListingDocument doc1 = new ListingDocument();
        doc1.setId("l1");
        doc1.setStatus(ListingStatus.ACTIVE);
        ListingDocument doc2 = new ListingDocument();
        doc2.setId("l2");
        doc2.setStatus(ListingStatus.ACTIVE);

        when(mongoTemplate.count(any(Query.class), eq(ListingDocument.class))).thenReturn(2L);
        when(mongoTemplate.find(any(Query.class), eq(ListingDocument.class)))
                .thenReturn(List.of(doc1, doc2));
        when(listingService.toSummaryDto(any()))
                .thenAnswer(
                        inv -> {
                            ListingDocument d = inv.getArgument(0);
                            return new ListingSummaryDto(
                                    d.getId(),
                                    ListingType.PRIVATE_ROOM,
                                    "Room " + d.getId(),
                                    ListingStatus.ACTIVE,
                                    SourceType.USER_POSTED,
                                    1200000L,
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
                                    Instant.now());
                        });

        SearchFilter filter =
                new SearchFilter(
                        null, "IN", "Hyderabad", null, null, null, null, null, null, null, null,
                        null, List.of(ListingType.PRIVATE_ROOM), null, "INR", null, 1500000L, null,
                        null, null, null, null, null, null, SearchSort.PRICE_ASC);

        SearchService.SearchPageResult page = searchService.searchListings(filter, null, 1);
        assertThat(page.results().items()).hasSize(1);
        assertThat(page.results().totalMatching()).isEqualTo(2L);
        assertThat(page.nextCursor()).isNotNull();

        Document criteriaDoc = searchService.buildHardCriteria(filter).getCriteriaObject();
        String text = criteriaDoc.toString();
        assertThat(text).contains("status=ACTIVE");
        assertThat(text).contains("currency=INR");
        assertThat(text).contains("lastConfirmedAt");
        assertThat(text).contains("availableFrom");
    }

    @Test
    void matchesSocietyNamesWithNoiseWordsAndTyposAcrossTitleAndAddress() {
        SearchFilter societyFilter =
                new SearchFilter(
                        "golf edge socienty hyderabad",
                        "IN",
                        "Hyderabad",
                        List.of("Golf Edge Socienty"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        SearchSort.RELEVANCE);

        Document criteriaDoc = searchService.buildHardCriteria(societyFilter).getCriteriaObject();
        String criteriaText = criteriaDoc.toString();
        assertThat(criteriaText).contains("Golf");
        assertThat(criteriaText).contains("Edge");
        assertThat(criteriaText).contains("title");
        assertThat(criteriaText).contains("locationSnapshot.publicAddress");
        assertThat(criteriaText).doesNotContain("socienty");
    }

    @Test
    void supportsHybridGeoPlusLocalityAndMaleTenantPreferenceFiltering() {
        SearchFilter landmarkMaleFilter =
                new SearchFilter(
                        null,
                        "IN",
                        "Hyderabad",
                        List.of("Financial District", "Nanakramguda"),
                        null,
                        17.4192,
                        78.3425,
                        8.0,
                        null,
                        null,
                        null,
                        null,
                        List.of(ListingType.REPLACEMENT),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "MALE",
                        SearchSort.NEAREST);

        Document criteriaDoc = searchService.buildHardCriteria(landmarkMaleFilter).getCriteriaObject();
        String text = criteriaDoc.toString();
        assertThat(text).contains("$geoWithin").contains("Financial");
        assertThat(text).contains("Nanakramguda");
        assertThat(text).contains("regionalAttributes.tenantPreference");
        assertThat(text).contains("MALE");
    }

    @Test
    void ranksExplicitMaleMatchesAndCloserCoordinatesFirst() {
        ListingDocument genericFar = new ListingDocument();
        genericFar.setId("far-any");
        genericFar.setStatus(ListingStatus.ACTIVE);
        genericFar.setTitle("Room in Gachibowli");
        genericFar.setLocationSnapshot(
                new ListingDocument.LocationSnapshot(
                        "IN",
                        "Telangana",
                        "Hyderabad",
                        "Gachibowli",
                        null,
                        new org.springframework.data.mongodb.core.geo.GeoJsonPoint(78.360, 17.445)));

        ListingDocument maleClose = new ListingDocument();
        maleClose.setId("close-male");
        maleClose.setStatus(ListingStatus.ACTIVE);
        maleClose.setTitle("Male flatmate replacement near Amazon");
        maleClose.setRegionalAttributes(java.util.Map.of("tenantPreference", "MALE"));
        maleClose.setLocationSnapshot(
                new ListingDocument.LocationSnapshot(
                        "IN",
                        "Telangana",
                        "Hyderabad",
                        "Financial District",
                        null,
                        new org.springframework.data.mongodb.core.geo.GeoJsonPoint(78.341, 17.418)));

        when(mongoTemplate.count(any(Query.class), eq(ListingDocument.class))).thenReturn(2L);
        when(mongoTemplate.find(any(Query.class), eq(ListingDocument.class)))
                .thenReturn(List.of(genericFar, maleClose));
        when(listingService.toSummaryDto(any()))
                .thenAnswer(
                        inv -> {
                            ListingDocument d = inv.getArgument(0);
                            return new ListingSummaryDto(
                                    d.getId(),
                                    ListingType.REPLACEMENT,
                                    d.getTitle(),
                                    ListingStatus.ACTIVE,
                                    SourceType.USER_POSTED,
                                    1800000L,
                                    "INR",
                                    BillingPeriod.MONTHLY,
                                    "IN",
                                    "Hyderabad",
                                    "Financial District",
                                    null,
                                    null,
                                    null,
                                    null,
                                    Instant.now(),
                                    Instant.now(),
                                    null,
                                    Instant.now());
                        });

        SearchFilter filter =
                new SearchFilter(
                        null, "IN", "Hyderabad", List.of("Financial District"), null, 17.4192,
                        78.3425, 8.0, null, null, null, null, List.of(ListingType.REPLACEMENT),
                        null, null, null, null, null, null, null, null, null, null, null, "MALE",
                        SearchSort.NEAREST);

        SearchService.SearchPageResult result = searchService.searchListings(filter, null, 10);
        assertThat(result.results().items()).extracting(ListingSummaryDto::id).containsExactly("close-male", "far-any");
    }

    @Test
    void freeTextFindReplacementMatchesReplacementListingTypeAndDropsFindNoise() {
        SearchFilter qFilter =
                new SearchFilter(
                        "find replacement", "IN", null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null, null, null,
                        null, null, SearchSort.RELEVANCE);

        String text = searchService.buildHardCriteria(qFilter).getCriteriaObject().toString();
        assertThat(text).contains("listingType=REPLACEMENT");
        assertThat(text).doesNotContain("\\Qfind\\E");
    }
}
