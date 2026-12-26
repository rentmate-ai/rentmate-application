package com.rentmate.currency;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "fx_rates")
public record FxRateDocument(
        @Id String id,
        String baseCurrency,
        String targetCurrency,
        BigDecimal rate,
        String provider,
        Instant rateTimestamp) {}
