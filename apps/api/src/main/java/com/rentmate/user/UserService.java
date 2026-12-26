package com.rentmate.user;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthService;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.favorite.FavoriteRepository;
import com.rentmate.favorite.SavedSearchRepository;
import com.rentmate.inquiry.InquiryRepository;
import com.rentmate.listing.ListingRepository;
import com.rentmate.notification.NotificationRepository;
import com.rentmate.user.UserDtos.UpdatePreferencesRequest;
import com.rentmate.user.UserDtos.UpdateProfileRequest;
import com.rentmate.user.UserDtos.UserPreferencesDto;
import com.rentmate.user.UserDtos.UserProfileDto;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final UserPreferencesRepository preferencesRepository;
    private final AuthService authService;
    private final AuditService auditService;
    private final String defaultCurrency;
    private final String defaultLocale;
    private final String defaultTimezone;
    private ListingRepository listingRepository;
    private FavoriteRepository favoriteRepository;
    private SavedSearchRepository savedSearchRepository;
    private InquiryRepository inquiryRepository;
    private NotificationRepository notificationRepository;

    @Autowired(required = false)
    public void setExportRepositories(
            ListingRepository listingRepository,
            FavoriteRepository favoriteRepository,
            SavedSearchRepository savedSearchRepository,
            InquiryRepository inquiryRepository,
            NotificationRepository notificationRepository) {
        this.listingRepository = listingRepository;
        this.favoriteRepository = favoriteRepository;
        this.savedSearchRepository = savedSearchRepository;
        this.inquiryRepository = inquiryRepository;
        this.notificationRepository = notificationRepository;
    }

    public UserService(
            UserRepository userRepository,
            UserPreferencesRepository preferencesRepository,
            AuthService authService,
            AuditService auditService,
            @Value("${rentmate.defaults.currency:INR}") String defaultCurrency,
            @Value("${rentmate.defaults.locale:en-IN}") String defaultLocale,
            @Value("${rentmate.defaults.timezone:Asia/Kolkata}") String defaultTimezone) {
        this.userRepository = userRepository;
        this.preferencesRepository = preferencesRepository;
        this.authService = authService;
        this.auditService = auditService;
        this.defaultCurrency = defaultCurrency;
        this.defaultLocale = defaultLocale;
        this.defaultTimezone = defaultTimezone;
    }

    public UserProfileDto getProfile(String userId) {
        UserDocument user = loadActiveUser(userId);
        return toProfileDto(user);
    }

    public UserProfileDto updateProfile(String userId, UpdateProfileRequest req) {
        UserDocument user = loadActiveUser(userId);
        if (req.displayName() != null && !req.displayName().isBlank()) {
            user.setDisplayName(req.displayName().trim());
        }
        if (req.preferredLocale() != null && !req.preferredLocale().isBlank()) {
            user.setPreferredLocale(req.preferredLocale().trim());
        }
        if (req.countryCode() != null && !req.countryCode().isBlank()) {
            user.setCountryCode(req.countryCode().trim().toUpperCase(Locale.ROOT));
        }
        if (req.city() != null) {
            user.setCity(req.city().isBlank() ? null : req.city().trim());
        }
        if (req.timezone() != null && !req.timezone().isBlank()) {
            user.setTimezone(req.timezone().trim());
        }
        if (req.contactPreference() != null && !req.contactPreference().isBlank()) {
            user.setContactPreference(req.contactPreference().trim());
        }
        if (req.avatarObjectKey() != null) {
            user.setAvatarObjectKey(req.avatarObjectKey().isBlank() ? null : req.avatarObjectKey().trim());
        }
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);
        auditService.record(userId, "USER_PROFILE_UPDATED", "USER", userId, Map.of());
        return toProfileDto(user);
    }

    public UserPreferencesDto getPreferences(String userId) {
        loadActiveUser(userId);
        UserPreferencesDocument doc =
                preferencesRepository
                        .findById(userId)
                        .orElseGet(() -> defaultPreferencesDocument(userId));
        return toPreferencesDto(doc);
    }

    public UserPreferencesDto replacePreferences(String userId, UpdatePreferencesRequest req) {
        loadActiveUser(userId);
        if (req.budgetMinMinor() != null
                && req.budgetMaxMinor() != null
                && req.budgetMinMinor() > req.budgetMaxMinor()) {
            throw new BadRequestException(
                    "INVALID_BUDGET_RANGE", "budgetMinMinor cannot exceed budgetMaxMinor.");
        }

        UserPreferencesDocument doc =
                preferencesRepository
                        .findById(userId)
                        .orElseGet(() -> defaultPreferencesDocument(userId));

        doc.setPreferredCurrency(
                req.preferredCurrency() != null
                        ? req.preferredCurrency().toUpperCase(Locale.ROOT)
                        : defaultCurrency);
        doc.setPreferredLocale(
                req.preferredLocale() != null ? req.preferredLocale().trim() : defaultLocale);
        doc.setPreferredTimezone(
                req.preferredTimezone() != null ? req.preferredTimezone().trim() : defaultTimezone);
        doc.setBudgetMinMinor(req.budgetMinMinor());
        doc.setBudgetMaxMinor(req.budgetMaxMinor());
        doc.setBudgetCurrency(
                req.budgetCurrency() != null
                        ? req.budgetCurrency().toUpperCase(Locale.ROOT)
                        : doc.getPreferredCurrency());
        doc.setPreferredListingTypes(
                req.preferredListingTypes() != null ? req.preferredListingTypes() : List.of());
        doc.setPreferredOccupancy(
                req.preferredOccupancy() != null ? req.preferredOccupancy() : List.of());
        doc.setPreferredLocations(
                req.preferredLocations() != null ? req.preferredLocations() : List.of());
        doc.setPreferredAmenities(
                req.preferredAmenities() != null ? req.preferredAmenities() : List.of());
        doc.setAvailableFrom(req.availableFrom());
        if (Boolean.TRUE.equals(req.clearInferredPreferences())) {
            doc.setInferredPreferences(Map.of());
        }
        doc.setUpdatedAt(Instant.now());

        preferencesRepository.save(doc);
        auditService.record(userId, "USER_PREFERENCES_UPDATED", "USER_PREFERENCES", userId, Map.of());
        return toPreferencesDto(doc);
    }

    public Map<String, Object> exportUserData(String userId) {
        UserProfileDto profile = getProfile(userId);
        UserPreferencesDto prefs = getPreferences(userId);
        Map<String, Object> export = new LinkedHashMap<>();
        export.put("exportedAt", Instant.now().toString());
        export.put("profile", profile);
        export.put("preferences", prefs);
        if (listingRepository != null) {
            export.put(
                    "listings",
                    listingRepository.findByOwnerUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId));
        }
        if (favoriteRepository != null) {
            export.put("favorites", favoriteRepository.findByUserIdOrderByCreatedAtDesc(userId));
        }
        if (savedSearchRepository != null) {
            export.put(
                    "savedSearches",
                    savedSearchRepository.findByUserIdOrderByUpdatedAtDesc(userId));
        }
        if (inquiryRepository != null) {
            export.put(
                    "sentInquiries",
                    inquiryRepository.findBySenderUserIdOrderByCreatedAtDesc(userId));
        }
        if (notificationRepository != null) {
            export.put(
                    "notifications",
                    notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId));
        }
        auditService.record(userId, "USER_DATA_EXPORTED", "USER", userId, Map.of());
        return export;
    }

    public void deleteAccount(String userId) {
        UserDocument user = loadActiveUser(userId);
        Instant now = Instant.now();
        user.setStatus(UserStatus.DELETED);
        user.setDeletedAt(now);
        user.setUpdatedAt(now);
        user.setEmail("deleted-" + user.getId() + "@deleted.rentmate.local");
        user.setPhoneE164(null);
        user.setPasswordHash(null);
        user.setDisplayName("Deleted User");
        user.setAvatarObjectKey(null);
        userRepository.save(user);
        authService.logoutAll(userId);
        auditService.record(userId, "USER_ACCOUNT_DELETED", "USER", userId, Map.of());
    }

    private UserDocument loadActiveUser(String userId) {
        UserDocument user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        if (user.getStatus() == UserStatus.DELETED) {
            throw new ResourceNotFoundException("User account not found.");
        }
        return user;
    }

    private UserPreferencesDocument defaultPreferencesDocument(String userId) {
        UserPreferencesDocument doc = new UserPreferencesDocument();
        doc.setUserId(userId);
        doc.setPreferredCurrency(defaultCurrency);
        doc.setPreferredLocale(defaultLocale);
        doc.setPreferredTimezone(defaultTimezone);
        doc.setBudgetCurrency(defaultCurrency);
        doc.setPreferredListingTypes(List.of());
        doc.setPreferredOccupancy(List.of());
        doc.setPreferredLocations(List.of());
        doc.setPreferredAmenities(List.of());
        doc.setInferredPreferences(Map.of());
        doc.setUpdatedAt(Instant.now());
        return doc;
    }

    private UserProfileDto toProfileDto(UserDocument user) {
        return new UserProfileDto(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarObjectKey(),
                user.getStatus(),
                user.getRoles(),
                user.getPreferredLocale(),
                user.getCountryCode(),
                user.getCity(),
                user.getTimezone(),
                user.getContactPreference(),
                user.getEmailVerifiedAt() != null,
                user.getPhoneVerifiedAt() != null,
                user.getCreatedAt());
    }

    private UserPreferencesDto toPreferencesDto(UserPreferencesDocument doc) {
        return new UserPreferencesDto(
                doc.getPreferredCurrency(),
                doc.getPreferredLocale(),
                doc.getPreferredTimezone(),
                doc.getBudgetMinMinor(),
                doc.getBudgetMaxMinor(),
                doc.getBudgetCurrency(),
                doc.getPreferredListingTypes(),
                doc.getPreferredOccupancy(),
                doc.getPreferredLocations(),
                doc.getPreferredAmenities(),
                doc.getAvailableFrom(),
                doc.getInferredPreferences(),
                doc.getUpdatedAt());
    }
}
