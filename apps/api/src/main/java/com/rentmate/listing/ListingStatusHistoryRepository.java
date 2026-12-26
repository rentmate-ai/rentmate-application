package com.rentmate.listing;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ListingStatusHistoryRepository
        extends MongoRepository<ListingStatusHistoryDocument, String> {

    List<ListingStatusHistoryDocument> findByListingIdOrderByCreatedAtDesc(String listingId);
}
