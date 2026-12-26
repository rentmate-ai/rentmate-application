package com.rentmate.recommendation;

import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.recommendation.ListingInteractionDocument.InteractionType;
import com.rentmate.user.UserPreferencesDocument;
import com.rentmate.user.UserPreferencesRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Explainable hybrid feed ranker. Grounds every recommendation reason strictly in actual non-null
 * listing fields and explicit user preferences, while reserving exploration slots for recent
 * active inventory.
 */
@Service
public class RecommendationService {

    public record RecommendedListingDto(
            ListingSummaryDto listing, List<String> matchReasons, boolean exploration) {}

    private final ListingRepository listingRepository;
    private final UserPreferencesRepository preferencesRepository;
    private final ListingInteractionRepository interactionRepository;
    private final ListingService listingService;

    public RecommendationService(
            ListingRepository listingRepository,
            UserPreferencesRepository preferencesRepository,
            ListingInteractionRepository interactionRepository,
            ListingService listingService) {
        this.listingRepository = listingRepository;
        this.preferencesRepository = preferencesRepository;
        this.interactionRepository = interactionRepository;
        this.listingService = listingService;
    }

    public List<RecommendedListingDto> getRecommendations(String userId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 30);
        List<ListingDocument> candidates =
                listingRepository.findByStatusAndDeletedAtIsNullOrderByPublishedAtDesc(
                        ListingStatus.ACTIVE, PageRequest.of(0, 60));
        if (candidates.isEmpty()) {
            return List.of();
        }

        UserPreferencesDocument prefs =
                userId != null ? preferencesRepository.findById(userId).orElse(null) : null;
        Set<String> hiddenListingIds = new HashSet<>();
        if (userId != null) {
            interactionRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId).stream()
                    .filter(i -> i.interactionType() == InteractionType.HIDE)
                    .map(ListingInteractionDocument::listingId)
                    .forEach(hiddenListingIds::add);
        }

        List<ScoredCandidate> scored = new ArrayList<>();
        for (ListingDocument doc : candidates) {
            if (hiddenListingIds.contains(doc.getId()) || !ListingService.isWithinTwoMonths(doc)) {
                continue;
            }
            scored.add(score(doc, prefs));
        }

        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());

        // Reserve up to 20% of slots for recent exploration listings not already selected
        int explorationQuota = Math.max(1, safeLimit / 5);
        int personalizedQuota = safeLimit - explorationQuota;

        List<RecommendedListingDto> result = new ArrayList<>();
        Set<String> included = new HashSet<>();

        for (ScoredCandidate sc : scored) {
            if (result.size() >= personalizedQuota) break;
            result.add(
                    new RecommendedListingDto(
                            listingService.toSummaryDto(sc.doc()), sc.reasons(), false));
            included.add(sc.doc().getId());
        }

        for (ListingDocument recent : candidates) {
            if (result.size() >= safeLimit) break;
            if (!hiddenListingIds.contains(recent.getId()) && !included.contains(recent.getId())) {
                result.add(
                        new RecommendedListingDto(
                                listingService.toSummaryDto(recent),
                                List.of("Recently published active listing."),
                                true));
                included.add(recent.getId());
            }
        }
        return result;
    }

    ScoredCandidate score(ListingDocument doc, UserPreferencesDocument prefs) {
        double points = 0.0;
        List<String> reasons = new ArrayList<>();

        if (prefs != null) {
            // Location match (city or locality)
            if (prefs.getPreferredLocations() != null
                    && !prefs.getPreferredLocations().isEmpty()
                    && doc.getLocationSnapshot() != null) {
                String city = lower(doc.getLocationSnapshot().cityName());
                String locality = lower(doc.getLocationSnapshot().localityName());
                boolean locMatched =
                        prefs.getPreferredLocations().stream()
                                .map(this::lower)
                                .anyMatch(
                                        pref ->
                                                (!pref.isEmpty())
                                                        && (city.contains(pref) || locality.contains(pref)));
                if (locMatched) {
                    points += 35.0;
                    reasons.add("Matches your preferred location.");
                }
            }

            // Budget compatibility (strictly same currency)
            String prefCurrency =
                    prefs.getBudgetCurrency() != null
                            ? prefs.getBudgetCurrency()
                            : prefs.getPreferredCurrency();
            if (prefCurrency != null
                    && prefCurrency.equalsIgnoreCase(doc.getCurrency())
                    && doc.getRentMinor() != null
                    && (prefs.getBudgetMinMinor() != null || prefs.getBudgetMaxMinor() != null)) {
                boolean minOk =
                        prefs.getBudgetMinMinor() == null
                                || doc.getRentMinor() >= prefs.getBudgetMinMinor();
                boolean maxOk =
                        prefs.getBudgetMaxMinor() == null
                                || doc.getRentMinor() <= prefs.getBudgetMaxMinor();
                if (minOk && maxOk) {
                    points += 30.0;
                    reasons.add("Within your stated budget.");
                }
            }

            // Listing type match
            if (prefs.getPreferredListingTypes() != null
                    && doc.getListingType() != null
                    && prefs.getPreferredListingTypes().contains(doc.getListingType().name())) {
                points += 15.0;
                reasons.add("Matches your preferred listing type.");
            }

            // Availability date match
            if (prefs.getAvailableFrom() != null
                    && doc.getAvailableFrom() != null
                    && !doc.getAvailableFrom().isAfter(prefs.getAvailableFrom())) {
                points += 10.0;
                reasons.add("Available by your requested move-in date.");
            }

            // Amenity overlap
            if (prefs.getPreferredAmenities() != null
                    && !prefs.getPreferredAmenities().isEmpty()
                    && doc.getAmenities() != null) {
                long matches =
                        prefs.getPreferredAmenities().stream()
                                .filter(a -> doc.getAmenities().contains(a))
                                .count();
                if (matches > 0) {
                    points += Math.min(10.0, matches * 4.0);
                    reasons.add("Includes " + matches + " of your requested amenities.");
                }
            }
        }

        // Freshness boost
        if (doc.getLastConfirmedAt() != null
                && doc.getLastConfirmedAt().isAfter(Instant.now().minus(7, ChronoUnit.DAYS))) {
            points += 5.0;
            reasons.add("Recently confirmed active.");
        }

        if (reasons.isEmpty()) {
            reasons.add("Recent active listing in your launch market.");
        }

        return new ScoredCandidate(doc, points, reasons);
    }

    private String lower(String v) {
        return v == null ? "" : v.trim().toLowerCase(Locale.ROOT);
    }

    record ScoredCandidate(ListingDocument doc, double score, List<String> reasons) {}
}
