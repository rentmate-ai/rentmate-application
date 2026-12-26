package com.rentmate.user;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class UserDtos {

    private UserDtos() {}

    public record UserProfileDto(
            String id,
            String email,
            String displayName,
            String avatarObjectKey,
            UserStatus status,
            Set<UserRole> roles,
            String preferredLocale,
            String countryCode,
            String city,
            String timezone,
            String contactPreference,
            boolean emailVerified,
            boolean phoneVerified,
            Instant createdAt) {}

    public record UpdateProfileRequest(
            @Size(min = 2, max = 120) String displayName,
            String preferredLocale,
            @Size(min = 2, max = 2) String countryCode,
            @Size(max = 120) String city,
            String timezone,
            String contactPreference,
            String avatarObjectKey) {}

    public record UserPreferencesDto(
            String preferredCurrency,
            String preferredLocale,
            String preferredTimezone,
            Long budgetMinMinor,
            Long budgetMaxMinor,
            String budgetCurrency,
            List<String> preferredListingTypes,
            List<String> preferredOccupancy,
            List<String> preferredLocations,
            List<String> preferredAmenities,
            LocalDate availableFrom,
            Map<String, Object> inferredPreferences,
            Instant updatedAt) {}

    public record UpdatePreferencesRequest(
            @Size(min = 3, max = 3) String preferredCurrency,
            String preferredLocale,
            String preferredTimezone,
            @PositiveOrZero Long budgetMinMinor,
            @PositiveOrZero Long budgetMaxMinor,
            @Size(min = 3, max = 3) String budgetCurrency,
            List<String> preferredListingTypes,
            List<String> preferredOccupancy,
            List<String> preferredLocations,
            List<String> preferredAmenities,
            LocalDate availableFrom,
            Boolean clearInferredPreferences) {}
}
