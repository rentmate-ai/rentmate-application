package com.rentmate.location;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface LocalityRepository extends MongoRepository<LocalityDocument, String> {
    List<LocalityDocument> findByCountryCode(String countryCode);
}
