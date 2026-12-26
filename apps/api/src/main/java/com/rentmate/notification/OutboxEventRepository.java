package com.rentmate.notification;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface OutboxEventRepository extends MongoRepository<OutboxEventDocument, String> {
    List<OutboxEventDocument> findTop50ByStatusOrderByCreatedAtAsc(String status);
}
