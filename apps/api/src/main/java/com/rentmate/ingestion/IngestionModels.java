package com.rentmate.ingestion;

import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.property.PropertyType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class IngestionModels {

    private IngestionModels() {}

    public record SourceCapabilities(
            boolean supportsIncrementalCursor,
            boolean supportsRateLimitHeaders,
            boolean allowsImageCaching) {}

    public record FetchCursor(String cursorValue, Instant since) {}

    public record SourceRecord(
            String externalRecordId,
            String canonicalSourceUrl,
            String rawTitle,
            String rawDescription,
            String rawCity,
            String rawLocality,
            String rawState,
            String rawPostalCode,
            String rawCountryCode,
            Long rentMinor,
            String rawPriceText,
            String currency,
            String rawListingType,
            String rawPropertyType,
            String rawFurnishing,
            List<String> rawAmenities,
            LocalDate availableFrom,
            Double latitude,
            Double longitude,
            Instant sourcePublishedAt,
            Instant sourceUpdatedAt,
            String payloadHash,
            Map<String, Object> rawMetadata) {}

    public record FetchBatchResult(
            List<SourceRecord> records,
            String nextCursor,
            boolean rateLimited,
            String errorCode,
            String errorMessage) {}

    public record NormalizedExternalListing(
            String externalRecordId,
            String canonicalSourceUrl,
            String title,
            String description,
            ListingType listingType,
            PropertyType propertyType,
            String countryCode,
            String stateName,
            String cityName,
            String localityName,
            String postalCode,
            Double latitude,
            Double longitude,
            Long rentMinor,
            String currency,
            BillingPeriod billingPeriod,
            FurnishingStatus furnishing,
            OccupancyType occupancyType,
            LocalDate availableFrom,
            List<String> amenities,
            double confidence,
            List<String> missingFields,
            Instant sourcePublishedAt,
            Instant sourceUpdatedAt,
            String payloadHash,
            Map<String, Object> attribution) {}

    public record SourceHealth(boolean healthy, String status, String message) {}
}
