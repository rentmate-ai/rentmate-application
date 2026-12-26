package com.rentmate.inquiry;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface InquiryRepository extends MongoRepository<InquiryDocument, String> {
    List<InquiryDocument> findBySenderUserIdOrderByCreatedAtDesc(String senderUserId);

    List<InquiryDocument> findByOwnerUserIdOrderByCreatedAtDesc(String ownerUserId);
}
