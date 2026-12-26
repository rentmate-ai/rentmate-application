package com.rentmate.review;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ListingReviewRepository extends MongoRepository<ListingReviewDocument, String> {
    List<ListingReviewDocument> findByListingIdAndStatusOrderByCreatedAtDesc(
            String listingId, String status);

    List<ListingReviewDocument> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByListingIdAndStatus(String listingId, String status);
}
