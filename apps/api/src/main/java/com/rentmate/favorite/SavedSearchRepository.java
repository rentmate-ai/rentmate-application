package com.rentmate.favorite;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SavedSearchRepository extends MongoRepository<SavedSearchDocument, String> {
    List<SavedSearchDocument> findByUserIdOrderByUpdatedAtDesc(String userId);
}
