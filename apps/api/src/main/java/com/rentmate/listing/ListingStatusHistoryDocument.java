package com.rentmate.listing;

import com.rentmate.listing.ListingEnums.ListingStatus;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "listing_status_history")
public record ListingStatusHistoryDocument(
        @Id String id,
        String listingId,
        ListingStatus oldStatus,
        ListingStatus newStatus,
        String changedBy,
        String reason,
        Instant createdAt) {}
