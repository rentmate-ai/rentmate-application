package com.rentmate.favorite;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface FavoriteRepository extends MongoRepository<FavoriteDocument, String> {
    Optional<FavoriteDocument> findByUserIdAndListingId(String userId, String listingId);

    List<FavoriteDocument> findByUserIdOrderByCreatedAtDesc(String userId);

    void deleteByUserIdAndListingId(String userId, String listingId);
}
