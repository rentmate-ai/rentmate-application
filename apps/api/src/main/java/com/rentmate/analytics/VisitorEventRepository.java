package com.rentmate.analytics;

import java.time.Instant;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface VisitorEventRepository extends MongoRepository<VisitorEventDocument, String> {

    List<VisitorEventDocument> findByCreatedAtGreaterThanEqual(Instant since);

    long countByDayKey(String dayKey);
}
