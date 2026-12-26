package com.rentmate.listing;

import com.rentmate.listing.ListingEnums.ListingStatus;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ListingRepository extends MongoRepository<ListingDocument, String> {

    List<ListingDocument> findByOwnerUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(
            String ownerUserId);

    List<ListingDocument> findByStatusAndDeletedAtIsNullOrderByPublishedAtDesc(
            ListingStatus status, Pageable pageable);

    List<ListingDocument> findByStatusAndDeletedAtIsNullOrderByUpdatedAtDesc(
            ListingStatus status, Pageable pageable);
}
