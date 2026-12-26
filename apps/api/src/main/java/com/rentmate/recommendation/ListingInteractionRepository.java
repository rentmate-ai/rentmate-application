package com.rentmate.recommendation;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ListingInteractionRepository
        extends MongoRepository<ListingInteractionDocument, String> {
    List<ListingInteractionDocument> findTop50ByUserIdOrderByCreatedAtDesc(String userId);
}
