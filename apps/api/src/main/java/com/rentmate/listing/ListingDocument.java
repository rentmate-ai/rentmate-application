package com.rentmate.listing;

import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.BrokerageType;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.listing.ListingEnums.SourceType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "listings")
public class ListingDocument {

    @Id private String id;
    private String propertyId;
    private String ownerUserId;
    private ListingType listingType;
    private String title;
    private String description;
    private ListingStatus status;
    private SourceType sourceType;
    private Long rentMinor;
    private String currency;
    private BillingPeriod billingPeriod;
    private Long depositMinor;
    private String depositCurrency;
    private BrokerageType brokerageType;
    private Long brokerageAmountMinor;
    private LocalDate availableFrom;
    private Integer leaseMinMonths;
    private Integer leaseMaxMonths;
    private OccupancyType occupancyType;
    private Integer availableBeds;
    private Integer roomCount;
    private FurnishingStatus furnishing;
    private String petPolicy;
    private List<String> houseRules;
    private List<String> amenities;
    private Map<String, Object> regionalAttributes;
    private ContactVisibility contactVisibility;
    private LocationSnapshot locationSnapshot;
    private List<ListingImage> images;
    private Instant publishedAt;
    private Instant expiresAt;
    private Instant lastConfirmedAt;
    private Instant lastSeenAt;
    private ModerationStatus moderationStatus;
    private Map<String, Object> sourceAttribution;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant deletedAt;

    public record LocationSnapshot(
            String countryCode,
            String stateName,
            String cityName,
            String localityName,
            String postalCode,
            GeoJsonPoint coordinates) {}

    public record ListingImage(
            String id,
            String objectKey,
            String thumbnailKey,
            String contentType,
            Integer width,
            Integer height,
            int position,
            ModerationStatus moderationStatus,
            Instant createdAt) {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPropertyId() {
        return propertyId;
    }

    public void setPropertyId(String propertyId) {
        this.propertyId = propertyId;
    }

    public String getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(String ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public ListingType getListingType() {
        return listingType;
    }

    public void setListingType(ListingType listingType) {
        this.listingType = listingType;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public ListingStatus getStatus() {
        return status;
    }

    public void setStatus(ListingStatus status) {
        this.status = status;
    }

    public SourceType getSourceType() {
        return sourceType;
    }

    public void setSourceType(SourceType sourceType) {
        this.sourceType = sourceType;
    }

    public Long getRentMinor() {
        return rentMinor;
    }

    public void setRentMinor(Long rentMinor) {
        this.rentMinor = rentMinor;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BillingPeriod getBillingPeriod() {
        return billingPeriod;
    }

    public void setBillingPeriod(BillingPeriod billingPeriod) {
        this.billingPeriod = billingPeriod;
    }

    public Long getDepositMinor() {
        return depositMinor;
    }

    public void setDepositMinor(Long depositMinor) {
        this.depositMinor = depositMinor;
    }

    public String getDepositCurrency() {
        return depositCurrency;
    }

    public void setDepositCurrency(String depositCurrency) {
        this.depositCurrency = depositCurrency;
    }

    public BrokerageType getBrokerageType() {
        return brokerageType;
    }

    public void setBrokerageType(BrokerageType brokerageType) {
        this.brokerageType = brokerageType;
    }

    public Long getBrokerageAmountMinor() {
        return brokerageAmountMinor;
    }

    public void setBrokerageAmountMinor(Long brokerageAmountMinor) {
        this.brokerageAmountMinor = brokerageAmountMinor;
    }

    public LocalDate getAvailableFrom() {
        return availableFrom;
    }

    public void setAvailableFrom(LocalDate availableFrom) {
        this.availableFrom = availableFrom;
    }

    public Integer getLeaseMinMonths() {
        return leaseMinMonths;
    }

    public void setLeaseMinMonths(Integer leaseMinMonths) {
        this.leaseMinMonths = leaseMinMonths;
    }

    public Integer getLeaseMaxMonths() {
        return leaseMaxMonths;
    }

    public void setLeaseMaxMonths(Integer leaseMaxMonths) {
        this.leaseMaxMonths = leaseMaxMonths;
    }

    public OccupancyType getOccupancyType() {
        return occupancyType;
    }

    public void setOccupancyType(OccupancyType occupancyType) {
        this.occupancyType = occupancyType;
    }

    public Integer getAvailableBeds() {
        return availableBeds;
    }

    public void setAvailableBeds(Integer availableBeds) {
        this.availableBeds = availableBeds;
    }

    public Integer getRoomCount() {
        return roomCount;
    }

    public void setRoomCount(Integer roomCount) {
        this.roomCount = roomCount;
    }

    public FurnishingStatus getFurnishing() {
        return furnishing;
    }

    public void setFurnishing(FurnishingStatus furnishing) {
        this.furnishing = furnishing;
    }

    public String getPetPolicy() {
        return petPolicy;
    }

    public void setPetPolicy(String petPolicy) {
        this.petPolicy = petPolicy;
    }

    public List<String> getHouseRules() {
        return houseRules;
    }

    public void setHouseRules(List<String> houseRules) {
        this.houseRules = houseRules;
    }

    public List<String> getAmenities() {
        return amenities;
    }

    public void setAmenities(List<String> amenities) {
        this.amenities = amenities;
    }

    public Map<String, Object> getRegionalAttributes() {
        return regionalAttributes;
    }

    public void setRegionalAttributes(Map<String, Object> regionalAttributes) {
        this.regionalAttributes = regionalAttributes;
    }

    public ContactVisibility getContactVisibility() {
        return contactVisibility;
    }

    public void setContactVisibility(ContactVisibility contactVisibility) {
        this.contactVisibility = contactVisibility;
    }

    public LocationSnapshot getLocationSnapshot() {
        return locationSnapshot;
    }

    public void setLocationSnapshot(LocationSnapshot locationSnapshot) {
        this.locationSnapshot = locationSnapshot;
    }

    public List<ListingImage> getImages() {
        return images;
    }

    public void setImages(List<ListingImage> images) {
        this.images = images;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getLastConfirmedAt() {
        return lastConfirmedAt;
    }

    public void setLastConfirmedAt(Instant lastConfirmedAt) {
        this.lastConfirmedAt = lastConfirmedAt;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    public ModerationStatus getModerationStatus() {
        return moderationStatus;
    }

    public void setModerationStatus(ModerationStatus moderationStatus) {
        this.moderationStatus = moderationStatus;
    }

    public Map<String, Object> getSourceAttribution() {
        return sourceAttribution;
    }

    public void setSourceAttribution(Map<String, Object> sourceAttribution) {
        this.sourceAttribution = sourceAttribution;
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

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
