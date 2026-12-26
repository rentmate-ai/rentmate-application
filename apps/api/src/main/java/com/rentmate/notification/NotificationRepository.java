package com.rentmate.notification;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface NotificationRepository extends MongoRepository<NotificationDocument, String> {
    List<NotificationDocument> findTop50ByUserIdOrderByCreatedAtDesc(String userId);

    Optional<NotificationDocument> findByDeduplicationKey(String deduplicationKey);
}
