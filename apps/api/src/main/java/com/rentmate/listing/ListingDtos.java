package com.rentmate.listing;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.BrokerageType;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.property.PropertyType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class ListingDtos {

    private ListingDtos() {}

    public record CreateListingRequest(
            @NotNull ListingType listingType,
            @NotNull PropertyType propertyType,
            @NotBlank @Size(min = 5, max = 180) String title,
            @Size(max = 5000) String description,
            @Size(min = 2, max = 2) String countryCode,
            @Size(max = 120) String stateName,
            @NotBlank @Size(max = 120) String cityName,
            @Size(max = 160) String localityName,
            @Size(max = 20) String postalCode,
            @Size(max = 250) String publicAddress,
            @Size(max = 400) String privateAddress,
            @Size(max = 160) String buildingName,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @Min(0) @Max(20) Integer bedroomCount,
            @DecimalMin("0.0") @DecimalMax("20.0") BigDecimal bathroomCount,
            @DecimalMin("0.0") BigDecimal areaValue,
            String areaUnit,
            @NotNull @PositiveOrZero Long rentMinor,
            @Size(min = 3, max = 3) String currency,
            BillingPeriod billingPeriod,
            @PositiveOrZero Long depositMinor,
            @Size(min = 3, max = 3) String depositCurrency,
            BrokerageType brokerageType,
            @PositiveOrZero Long brokerageAmountMinor,
            LocalDate availableFrom,
            @Min(1) @Max(120) Integer leaseMinMonths,
            @Min(1) @Max(120) Integer leaseMaxMonths,
            OccupancyType occupancyType,
            @Min(1) @Max(50) Integer availableBeds,
            @Min(1) @Max(50) Integer roomCount,
            FurnishingStatus furnishing,
            String petPolicy,
            List<String> houseRules,
            List<String> amenities,
            Map<String, Object> regionalAttributes,
            ContactVisibility contactVisibility) {}

    public record UpdateListingRequest(
            ListingType listingType,
            PropertyType propertyType,
            @Size(min = 5, max = 180) String title,
            @Size(max = 5000) String description,
            @Size(min = 2, max = 2) String countryCode,
            @Size(max = 120) String stateName,
            @Size(max = 120) String cityName,
            @Size(max = 160) String localityName,
            @Size(max = 20) String postalCode,
            @Size(max = 250) String publicAddress,
            @Size(max = 400) String privateAddress,
            @Size(max = 160) String buildingName,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @Min(0) @Max(20) Integer bedroomCount,
            @DecimalMin("0.0") @DecimalMax("20.0") BigDecimal bathroomCount,
            @DecimalMin("0.0") BigDecimal areaValue,
            String areaUnit,
            @PositiveOrZero Long rentMinor,
            @Size(min = 3, max = 3) String currency,
            BillingPeriod billingPeriod,
            @PositiveOrZero Long depositMinor,
            @Size(min = 3, max = 3) String depositCurrency,
            BrokerageType brokerageType,
            @PositiveOrZero Long brokerageAmountMinor,
            LocalDate availableFrom,
            @Min(1) @Max(120) Integer leaseMinMonths,
            @Min(1) @Max(120) Integer leaseMaxMonths,
            OccupancyType occupancyType,
            @Min(1) @Max(50) Integer availableBeds,
            @Min(1) @Max(50) Integer roomCount,
            FurnishingStatus furnishing,
            String petPolicy,
            List<String> houseRules,
            List<String> amenities,
            Map<String, Object> regionalAttributes,
            ContactVisibility contactVisibility) {}

    public record ListingImageDto(
            String id,
            String objectKey,
            String url,
            String contentType,
            Integer width,
            Integer height,
            int position,
            ModerationStatus moderationStatus) {}

    public record LocationViewDto(
            String countryCode,
            String stateName,
            String cityName,
            String localityName,
            String postalCode,
            Double latitude,
            Double longitude,
            String publicAddress) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ListingDetailDto(
            String id,
            String propertyId,
            String ownerUserId,
            String ownerDisplayName,
            ListingType listingType,
            PropertyType propertyType,
            String title,
            String description,
            ListingStatus status,
            SourceType sourceType,
            ModerationStatus moderationStatus,
            Long rentMinor,
            String currency,
            BillingPeriod billingPeriod,
            Long depositMinor,
            String depositCurrency,
            BrokerageType brokerageType,
            Long brokerageAmountMinor,
            LocalDate availableFrom,
            Integer leaseMinMonths,
            Integer leaseMaxMonths,
            OccupancyType occupancyType,
            Integer availableBeds,
            Integer roomCount,
            Integer bedroomCount,
            BigDecimal bathroomCount,
            BigDecimal areaValue,
            String areaUnit,
            FurnishingStatus furnishing,
            String petPolicy,
            List<String> houseRules,
            List<String> amenities,
            Map<String, Object> regionalAttributes,
            ContactVisibility contactVisibility,
            LocationViewDto location,
            String privateAddress,
            String buildingName,
            List<ListingImageDto> images,
            Instant publishedAt,
            Instant expiresAt,
            Instant lastConfirmedAt,
            Instant lastSeenAt,
            Map<String, Object> sourceAttribution,
            Instant createdAt,
            Instant updatedAt) {}

    public record ListingSummaryDto(
            String id,
            ListingType listingType,
            String title,
            ListingStatus status,
            SourceType sourceType,
            Long rentMinor,
            String currency,
            BillingPeriod billingPeriod,
            String countryCode,
            String cityName,
            String localityName,
            FurnishingStatus furnishing,
            OccupancyType occupancyType,
            LocalDate availableFrom,
            String primaryImageUrl,
            Instant lastConfirmedAt,
            Instant lastSeenAt,
            Map<String, Object> sourceAttribution,
            Instant publishedAt,
            BrokerageType brokerageType,
            String tenantPreference,
            String bhk,
            Long allInMonthlyMinor,
            Long moveInTotalMinor,
            Double distanceKm) {

        public ListingSummaryDto(
                String id,
                ListingType listingType,
                String title,
                ListingStatus status,
                SourceType sourceType,
                Long rentMinor,
                String currency,
                BillingPeriod billingPeriod,
                String countryCode,
                String cityName,
                String localityName,
                FurnishingStatus furnishing,
                OccupancyType occupancyType,
                LocalDate availableFrom,
                String primaryImageUrl,
                Instant lastConfirmedAt,
                Instant lastSeenAt,
                Map<String, Object> sourceAttribution,
                Instant publishedAt) {
            this(
                    id,
                    listingType,
                    title,
                    status,
                    sourceType,
                    rentMinor,
                    currency,
                    billingPeriod,
                    countryCode,
                    cityName,
                    localityName,
                    furnishing,
                    occupancyType,
                    availableFrom,
                    primaryImageUrl,
                    lastConfirmedAt,
                    lastSeenAt,
                    sourceAttribution,
                    publishedAt,
                    null,
                    null,
                    null,
                    rentMinor,
                    rentMinor,
                    null);
        }

        public ListingSummaryDto withDistanceKm(Double newDistanceKm) {
            return new ListingSummaryDto(
                    id,
                    listingType,
                    title,
                    status,
                    sourceType,
                    rentMinor,
                    currency,
                    billingPeriod,
                    countryCode,
                    cityName,
                    localityName,
                    furnishing,
                    occupancyType,
                    availableFrom,
                    primaryImageUrl,
                    lastConfirmedAt,
                    lastSeenAt,
                    sourceAttribution,
                    publishedAt,
                    brokerageType,
                    tenantPreference,
                    bhk,
                    allInMonthlyMinor,
                    moveInTotalMinor,
                    newDistanceKm);
        }
    }

    public record PresignImageRequest(
            @NotBlank String contentType, @Positive @Max(10_485_760) long fileSizeBytes) {}

    public record PresignImageResponse(
            String imageId,
            String objectKey,
            String uploadUrl,
            String publicUrl,
            long expiresInSeconds) {}

    public record CompleteImageRequest(
            @NotBlank String imageId,
            @NotBlank String objectKey,
            @NotBlank String contentType,
            Integer width,
            Integer height) {}

    public record ReorderImagesRequest(@NotNull List<String> imageIds) {}
}
