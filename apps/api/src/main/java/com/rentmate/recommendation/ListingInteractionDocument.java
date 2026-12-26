package com.rentmate.recommendation;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "listing_interactions")
public record ListingInteractionDocument(
        @Id String id,
        String userId,
        String anonymousSessionId,
        String listingId,
        InteractionType interactionType,
        Map<String, Object> metadata,
        Instant createdAt) {

    public enum InteractionType {
        VIEW,
        SAVE,
        HIDE,
        CONTACT,
        SHARE,
        REPORT
    }
}
