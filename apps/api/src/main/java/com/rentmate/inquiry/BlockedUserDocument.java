package com.rentmate.inquiry;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "blocked_users")
public record BlockedUserDocument(
        @Id String id, String userId, String blockedUserId, Instant createdAt) {}
