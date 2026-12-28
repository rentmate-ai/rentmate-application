package com.rentmate.notification;

import com.rentmate.favorite.SavedSearchDocument;
import com.rentmate.favorite.SavedSearchRepository;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Event-driven saved-search matching with strict per-(user, savedSearch, listing) deduplication
 * and explicit user notification-preference enforcement.
 */
@Service
public class ProactiveMatchingService {

    private final SavedSearchRepository savedSearchRepository;
    private final ListingRepository listingRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final String appBaseUrl;
    private UserPresenceService userPresenceService;

    @Autowired(required = false)
    public void setUserPresenceService(UserPresenceService userPresenceService) {
        this.userPresenceService = userPresenceService;
    }

    public ProactiveMatchingService(
            SavedSearchRepository savedSearchRepository,
            ListingRepository listingRepository,
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            UserRepository userRepository,
            EmailService emailService,
            @Value("${rentmate.app-base-url:http://localhost:3000}") String appBaseUrl) {
        this.savedSearchRepository = savedSearchRepository;
        this.listingRepository = listingRepository;
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.appBaseUrl = appBaseUrl;
    }

    public int matchSavedSearchesForListing(String listingId) {
        ListingDocument listing = listingRepository.findById(listingId).orElse(null);
        if (listing == null
                || listing.getDeletedAt() != null
                || listing.getStatus() != ListingStatus.ACTIVE) {
            return 0;
        }

        int createdCount = 0;
        for (SavedSearchDocument search : savedSearchRepository.findAll()) {
            if (!search.isNotificationEnabled()) {
                continue;
            }
            if (listing.getOwnerUserId() != null
                    && listing.getOwnerUserId().equals(search.getUserId())) {
                continue;
            }
            if (!matchesFilter(listing, search.getFilters())) {
                continue;
            }
            if (createDeduplicatedAlert(search, listing)) {
                createdCount++;
            }
        }
        return createdCount;
    }

    public boolean matchesFilter(ListingDocument listing, SearchFilter filter) {
        if (filter == null) {
            return false;
        }
        LocationSnapshot snap = listing.getLocationSnapshot();
        if (filter.countryCode() != null
                && (snap == null || !filter.countryCode().equalsIgnoreCase(snap.countryCode()))) {
            return false;
        }
        if (filter.city() != null && !filter.city().isBlank()) {
            if (snap == null
                    || snap.cityName() == null
                    || !snap.cityName().toLowerCase().contains(filter.city().trim().toLowerCase())) {
                return false;
            }
        }
        if (filter.localities() != null && !filter.localities().isEmpty()) {
            String loc = snap != null && snap.localityName() != null ? snap.localityName().toLowerCase(Locale.ROOT) : "";
            String titleLow = listing.getTitle() != null ? listing.getTitle().toLowerCase(Locale.ROOT) : "";
            String descLow = listing.getDescription() != null ? listing.getDescription().toLowerCase(Locale.ROOT) : "";
            boolean locMatch =
                    filter.localities().stream()
                            .map(l -> l.trim().toLowerCase(Locale.ROOT))
                            .filter(l -> !l.isEmpty())
                            .anyMatch(l -> loc.contains(l) || titleLow.contains(l) || descLow.contains(l));
            if (!locMatch) {
                return false;
            }
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            if (!matchesKeywords(listing, filter.q())) {
                return false;
            }
        }
        if (filter.availableFrom() != null
                && listing.getAvailableFrom() != null
                && listing.getAvailableFrom().isAfter(filter.availableFrom())) {
            return false;
        }
        if (filter.listingTypes() != null && !filter.listingTypes().isEmpty()) {
            if (listing.getListingType() == null
                    || !filter.listingTypes().contains(listing.getListingType())) {
                return false;
            }
        }
        if (filter.minRentMinor() != null || filter.maxRentMinor() != null) {
            if (filter.currency() == null
                    || !filter.currency().equalsIgnoreCase(listing.getCurrency())
                    || listing.getRentMinor() == null) {
                return false;
            }
            if (filter.minRentMinor() != null && listing.getRentMinor() < filter.minRentMinor()) {
                return false;
            }
            if (filter.maxRentMinor() != null && listing.getRentMinor() > filter.maxRentMinor()) {
                return false;
            }
        }
        if (filter.furnishing() != null && !filter.furnishing().isEmpty()) {
            if (listing.getFurnishing() == null
                    || !filter.furnishing().contains(listing.getFurnishing())) {
                return false;
            }
        }
        if (filter.occupancy() != null && !filter.occupancy().isEmpty()) {
            if (listing.getOccupancyType() == null
                    || !filter.occupancy().contains(listing.getOccupancyType())) {
                return false;
            }
        }
        if (filter.brokerageType() != null && filter.brokerageType() != listing.getBrokerageType()) {
            return false;
        }
        if (filter.amenities() != null && !filter.amenities().isEmpty()) {
            List<String> listingAmenities = listing.getAmenities() != null ? listing.getAmenities() : List.of();
            if (!listingAmenities.containsAll(filter.amenities())) {
                return false;
            }
        }
        return true;
    }

    private static final Set<String> KEYWORD_STOP_WORDS =
            Set.of("in", "at", "near", "nearby", "around", "for", "with", "and", "or", "the", "from");

    private boolean matchesKeywords(ListingDocument listing, String rawQuery) {
        StringBuilder searchable = new StringBuilder();
        if (listing.getTitle() != null) searchable.append(listing.getTitle()).append(' ');
        if (listing.getDescription() != null) searchable.append(listing.getDescription()).append(' ');
        LocationSnapshot snap = listing.getLocationSnapshot();
        if (snap != null) {
            if (snap.cityName() != null) searchable.append(snap.cityName()).append(' ');
            if (snap.localityName() != null) searchable.append(snap.localityName()).append(' ');
        }
        if (listing.getAmenities() != null) {
            listing.getAmenities().forEach(a -> searchable.append(a).append(' '));
        }
        if (listing.getHouseRules() != null) {
            listing.getHouseRules().forEach(r -> searchable.append(r).append(' '));
        }
        if (listing.getRegionalAttributes() != null) {
            listing.getRegionalAttributes().values().forEach(v -> {
                if (v != null) searchable.append(v).append(' ');
            });
        }
        String haystack = searchable.toString().toLowerCase(Locale.ROOT);
        for (String part : rawQuery.trim().split("[\\s,;]+")) {
            String token = part.replaceAll("[^a-zA-Z0-9.\\-]", "").toLowerCase(Locale.ROOT);
            if (token.length() < 2 || KEYWORD_STOP_WORDS.contains(token)) {
                continue;
            }
            if (!haystack.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private boolean createDeduplicatedAlert(SavedSearchDocument search, ListingDocument listing) {
        String dedupeKey =
                "saved_match:" + search.getUserId() + ":" + search.getId() + ":" + listing.getId();
        if (notificationRepository.findByDeduplicationKey(dedupeKey).isPresent()) {
            return false;
        }

        NotificationPreferenceDocument prefs =
                preferenceRepository
                        .findById(search.getUserId())
                        .orElseGet(
                                () -> {
                                    NotificationPreferenceDocument def =
                                            new NotificationPreferenceDocument();
                                    def.setUserId(search.getUserId());
                                    def.setInAppEnabled(true);
                                    def.setEmailEnabled(true);
                                    return def;
                                });

        if (!prefs.isInAppEnabled() && !prefs.isEmailEnabled()) {
            return false;
        }

        Instant now = Instant.now();
        NotificationDocument notif = new NotificationDocument();
        notif.setId(UUID.randomUUID().toString());
        notif.setUserId(search.getUserId());
        notif.setNotificationType("SAVED_SEARCH_MATCH");
        notif.setChannel(prefs.isInAppEnabled() ? "IN_APP" : "EMAIL");
        notif.setStatus(prefs.isInAppEnabled() ? "UNREAD" : "SENT");
        notif.setDeduplicationKey(dedupeKey);
        notif.setPayload(
                Map.of(
                        "savedSearchId", search.getId(),
                        "savedSearchName", search.getName(),
                        "listingId", listing.getId(),
                        "listingTitle", listing.getTitle(),
                        "cityName",
                                listing.getLocationSnapshot() != null
                                                && listing.getLocationSnapshot().cityName() != null
                                        ? listing.getLocationSnapshot().cityName()
                                        : "",
                        "rentMinor", listing.getRentMinor() != null ? listing.getRentMinor() : 0L,
                        "currency", listing.getCurrency() != null ? listing.getCurrency() : "INR"));
        notif.setSentAt(now);
        notif.setCreatedAt(now);

        try {
            notificationRepository.save(notif);
        } catch (DuplicateKeyException dup) {
            return false;
        }

        search.setLastMatchedAt(now);
        savedSearchRepository.save(search);

        boolean receiverOnline =
                userPresenceService != null && userPresenceService.isUserOnline(search.getUserId());
        if (prefs.isEmailEnabled() && !receiverOnline) {
            userRepository
                    .findById(search.getUserId())
                    .map(UserDocument::getEmail)
                    .ifPresent(
                            email ->
                                    emailService.sendAlertEmail(
                                            email,
                                            "New match for \"" + search.getName() + "\"",
                                            "A new listing matches your saved search:\n\n"
                                                    + listing.getTitle()
                                                    + "\nView it at: "
                                                    + appBaseUrl
                                                    + "/listings/"
                                                    + listing.getId()));
        }
        return true;
    }
}
