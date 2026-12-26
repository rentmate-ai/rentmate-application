package com.rentmate.currency;

import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.currency.CurrencyConversionService.FxConversionResult;
import com.rentmate.location.CountryDocument;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meta")
public class MetaController {

    private final CurrencyConversionService conversionService;
    private final FxRateRepository fxRateRepository;
    private final MongoTemplate mongoTemplate;

    public MetaController(
            CurrencyConversionService conversionService,
            FxRateRepository fxRateRepository,
            MongoTemplate mongoTemplate) {
        this.conversionService = conversionService;
        this.fxRateRepository = fxRateRepository;
        this.mongoTemplate = mongoTemplate;
    }

    @GetMapping("/countries")
    public ApiResponse<List<CountryDocument>> countries(HttpServletRequest request) {
        return ApiResponse.ok(mongoTemplate.findAll(CountryDocument.class), requestId(request));
    }

    @GetMapping("/currencies")
    public ApiResponse<Map<String, Object>> currencies(HttpServletRequest request) {
        List<FxRateDocument> rates = fxRateRepository.findAll();
        return ApiResponse.ok(
                Map.of(
                        "defaultCurrency", "INR",
                        "supported", List.of("INR", "USD", "GBP", "EUR", "AED", "SGD"),
                        "rates", rates),
                requestId(request));
    }

    @GetMapping("/fx-convert")
    public ApiResponse<FxConversionResult> convert(
            @RequestParam long amountMinor,
            @RequestParam String from,
            @RequestParam String to,
            HttpServletRequest request) {
        return ApiResponse.ok(
                conversionService.convert(amountMinor, from, to), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
