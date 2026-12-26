package com.rentmate.review;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AppFeedbackRepository extends MongoRepository<AppFeedbackDocument, String> {

    List<AppFeedbackDocument> findByStatusOrderByCreatedAtDesc(String status);
}
