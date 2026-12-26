package com.rentmate.currency;

import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class CurrencyConversionService {

    public record FxConversionResult(
            long originalAmountMinor,
            String originalCurrency,
            long convertedAmountMinor,
            String targetCurrency,
            BigDecimal rate,
            String provider,
            Instant rateTimestamp) {}

    private final FxRateRepository fxRateRepository;

    public CurrencyConversionService(FxRateRepository fxRateRepository) {
        this.fxRateRepository = fxRateRepository;
    }

    public FxConversionResult convert(long amountMinor, String fromCurrency, String toCurrency) {
        if (amountMinor < 0) {
            throw new BadRequestException("INVALID_AMOUNT", "Amount must be non-negative.");
        }
        String from = fromCurrency.trim().toUpperCase(Locale.ROOT);
        String to = toCurrency.trim().toUpperCase(Locale.ROOT);
        if (from.equals(to)) {
            return new FxConversionResult(
                    amountMinor, from, amountMinor, to, BigDecimal.ONE, "IDENTITY", Instant.now());
        }

        FxRateDocument rateDoc =
                fxRateRepository
                        .findByBaseCurrencyAndTargetCurrency(from, to)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FX rate not available for " + from + " -> " + to));

        long converted =
                BigDecimal.valueOf(amountMinor)
                        .multiply(rateDoc.rate())
                        .setScale(0, RoundingMode.HALF_UP)
                        .longValue();

        return new FxConversionResult(
                amountMinor,
                from,
                converted,
                to,
                rateDoc.rate(),
                rateDoc.provider(),
                rateDoc.rateTimestamp());
    }
}
