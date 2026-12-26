package com.rentmate.currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CurrencyConversionServiceTest {

    @Test
    void convertsWithExplicitDatedRateAndProviderMetadata() {
        FxRateRepository repo = mock(FxRateRepository.class);
        Instant ts = Instant.parse("2026-12-13T12:00:00Z");
        when(repo.findByBaseCurrencyAndTargetCurrency("INR", "USD"))
                .thenReturn(
                        Optional.of(
                                new FxRateDocument(
                                        "INR-USD", "INR", "USD", new BigDecimal("0.012000"), "REFERENCE_SEED", ts)));

        CurrencyConversionService service = new CurrencyConversionService(repo);
        var result = service.convert(1000000L, "inr", "usd");
        assertThat(result.originalCurrency()).isEqualTo("INR");
        assertThat(result.targetCurrency()).isEqualTo("USD");
        assertThat(result.convertedAmountMinor()).isEqualTo(12000L);
        assertThat(result.rateTimestamp()).isEqualTo(ts);
        assertThat(result.provider()).isEqualTo("REFERENCE_SEED");
    }
}
