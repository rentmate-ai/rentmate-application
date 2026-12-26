package com.rentmate.ingestion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceCapabilities;
import com.rentmate.ingestion.IngestionModels.SourceHealth;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class JsonPartnerFeedConnector implements ListingSourceConnector {

    private final ObjectMapper objectMapper;
    private final ExternalNormalizationService normalizationService;
    private final ExternalUrlGuard urlGuard;
    private final HttpClient httpClient;

    public JsonPartnerFeedConnector(
            ObjectMapper objectMapper,
            ExternalNormalizationService normalizationService,
            ExternalUrlGuard urlGuard) {
        this.objectMapper = objectMapper;
        this.normalizationService = normalizationService;
        this.urlGuard = urlGuard;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public String providerType() {
        return "LICENSED_JSON_FEED";
    }

    @Override
    public SourceCapabilities capabilities() {
        return new SourceCapabilities(true, true, false);
    }

    @Override
    public FetchBatchResult fetch(
            SourceProviderDocument provider,
            SourceConnectionDocument connection,
            FetchCursor cursor,
            int pageSize) {
        URI safeUri = urlGuard.validateSafeUrl(provider.getFeedUrl());
        String target =
                cursor != null && cursor.cursorValue() != null && !cursor.cursorValue().isBlank()
                        ? safeUri + (safeUri.getQuery() == null ? "?" : "&") + "cursor=" + cursor.cursorValue()
                        : safeUri.toString();

        try {
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create(target))
                            .timeout(Duration.ofSeconds(10))
                            .header("Accept", "application/json")
                            .GET()
                            .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 429) {
                return new FetchBatchResult(List.of(), null, true, "RATE_LIMITED", "Provider returned 429");
            }
            if (response.statusCode() >= 400) {
                return new FetchBatchResult(
                        List.of(),
                        null,
                        false,
                        "HTTP_" + response.statusCode(),
                        "Provider returned HTTP " + response.statusCode());
            }

            return parseJsonPayload(response.body(), pageSize);
        } catch (Exception ex) {
            return new FetchBatchResult(
                    List.of(), null, false, "FETCH_ERROR", ex.getMessage());
        }
    }

    public FetchBatchResult parseJsonPayload(String jsonBody, int pageSize) throws Exception {
        JsonNode root = objectMapper.readTree(jsonBody);
        JsonNode itemsNode = root.isArray() ? root : root.path("items");
        String nextCursor = root.path("nextCursor").asText(null);

        List<SourceRecord> records = new ArrayList<>();
        for (int i = 0; i < Math.min(itemsNode.size(), pageSize); i++) {
            JsonNode item = itemsNode.get(i);
            records.add(toSourceRecord(item));
        }
        return new FetchBatchResult(records, nextCursor, false, null, null);
    }

    public SourceRecord toSourceRecord(JsonNode item) {
        List<String> amenities = new ArrayList<>();
        if (item.path("amenities").isArray()) {
            item.path("amenities").forEach(a -> amenities.add(a.asText()));
        }
        Long rentMinor =
                item.hasNonNull("rentMinor")
                        ? item.get("rentMinor").asLong()
                        : (item.hasNonNull("rentInr") ? item.get("rentInr").asLong() * 100L : null);
        LocalDate avail = null;
        if (item.hasNonNull("availableFrom")) {
            try {
                avail = LocalDate.parse(item.get("availableFrom").asText());
            } catch (Exception ignored) {}
        }
        return new SourceRecord(
                item.path("id").asText(null),
                item.path("url").asText(null),
                item.path("title").asText(null),
                item.path("description").asText(null),
                item.path("city").asText(null),
                item.path("locality").asText(null),
                item.path("state").asText(null),
                item.path("postalCode").asText(null),
                item.path("countryCode").asText("IN"),
                rentMinor,
                item.path("priceText").asText(null),
                item.path("currency").asText("INR"),
                item.path("listingType").asText(null),
                item.path("propertyType").asText(null),
                item.path("furnishing").asText(null),
                amenities,
                avail,
                item.hasNonNull("latitude") ? item.get("latitude").asDouble() : null,
                item.hasNonNull("longitude") ? item.get("longitude").asDouble() : null,
                Instant.now(),
                Instant.now(),
                TokenHashUtil.sha256Hex(item.toString()),
                Map.of());
    }

    @Override
    public NormalizedExternalListing normalize(SourceRecord record, SourceProviderDocument provider) {
        return normalizationService.normalize(record, provider);
    }

    @Override
    public SourceHealth health(
            SourceProviderDocument provider, SourceConnectionDocument connection) {
        if (!provider.isEnabled()) {
            return new SourceHealth(false, "DISABLED", "Source is disabled pending approval.");
        }
        if (connection != null && "CIRCUIT_OPEN".equals(connection.getStatus())) {
            return new SourceHealth(false, "CIRCUIT_OPEN", "Circuit breaker is open.");
        }
        return new SourceHealth(true, "HEALTHY", "Ready");
    }
}
