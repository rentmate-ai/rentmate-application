package com.rentmate.search;

import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.BrokerageType;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.property.PropertyType;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SearchDtos {

    private SearchDtos() {}

    public enum SearchSort {
        RELEVANCE,
        NEWEST,
        PRICE_ASC,
        PRICE_DESC,
        RECENTLY_CONFIRMED,
        NEAREST
    }

    public record SearchFilter(
            String q,
            String countryCode,
            String city,
            List<String> localities,
            String postalCode,
            Double latitude,
            Double longitude,
            Double radiusKm,
            Double swLat,
            Double swLng,
            Double neLat,
            Double neLng,
            List<ListingType> listingTypes,
            List<PropertyType> propertyTypes,
            String currency,
            Long minRentMinor,
            Long maxRentMinor,
            BillingPeriod billingPeriod,
            LocalDate availableFrom,
            List<FurnishingStatus> furnishing,
            List<OccupancyType> occupancy,
            List<String> amenities,
            BrokerageType brokerageType,
            SourceType sourceType,
            String tenantPreference,
            SearchSort sort) {

        public SearchFilter(
                String q,
                String countryCode,
                String city,
                List<String> localities,
                String postalCode,
                Double latitude,
                Double longitude,
                Double radiusKm,
                Double swLat,
                Double swLng,
                Double neLat,
                Double neLng,
                List<ListingType> listingTypes,
                List<PropertyType> propertyTypes,
                String currency,
                Long minRentMinor,
                Long maxRentMinor,
                BillingPeriod billingPeriod,
                LocalDate availableFrom,
                List<FurnishingStatus> furnishing,
                List<OccupancyType> occupancy,
                List<String> amenities,
                BrokerageType brokerageType,
                SourceType sourceType,
                SearchSort sort) {
            this(
                    q,
                    countryCode,
                    city,
                    localities,
                    postalCode,
                    latitude,
                    longitude,
                    radiusKm,
                    swLat,
                    swLng,
                    neLat,
                    neLng,
                    listingTypes,
                    propertyTypes,
                    currency,
                    minRentMinor,
                    maxRentMinor,
                    billingPeriod,
                    availableFrom,
                    furnishing,
                    occupancy,
                    amenities,
                    brokerageType,
                    sourceType,
                    null,
                    sort);
        }
    }

    public record SearchResultsDto(
            List<ListingSummaryDto> items,
            long totalMatching,
            SearchFilter appliedFilters) {}

    public record FacetBucket(String key, long count) {}

    public record SearchFacetsDto(
            long totalActive,
            List<FacetBucket> listingTypes,
            List<FacetBucket> furnishing,
            List<FacetBucket> cities,
            List<FacetBucket> brokerageTypes) {}

    public record MapPinDto(
            String id,
            String title,
            ListingType listingType,
            Long rentMinor,
            String currency,
            Double latitude,
            Double longitude,
            String cityName,
            String localityName) {}

    public record CompareListingsDto(
            List<ListingDetailDto> listings,
            Map<String, Object> summary) {}
}
