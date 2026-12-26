package com.rentmate.ingestion;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SourceConnectionRepository
        extends MongoRepository<SourceConnectionDocument, String> {
    Optional<SourceConnectionDocument> findByProviderId(String providerId);
}
