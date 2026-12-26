package com.rentmate.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.listing.ListingEnums.ListingStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

class ListingFreshnessWorkerTest {

    @Test
    void expiresActiveListingsPastConfirmationWindowAndAuditsTransition() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ListingRepository repo = mock(ListingRepository.class);
        ListingService service = mock(ListingService.class);

        ListingDocument stale = new ListingDocument();
        stale.setId("stale-1");
        stale.setStatus(ListingStatus.ACTIVE);
        stale.setExpiresAt(Instant.now().minus(1, ChronoUnit.DAYS));

        when(mongo.find(any(Query.class), eq(ListingDocument.class))).thenReturn(List.of(stale));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ListingFreshnessWorker worker = new ListingFreshnessWorker(mongo, repo, service, true);
        int count = worker.expireStaleListings(Instant.now());

        assertThat(count).isEqualTo(1);
        assertThat(stale.getStatus()).isEqualTo(ListingStatus.EXPIRED);
        verify(service)
                .recordStatusChange(
                        eq("stale-1"),
                        eq(ListingStatus.ACTIVE),
                        eq(ListingStatus.EXPIRED),
                        eq("system:freshness-worker"),
                        any());
    }

    @Test
    void marksListingsOlderThanTwoMonthsAsRemovedAndSoftDeletes() {
        MongoTemplate mongo = mock(MongoTemplate.class);
        ListingRepository repo = mock(ListingRepository.class);
        ListingService service = mock(ListingService.class);

        ListingDocument oldPost = new ListingDocument();
        oldPost.setId("old-2m-1");
        oldPost.setStatus(ListingStatus.ACTIVE);
        Instant threeMonthsAgo = Instant.now().minus(90, ChronoUnit.DAYS);
        oldPost.setPublishedAt(threeMonthsAgo);
        oldPost.setCreatedAt(threeMonthsAgo);

        when(mongo.find(any(Query.class), eq(ListingDocument.class))).thenReturn(List.of(oldPost));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ListingFreshnessWorker worker = new ListingFreshnessWorker(mongo, repo, service, true);
        Instant now = Instant.now();
        int removed = worker.removePostsOlderThanTwoMonths(now);

        assertThat(removed).isEqualTo(1);
        assertThat(oldPost.getStatus()).isEqualTo(ListingStatus.REMOVED);
        assertThat(oldPost.getDeletedAt()).isEqualTo(now);
        verify(service)
                .recordStatusChange(
                        eq("old-2m-1"),
                        eq(ListingStatus.ACTIVE),
                        eq(ListingStatus.REMOVED),
                        eq("system:freshness-worker"),
                        eq("Listing automatically removed past 2 months"));
    }
}
