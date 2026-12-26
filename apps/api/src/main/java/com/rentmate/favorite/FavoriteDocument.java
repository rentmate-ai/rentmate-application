package com.rentmate.favorite;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "favorites")
public record FavoriteDocument(
        @Id String id, String userId, String listingId, Instant createdAt) {}
