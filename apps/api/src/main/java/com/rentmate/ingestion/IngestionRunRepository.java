package com.rentmate.ingestion;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface IngestionRunRepository extends MongoRepository<IngestionRunDocument, String> {
    List<IngestionRunDocument> findAllByOrderByStartedAtDesc(Pageable pageable);

    boolean existsByProviderIdAndStatus(String providerId, String status);
}
