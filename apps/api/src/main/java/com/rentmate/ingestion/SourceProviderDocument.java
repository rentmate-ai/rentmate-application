package com.rentmate.ingestion;

import com.rentmate.listing.ListingEnums.SourceType;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "source_providers")
public class SourceProviderDocument {

    @Id private String id;
    private String providerCode;
    private String displayName;
    private String providerType; // PARTNER_API, RSS_FEED, LICENSED_JSON_FEED, USER_AUTHORIZED
    private SourceType targetSourceType;
    private String feedUrl;
    private String termsUrl;
    private boolean enabled;
    private double autoPublishConfidenceThreshold;
    private int minimumIntervalSeconds;
    private Map<String, Object> rateLimitConfig;
    private Map<String, Object> retentionPolicy;
    private Instant createdAt;
    private Instant updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public void setProviderCode(String providerCode) {
        this.providerCode = providerCode;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getProviderType() {
        return providerType;
    }

    public void setProviderType(String providerType) {
        this.providerType = providerType;
    }

    public SourceType getTargetSourceType() {
        return targetSourceType;
    }

    public void setTargetSourceType(SourceType targetSourceType) {
        this.targetSourceType = targetSourceType;
    }

    public String getFeedUrl() {
        return feedUrl;
    }

    public void setFeedUrl(String feedUrl) {
        this.feedUrl = feedUrl;
    }

    public String getTermsUrl() {
        return termsUrl;
    }

    public void setTermsUrl(String termsUrl) {
        this.termsUrl = termsUrl;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public double getAutoPublishConfidenceThreshold() {
        return autoPublishConfidenceThreshold;
    }

    public void setAutoPublishConfidenceThreshold(double autoPublishConfidenceThreshold) {
        this.autoPublishConfidenceThreshold = autoPublishConfidenceThreshold;
    }

    public int getMinimumIntervalSeconds() {
        return minimumIntervalSeconds;
    }

    public void setMinimumIntervalSeconds(int minimumIntervalSeconds) {
        this.minimumIntervalSeconds = minimumIntervalSeconds;
    }

    public Map<String, Object> getRateLimitConfig() {
        return rateLimitConfig;
    }

    public void setRateLimitConfig(Map<String, Object> rateLimitConfig) {
        this.rateLimitConfig = rateLimitConfig;
    }

    public Map<String, Object> getRetentionPolicy() {
        return retentionPolicy;
    }

    public void setRetentionPolicy(Map<String, Object> retentionPolicy) {
        this.retentionPolicy = retentionPolicy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
