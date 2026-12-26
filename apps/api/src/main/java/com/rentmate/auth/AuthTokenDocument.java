package com.rentmate.auth;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "auth_tokens")
public record AuthTokenDocument(
        @Id String id,
        String userId,
        TokenPurpose purpose,
        String tokenHash,
        Instant expiresAt,
        Instant usedAt,
        Instant createdAt) {

    public enum TokenPurpose {
        EMAIL_VERIFY,
        PASSWORD_RESET
    }

    public boolean isUsable(Instant now) {
        return usedAt == null && expiresAt != null && expiresAt.isAfter(now);
    }
}
