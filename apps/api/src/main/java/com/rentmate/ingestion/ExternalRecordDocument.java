package com.rentmate.ingestion;

import java.time.Instant;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "external_records")
public class ExternalRecordDocument {

    @Id private String id;
    private String providerId;
    private String externalRecordId;
    private String canonicalSourceUrl;
    private String listingId;
    private String payloadHash;
    private String textFingerprint;
    private String extractionStatus; // NORMALIZED, NEEDS_REVIEW, REJECTED
    private double extractionConfidence;
    private Instant firstSeenAt;
    private Instant lastSeenAt;
    private Instant sourcePublishedAt;
    private Instant sourceUpdatedAt;
    private Instant sourceDeletedAt;
    private Map<String, Object> attribution;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getProviderId() {
        return providerId;
    }

    public void setProviderId(String providerId) {
        this.providerId = providerId;
    }

    public String getExternalRecordId() {
        return externalRecordId;
    }

    public void setExternalRecordId(String externalRecordId) {
        this.externalRecordId = externalRecordId;
    }

    public String getCanonicalSourceUrl() {
        return canonicalSourceUrl;
    }

    public void setCanonicalSourceUrl(String canonicalSourceUrl) {
        this.canonicalSourceUrl = canonicalSourceUrl;
    }

    public String getListingId() {
        return listingId;
    }

    public void setListingId(String listingId) {
        this.listingId = listingId;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }

    public String getTextFingerprint() {
        return textFingerprint;
    }

    public void setTextFingerprint(String textFingerprint) {
        this.textFingerprint = textFingerprint;
    }

    public String getExtractionStatus() {
        return extractionStatus;
    }

    public void setExtractionStatus(String extractionStatus) {
        this.extractionStatus = extractionStatus;
    }

    public double getExtractionConfidence() {
        return extractionConfidence;
    }

    public void setExtractionConfidence(double extractionConfidence) {
        this.extractionConfidence = extractionConfidence;
    }

    public Instant getFirstSeenAt() {
        return firstSeenAt;
    }

    public void setFirstSeenAt(Instant firstSeenAt) {
        this.firstSeenAt = firstSeenAt;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    public Instant getSourcePublishedAt() {
        return sourcePublishedAt;
    }

    public void setSourcePublishedAt(Instant sourcePublishedAt) {
        this.sourcePublishedAt = sourcePublishedAt;
    }

    public Instant getSourceUpdatedAt() {
        return sourceUpdatedAt;
    }

    public void setSourceUpdatedAt(Instant sourceUpdatedAt) {
        this.sourceUpdatedAt = sourceUpdatedAt;
    }

    public Instant getSourceDeletedAt() {
        return sourceDeletedAt;
    }

    public void setSourceDeletedAt(Instant sourceDeletedAt) {
        this.sourceDeletedAt = sourceDeletedAt;
    }

    public Map<String, Object> getAttribution() {
        return attribution;
    }

    public void setAttribution(Map<String, Object> attribution) {
        this.attribution = attribution;
    }
}
