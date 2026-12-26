package com.rentmate.auth;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "refresh_sessions")
public record RefreshSessionDocument(
        @Id String id,
        String userId,
        String tokenHash,
        Instant expiresAt,
        Instant revokedAt,
        String deviceLabel,
        Instant createdAt) {

    public boolean isActive(Instant now) {
        return revokedAt == null && expiresAt != null && expiresAt.isAfter(now);
    }
}
