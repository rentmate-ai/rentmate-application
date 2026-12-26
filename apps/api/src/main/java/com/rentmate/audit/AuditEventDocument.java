package com.rentmate.audit;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "audit_events")
public record AuditEventDocument(
        @Id String id,
        String actorUserId,
        String action,
        String resourceType,
        String resourceId,
        Map<String, Object> metadata,
        Instant createdAt) {}
