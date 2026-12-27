package com.rentmate.search;

import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.BrokerageType;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationSearchService;
import com.rentmate.property.PropertyType;
import com.rentmate.search.SearchDtos.CompareListingsDto;
import com.rentmate.search.SearchDtos.MapPinDto;
import com.rentmate.search.SearchDtos.SearchFacetsDto;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.search.SearchDtos.SearchResultsDto;
import com.rentmate.search.SearchDtos.SearchSort;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SearchController {

    private final SearchService searchService;
    private final LocationSearchService locationSearchService;

    public SearchController(
            SearchService searchService, LocationSearchService locationSearchService) {
        this.searchService = searchService;
        this.locationSearchService = locationSearchService;
    }

    @GetMapping("/search/listings")
    public ApiResponse<SearchResultsDto> searchListings(
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "IN") String country,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) List<String> localities,
            @RequestParam(required = false) String postalCode,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) List<ListingType> listingType,
            @RequestParam(required = false) List<PropertyType> propertyType,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Long minRentMinor,
            @RequestParam(required = false) Long maxRentMinor,
            @RequestParam(required = false) BillingPeriod billingPeriod,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate availableFrom,
            @RequestParam(required = false) List<FurnishingStatus> furnishing,
            @RequestParam(required = false) List<OccupancyType> occupancy,
            @RequestParam(required = false) List<String> amenities,
            @RequestParam(required = false) BrokerageType brokerageType,
            @RequestParam(required = false) SourceType sourceType,
            @RequestParam(required = false) String tenantPreference,
            @RequestParam(required = false, defaultValue = "RELEVANCE") SearchSort sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit,
            HttpServletRequest request) {
        SearchFilter filter =
                new SearchFilter(
                        q,
                        country,
                        city,
                        localities,
                        postalCode,
                        latitude,
                        longitude,
                        radiusKm,
                        null,
                        null,
                        null,
                        null,
                        listingType,
                        propertyType,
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
                        tenantPreference,
                        sort);
        SearchService.SearchPageResult page = searchService.searchListings(filter, cursor, limit);
        return ApiResponse.ok(page.results(), requestId(request), page.nextCursor());
    }

    @GetMapping("/search/suggestions")
    public ApiResponse<List<LocationSuggestionDto>> suggestions(
            @RequestParam String q,
            @RequestParam(defaultValue = "IN") String country,
            @RequestParam(defaultValue = "8") int limit,
            HttpServletRequest request) {
        return ApiResponse.ok(
                locationSearchService.suggest(q, country, limit), requestId(request));
    }

    @GetMapping("/search/facets")
    public ApiResponse<SearchFacetsDto> facets(
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "IN") String country,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) List<ListingType> listingType,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Long minRentMinor,
            @RequestParam(required = false) Long maxRentMinor,
            HttpServletRequest request) {
        SearchFilter filter =
                new SearchFilter(
                        q,
                        country,
                        city,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        listingType,
                        null,
                        currency,
                        minRentMinor,
                        maxRentMinor,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        SearchSort.RELEVANCE);
        return ApiResponse.ok(searchService.getFacets(filter), requestId(request));
    }

    @GetMapping("/search/map")
    public ApiResponse<List<MapPinDto>> mapSearch(
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "IN") String country,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) List<String> localities,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) Double swLat,
            @RequestParam(required = false) Double swLng,
            @RequestParam(required = false) Double neLat,
            @RequestParam(required = false) Double neLng,
            @RequestParam(required = false) List<ListingType> listingType,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) Long maxRentMinor,
            @RequestParam(required = false) List<FurnishingStatus> furnishing,
            @RequestParam(required = false) List<OccupancyType> occupancy,
            @RequestParam(required = false) List<String> amenities,
            @RequestParam(required = false) BrokerageType brokerageType,
            @RequestParam(required = false) String tenantPreference,
            @RequestParam(defaultValue = "50") int limit,
            HttpServletRequest request) {
        SearchFilter filter =
                new SearchFilter(
                        q,
                        country,
                        city,
                        localities,
                        null,
                        latitude,
                        longitude,
                        radiusKm,
                        swLat,
                        swLng,
                        neLat,
                        neLng,
                        listingType,
                        null,
                        currency,
                        null,
                        maxRentMinor,
                        null,
                        null,
                        furnishing,
                        occupancy,
                        amenities,
                        brokerageType,
                        null,
                        tenantPreference,
                        SearchSort.RELEVANCE);
        return ApiResponse.ok(searchService.searchMap(filter, limit), requestId(request));
    }

    @GetMapping("/listings/{listingId}/similar")
    public ApiResponse<List<ListingSummaryDto>> similar(
            @PathVariable String listingId,
            @RequestParam(defaultValue = "6") int limit,
            HttpServletRequest request) {
        return ApiResponse.ok(searchService.findSimilar(listingId, limit), requestId(request));
    }

    @GetMapping("/listings/compare")
    public ApiResponse<CompareListingsDto> compare(
            @RequestParam List<String> ids, HttpServletRequest request) {
        return ApiResponse.ok(searchService.compareListings(ids), requestId(request));
    }

    @GetMapping("/listings/{listingId}/compare-data")
    public ApiResponse<CompareListingsDto> compareData(
            @PathVariable String listingId, HttpServletRequest request) {
        return ApiResponse.ok(searchService.compareListings(List.of(listingId)), requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
