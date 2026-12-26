package com.rentmate.listing;

import com.rentmate.listing.ListingEnums.ListingStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Expires stale ACTIVE listings past expiresAt and marks listings older than 2 months as REMOVED.
 */
@Service
public class ListingFreshnessWorker {

    private static final Logger log = LoggerFactory.getLogger(ListingFreshnessWorker.class);

    private final MongoTemplate mongoTemplate;
    private final ListingRepository listingRepository;
    private final ListingService listingService;
    private final boolean schedulerEnabled;

    public ListingFreshnessWorker(
            MongoTemplate mongoTemplate,
            ListingRepository listingRepository,
            ListingService listingService,
            @Value("${rentmate.listing.expiry-scheduler-enabled:true}") boolean schedulerEnabled) {
        this.mongoTemplate = mongoTemplate;
        this.listingRepository = listingRepository;
        this.listingService = listingService;
        this.schedulerEnabled = schedulerEnabled;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void cleanupOnStartup() {
        if (!schedulerEnabled) {
            return;
        }
        try {
            int removed = removePostsOlderThanTwoMonths(Instant.now());
            if (removed > 0) {
                log.info("Removed {} stale listing(s) older than 2 months on startup.", removed);
            }
        } catch (Exception ex) {
            log.warn("Startup listing freshness cleanup skipped: {}", ex.getMessage());
        }
    }

    @Scheduled(cron = "0 15 * * * *")
    public void scheduledExpireCheck() {
        if (schedulerEnabled) {
            Instant now = Instant.now();
            expireStaleListings(now);
            removePostsOlderThanTwoMonths(now);
        }
    }

    public int expireStaleListings(Instant now) {
        Query q =
                Query.query(
                        Criteria.where("status")
                                .is(ListingStatus.ACTIVE)
                                .and("deletedAt")
                                .is(null)
                                .and("expiresAt")
                                .lt(now));

        List<ListingDocument> expired = mongoTemplate.find(q, ListingDocument.class);
        for (ListingDocument doc : expired) {
            doc.setStatus(ListingStatus.EXPIRED);
            doc.setUpdatedAt(now);
            listingRepository.save(doc);
            listingService.recordStatusChange(
                    doc.getId(),
                    ListingStatus.ACTIVE,
                    ListingStatus.EXPIRED,
                    "system:freshness-worker",
                    "Listing expired past confirmation window");
        }
        return expired.size();
    }

    public int removePostsOlderThanTwoMonths(Instant now) {
        Instant twoMonthsAgo = ZonedDateTime.ofInstant(now, ZoneOffset.UTC).minusMonths(2).toInstant();
        LocalDate twoMonthsAgoDate = LocalDate.ofInstant(now, ZoneOffset.UTC).minusMonths(2);

        Criteria staleTimestamp =
                new Criteria()
                        .andOperator(
                                new Criteria()
                                        .orOperator(
                                                Criteria.where("lastConfirmedAt").is(null),
                                                Criteria.where("lastConfirmedAt").lt(twoMonthsAgo)),
                                new Criteria()
                                        .orOperator(
                                                Criteria.where("lastSeenAt").is(null),
                                                Criteria.where("lastSeenAt").lt(twoMonthsAgo)),
                                new Criteria()
                                        .orOperator(
                                                Criteria.where("publishedAt").is(null),
                                                Criteria.where("publishedAt").lt(twoMonthsAgo)),
                                new Criteria()
                                        .orOperator(
                                                Criteria.where("createdAt").is(null),
                                                Criteria.where("createdAt").lt(twoMonthsAgo)));

        Criteria staleAvailableDate =
                Criteria.where("availableFrom").ne(null).lt(twoMonthsAgoDate);

        Query q =
                Query.query(
                        new Criteria()
                                .andOperator(
                                        Criteria.where("deletedAt").is(null),
                                        Criteria.where("status").ne(ListingStatus.REMOVED),
                                        new Criteria().orOperator(staleTimestamp, staleAvailableDate)));

        List<ListingDocument> staleListings = mongoTemplate.find(q, ListingDocument.class);
        for (ListingDocument doc : staleListings) {
            ListingStatus oldStatus = doc.getStatus();
            doc.setStatus(ListingStatus.REMOVED);
            doc.setDeletedAt(now);
            doc.setUpdatedAt(now);
            listingRepository.save(doc);
            listingService.recordStatusChange(
                    doc.getId(),
                    oldStatus,
                    ListingStatus.REMOVED,
                    "system:freshness-worker",
                    "Listing automatically removed past 2 months");
        }
        return staleListings.size();
    }
}
