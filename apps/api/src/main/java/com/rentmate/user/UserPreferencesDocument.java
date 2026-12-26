package com.rentmate.user;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "user_preferences")
public class UserPreferencesDocument {

    @Id private String userId;
    private String preferredCurrency;
    private String preferredLocale;
    private String preferredTimezone;
    private Long budgetMinMinor;
    private Long budgetMaxMinor;
    private String budgetCurrency;
    private List<String> preferredListingTypes;
    private List<String> preferredOccupancy;
    private List<String> preferredLocations;
    private List<String> preferredAmenities;
    private LocalDate availableFrom;
    private Map<String, Object> inferredPreferences;
    private Instant updatedAt;

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getPreferredCurrency() {
        return preferredCurrency;
    }

    public void setPreferredCurrency(String preferredCurrency) {
        this.preferredCurrency = preferredCurrency;
    }

    public String getPreferredLocale() {
        return preferredLocale;
    }

    public void setPreferredLocale(String preferredLocale) {
        this.preferredLocale = preferredLocale;
    }

    public String getPreferredTimezone() {
        return preferredTimezone;
    }

    public void setPreferredTimezone(String preferredTimezone) {
        this.preferredTimezone = preferredTimezone;
    }

    public Long getBudgetMinMinor() {
        return budgetMinMinor;
    }

    public void setBudgetMinMinor(Long budgetMinMinor) {
        this.budgetMinMinor = budgetMinMinor;
    }

    public Long getBudgetMaxMinor() {
        return budgetMaxMinor;
    }

    public void setBudgetMaxMinor(Long budgetMaxMinor) {
        this.budgetMaxMinor = budgetMaxMinor;
    }

    public String getBudgetCurrency() {
        return budgetCurrency;
    }

    public void setBudgetCurrency(String budgetCurrency) {
        this.budgetCurrency = budgetCurrency;
    }

    public List<String> getPreferredListingTypes() {
        return preferredListingTypes;
    }

    public void setPreferredListingTypes(List<String> preferredListingTypes) {
        this.preferredListingTypes = preferredListingTypes;
    }

    public List<String> getPreferredOccupancy() {
        return preferredOccupancy;
    }

    public void setPreferredOccupancy(List<String> preferredOccupancy) {
        this.preferredOccupancy = preferredOccupancy;
    }

    public List<String> getPreferredLocations() {
        return preferredLocations;
    }

    public void setPreferredLocations(List<String> preferredLocations) {
        this.preferredLocations = preferredLocations;
    }

    public List<String> getPreferredAmenities() {
        return preferredAmenities;
    }

    public void setPreferredAmenities(List<String> preferredAmenities) {
        this.preferredAmenities = preferredAmenities;
    }

    public LocalDate getAvailableFrom() {
        return availableFrom;
    }

    public void setAvailableFrom(LocalDate availableFrom) {
        this.availableFrom = availableFrom;
    }

    public Map<String, Object> getInferredPreferences() {
        return inferredPreferences;
    }

    public void setInferredPreferences(Map<String, Object> inferredPreferences) {
        this.inferredPreferences = inferredPreferences;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
