package com.rentmate.inquiry;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ListingChatMessageRepository
        extends MongoRepository<ListingChatMessageDocument, String> {

    List<ListingChatMessageDocument> findByThreadIdOrderByCreatedAtAsc(String threadId);

    List<ListingChatMessageDocument> findByOwnerUserIdOrSeekerUserIdOrderByCreatedAtDesc(
            String ownerUserId, String seekerUserId);
}
