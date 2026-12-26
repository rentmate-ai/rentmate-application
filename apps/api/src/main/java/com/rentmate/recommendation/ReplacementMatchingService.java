package com.rentmate.recommendation;

import com.rentmate.common.exception.BadRequestException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingService;
import com.rentmate.search.SearchService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/**
 * Matches REPLACEMENT and ROOMMATE_WANTED listings strictly using practical property, budget,
 * occupancy, move-in date, and house-rule preferences. Never infers or ranks on protected or
 * sensitive personal attributes.
 */
@Service
public class ReplacementMatchingService {

    public record ReplacementMatchRequest(
            String countryCode,
            String city,
            String locality,
            String currency,
            Long maxRentMinor,
            LocalDate moveInDate,
            OccupancyType occupancyType,
            FurnishingStatus furnishing,
            List<String> amenities,
            String petPolicy) {}

    public record ReplacementMatchDto(
            ListingSummaryDto listing, int matchScore, List<String> matchReasons) {}

    private final MongoTemplate mongoTemplate;
    private final ListingService listingService;

    public ReplacementMatchingService(
            MongoTemplate mongoTemplate, ListingService listingService) {
        this.mongoTemplate = mongoTemplate;
        this.listingService = listingService;
    }

    public List<ReplacementMatchDto> findMatches(ReplacementMatchRequest req, int limit) {
        if (req.maxRentMinor() != null && (req.currency() == null || req.currency().isBlank())) {
            throw new BadRequestException(
                    "CURRENCY_REQUIRED", "Explicit currency is required when filtering by rent.");
        }

        String cc =
                req.countryCode() != null && !req.countryCode().isBlank()
                        ? req.countryCode().trim().toUpperCase(Locale.ROOT)
                        : "IN";

        List<Criteria> filters = new ArrayList<>();
        filters.add(Criteria.where("status").is(ListingStatus.ACTIVE));
        filters.add(Criteria.where("deletedAt").is(null));
        filters.add(SearchService.freshWithinTwoMonthsCriteria());
        filters.add(
                Criteria.where("listingType")
                        .in(ListingType.REPLACEMENT, ListingType.ROOMMATE_WANTED, ListingType.PRIVATE_ROOM));
        filters.add(Criteria.where("locationSnapshot.countryCode").is(cc));

        if (req.city() != null && !req.city().isBlank()) {
            filters.add(
                    Criteria.where("locationSnapshot.cityName")
                            .regex(Pattern.quote(req.city().trim()), "i"));
        }
        if (req.maxRentMinor() != null) {
            filters.add(Criteria.where("currency").is(req.currency().trim().toUpperCase(Locale.ROOT)));
            filters.add(Criteria.where("rentMinor").lte(req.maxRentMinor()));
        }

        Query q =
                Query.query(new Criteria().andOperator(filters))
                        .with(Sort.by(Sort.Direction.DESC, "publishedAt"))
                        .limit(50);

        List<ListingDocument> candidates = mongoTemplate.find(q, ListingDocument.class);
        List<ReplacementMatchDto> scored = new ArrayList<>();

        for (ListingDocument doc : candidates) {
            int score = 0;
            List<String> reasons = new ArrayList<>();

            if (doc.getListingType() == ListingType.REPLACEMENT
                    || doc.getListingType() == ListingType.ROOMMATE_WANTED) {
                score += 25;
                reasons.add("Dedicated replacement/flatmate listing.");
            }
            if (req.locality() != null
                    && !req.locality().isBlank()
                    && doc.getLocationSnapshot() != null
                    && doc.getLocationSnapshot().localityName() != null
                    && doc.getLocationSnapshot()
                            .localityName()
                            .toLowerCase(Locale.ROOT)
                            .contains(req.locality().trim().toLowerCase(Locale.ROOT))) {
                score += 25;
                reasons.add("In your preferred locality (" + doc.getLocationSnapshot().localityName() + ").");
            }
            if (req.maxRentMinor() != null && doc.getRentMinor() != null) {
                score += 20;
                reasons.add("Within your stated budget.");
            }
            if (req.occupancyType() != null
                    && doc.getOccupancyType() != null
                    && (doc.getOccupancyType() == req.occupancyType()
                            || doc.getOccupancyType() == OccupancyType.ANY)) {
                score += 15;
                reasons.add("Matches requested occupancy (" + doc.getOccupancyType() + ").");
            }
            if (req.moveInDate() != null
                    && doc.getAvailableFrom() != null
                    && !doc.getAvailableFrom().isAfter(req.moveInDate())) {
                score += 10;
                reasons.add("Available by your requested move-in date.");
            }
            if (req.furnishing() != null && doc.getFurnishing() == req.furnishing()) {
                score += 5;
                reasons.add("Furnishing matches (" + req.furnishing() + ").");
            }
            if (req.petPolicy() != null
                    && !req.petPolicy().isBlank()
                    && req.petPolicy().equalsIgnoreCase(doc.getPetPolicy())) {
                score += 5;
                reasons.add("Matches pet policy.");
            }
            if (req.amenities() != null && !req.amenities().isEmpty() && doc.getAmenities() != null) {
                long overlap =
                        req.amenities().stream()
                                .filter(a -> doc.getAmenities().contains(a))
                                .count();
                if (overlap > 0) {
                    score += (int) Math.min(10, overlap * 3);
                    reasons.add("Includes " + overlap + " requested amenity match(es).");
                }
            }
            if (reasons.isEmpty()) {
                reasons.add("Active room/flatmate opportunity in your selected city.");
            }
            scored.add(
                    new ReplacementMatchDto(listingService.toSummaryDto(doc), score, reasons));
        }

        return scored.stream()
                .sorted(Comparator.comparingInt(ReplacementMatchDto::matchScore).reversed())
                .limit(Math.min(Math.max(limit, 1), 30))
                .toList();
    }
}
