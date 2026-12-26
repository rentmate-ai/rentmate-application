package com.rentmate.ingestion;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ExternalRecordRepository extends MongoRepository<ExternalRecordDocument, String> {
    Optional<ExternalRecordDocument> findByProviderIdAndExternalRecordId(
            String providerId, String externalRecordId);

    Optional<ExternalRecordDocument> findByCanonicalSourceUrl(String canonicalSourceUrl);

    List<ExternalRecordDocument> findByTextFingerprint(String textFingerprint);
}
