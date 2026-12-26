package com.rentmate.currency;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface FxRateRepository extends MongoRepository<FxRateDocument, String> {
    Optional<FxRateDocument> findByBaseCurrencyAndTargetCurrency(
            String baseCurrency, String targetCurrency);
}
