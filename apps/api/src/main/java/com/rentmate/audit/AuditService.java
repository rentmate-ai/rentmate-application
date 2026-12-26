package com.rentmate.audit;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuditService {

    private static final Set<String> SENSITIVE_KEYS =
            Set.of("password", "passwordhash", "token", "secret", "privateaddress", "phone", "email");

    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    public void record(
            String actorUserId,
            String action,
            String resourceType,
            String resourceId,
            Map<String, Object> metadata) {
        Map<String, Object> sanitized = sanitize(metadata);
        repository.save(
                new AuditEventDocument(
                        UUID.randomUUID().toString(),
                        actorUserId,
                        action,
                        resourceType,
                        resourceId,
                        sanitized,
                        Instant.now()));
    }

    private Map<String, Object> sanitize(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        metadata.forEach(
                (key, value) -> {
                    if (key != null && !SENSITIVE_KEYS.contains(key.toLowerCase())) {
                        result.put(key, value);
                    }
                });
        return result;
    }
}
