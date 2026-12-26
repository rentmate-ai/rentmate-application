package com.rentmate.location;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface CityRepository extends MongoRepository<CityDocument, String> {
    List<CityDocument> findByCountryCode(String countryCode);
}
