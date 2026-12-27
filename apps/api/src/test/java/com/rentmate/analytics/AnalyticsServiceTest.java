package com.rentmate.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.client.MongoCollection;
import com.rentmate.analytics.AnalyticsDtos.TrackVisitRequest;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;

class AnalyticsServiceTest {

    private VisitorEventRepository visitorRepo;
    private UserRepository userRepo;
    private ListingRepository listingRepo;
    private MongoTemplate mongoTemplate;
    private AnalyticsService service;

    @BeforeEach
    void setUp() {
        visitorRepo = mock(VisitorEventRepository.class);
        userRepo = mock(UserRepository.class);
        listingRepo = mock(ListingRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        service = new AnalyticsService(visitorRepo, userRepo, listingRepo, mongoTemplate);
    }

    @Test
    void recordsPublicPageVisitAndSkipsAdminRoutes() {
        service.recordVisit(
                new TrackVisitRequest("vis-1", "sess-1", "/admin/users", null, "DESKTOP", "IN"),
                "u1");
        verify(visitorRepo, never()).save(any());

        service.recordVisit(
                new TrackVisitRequest(
                        "vis-1", "sess-1", "/listings/abc-123?tab=chat", "https://google.com", "mobile", "in"),
                null);

        ArgumentCaptor<VisitorEventDocument> captor =
                ArgumentCaptor.forClass(VisitorEventDocument.class);
        verify(visitorRepo).save(captor.capture());
        assertThat(captor.getValue().getPath()).isEqualTo("/listings/[id]");
        assertThat(captor.getValue().getDeviceType()).isEqualTo("MOBILE");
        assertThat(captor.getValue().getCountryCode()).isEqualTo("IN");
        assertThat(captor.getValue().getVisitorId()).isEqualTo("vis-1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesVisitorAndMarketplaceAnalytics() {
        Instant now = Instant.now();
        String todayKey = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();

        VisitorEventDocument v1 = new VisitorEventDocument();
        v1.setVisitorId("vis-1");
        v1.setPath("/");
        v1.setDeviceType("MOBILE");
        v1.setDayKey(todayKey);
        v1.setCreatedAt(now);

        VisitorEventDocument v2 = new VisitorEventDocument();
        v2.setVisitorId("vis-1");
        v2.setPath("/search");
        v2.setDeviceType("MOBILE");
        v2.setUserId("u1");
        v2.setDayKey(todayKey);
        v2.setCreatedAt(now);

        VisitorEventDocument v3 = new VisitorEventDocument();
        v3.setVisitorId("vis-2");
        v3.setPath("/search");
        v3.setDeviceType("DESKTOP");
        v3.setDayKey(todayKey);
        v3.setCreatedAt(now);

        when(visitorRepo.findAll()).thenReturn(List.of(v1, v2, v3));

        UserDocument u1 = new UserDocument();
        u1.setId("u1");
        u1.setCreatedAt(now);
        when(userRepo.findAll()).thenReturn(List.of(u1));

        ListingDocument l1 = new ListingDocument();
        l1.setId("l1");
        l1.setStatus(ListingStatus.ACTIVE);
        l1.setListingType(ListingType.REPLACEMENT);
        l1.setSourceType(SourceType.USER_POSTED);
        l1.setLocationSnapshot(new LocationSnapshot("IN", "TS", "Hyderabad", "Financial District", null, null));
        l1.setCreatedAt(now);
        when(listingRepo.findAll()).thenReturn(List.of(l1));

        MongoCollection<Document> mockCol = mock(MongoCollection.class);
        when(mockCol.countDocuments()).thenReturn(5L);
        when(mongoTemplate.getCollection(any())).thenReturn(mockCol);

        var dto = service.getAdminAnalytics();
        assertThat(dto.totalPageViews()).isEqualTo(3L);
        assertThat(dto.uniqueVisitors()).isEqualTo(2L);
        assertThat(dto.todayPageViews()).isEqualTo(3L);
        assertThat(dto.todayUniqueVisitors()).isEqualTo(2L);
        assertThat(dto.signedInVisitors7d()).isEqualTo(1L);
        assertThat(dto.anonymousVisitors7d()).isEqualTo(1L);
        assertThat(dto.newUsersLast7Days()).isEqualTo(1L);
        assertThat(dto.newListingsLast7Days()).isEqualTo(1L);
        assertThat(dto.dailyTraffic()).hasSize(14);
        assertThat(dto.topPages().get(0).label()).isEqualTo("/search");
        assertThat(dto.listingsByCity().get(0).label()).isEqualTo("Hyderabad");
    }
}
