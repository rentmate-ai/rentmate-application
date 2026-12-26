package com.rentmate.ingestion;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SourceProviderRepository extends MongoRepository<SourceProviderDocument, String> {
    Optional<SourceProviderDocument> findByProviderCode(String providerCode);
}
