package com.rentmate.listing;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.crypto.FieldEncryptionService;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.listing.ListingDocument.ListingImage;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingDtos.CompleteImageRequest;
import com.rentmate.listing.ListingDtos.CreateListingRequest;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingImageDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingDtos.LocationViewDto;
import com.rentmate.listing.ListingDtos.PresignImageRequest;
import com.rentmate.listing.ListingDtos.PresignImageResponse;
import com.rentmate.listing.ListingDtos.ReorderImagesRequest;
import com.rentmate.listing.ListingDtos.UpdateListingRequest;
import com.rentmate.listing.S3MediaService.UploadedObject;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationSearchService;
import com.rentmate.notification.OutboxService;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.stereotype.Service;

@Service
public class ListingService {

    private static final int MAX_IMAGES_PER_LISTING = 15;
    private static final int DEFAULT_EXPIRY_DAYS = 30;
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");

    private final ListingRepository listingRepository;
    private final PropertyRepository propertyRepository;
    private final ListingStatusHistoryRepository statusHistoryRepository;
    private final UserRepository userRepository;
    private final FieldEncryptionService encryptionService;
    private final S3MediaService s3MediaService;
    private final AuditService auditService;
    private final String defaultCountry;
    private final String defaultCurrency;
    private final boolean requireReviewForUserListings;
    private LocationSearchService locationSearchService;
    private OutboxService outboxService;

    @Autowired(required = false)
    public void setLocationSearchService(LocationSearchService locationSearchService) {
        this.locationSearchService = locationSearchService;
    }

    @Autowired(required = false)
    public void setOutboxService(OutboxService outboxService) {
        this.outboxService = outboxService;
    }

    public ListingService(
            ListingRepository listingRepository,
            PropertyRepository propertyRepository,
            ListingStatusHistoryRepository statusHistoryRepository,
            UserRepository userRepository,
            FieldEncryptionService encryptionService,
            S3MediaService s3MediaService,
            AuditService auditService,
            @Value("${rentmate.defaults.country:IN}") String defaultCountry,
            @Value("${rentmate.defaults.currency:INR}") String defaultCurrency,
            @Value("${rentmate.moderation.require-review-for-user-listings:false}")
                    boolean requireReviewForUserListings) {
        this.listingRepository = listingRepository;
        this.propertyRepository = propertyRepository;
        this.statusHistoryRepository = statusHistoryRepository;
        this.userRepository = userRepository;
        this.encryptionService = encryptionService;
        this.s3MediaService = s3MediaService;
        this.auditService = auditService;
        this.defaultCountry = defaultCountry;
        this.defaultCurrency = defaultCurrency;
        this.requireReviewForUserListings = requireReviewForUserListings;
    }

    public ListingDetailDto createDraft(AuthenticatedUser principal, CreateListingRequest req) {
        validateAvailableFromNotPast(req.availableFrom());
        Instant now = Instant.now();
        String country =
                req.countryCode() != null && !req.countryCode().isBlank()
                        ? req.countryCode().trim().toUpperCase(Locale.ROOT)
                        : defaultCountry;
        String currency =
                req.currency() != null && !req.currency().isBlank()
                        ? req.currency().trim().toUpperCase(Locale.ROOT)
                        : defaultCurrency;

        GeoJsonPoint point =
                resolveCoordinates(
                        req.latitude(),
                        req.longitude(),
                        country,
                        req.cityName(),
                        req.localityName(),
                        req.buildingName());

        PropertyDocument property = new PropertyDocument();
        property.setId(UUID.randomUUID().toString());
        property.setCreatedBy(principal.userId());
        property.setCountryCode(country);
        property.setStateName(trimToNull(req.stateName()));
        property.setCityName(req.cityName().trim());
        property.setLocalityName(trimToNull(req.localityName()));
        property.setPostalCode(trimToNull(req.postalCode()));
        property.setPropertyType(req.propertyType());
        property.setBedroomCount(req.bedroomCount());
        property.setBathroomCount(req.bathroomCount());
        property.setAreaValue(req.areaValue());
        property.setAreaUnit(trimToNull(req.areaUnit()));
        property.setFurnishing(req.furnishing() != null ? req.furnishing().name() : null);
        property.setLocation(point);
        property.setPublicAddress(trimToNull(req.publicAddress()));
        property.setPrivateAddressEncrypted(encryptionService.encrypt(req.privateAddress()));
        property.setBuildingName(trimToNull(req.buildingName()));
        property.setCreatedAt(now);
        property.setUpdatedAt(now);
        propertyRepository.save(property);

        ListingDocument listing = new ListingDocument();
        listing.setId(UUID.randomUUID().toString());
        listing.setPropertyId(property.getId());
        listing.setOwnerUserId(principal.userId());
        listing.setListingType(req.listingType());
        listing.setTitle(req.title().trim());
        listing.setDescription(trimToNull(req.description()));
        listing.setStatus(ListingStatus.DRAFT);
        listing.setSourceType(SourceType.USER_POSTED);
        listing.setModerationStatus(ModerationStatus.PENDING);
        listing.setRentMinor(req.rentMinor());
        listing.setCurrency(currency);
        listing.setBillingPeriod(
                req.billingPeriod() != null ? req.billingPeriod() : BillingPeriod.MONTHLY);
        listing.setDepositMinor(req.depositMinor());
        listing.setDepositCurrency(
                req.depositCurrency() != null
                        ? req.depositCurrency().trim().toUpperCase(Locale.ROOT)
                        : currency);
        listing.setBrokerageType(req.brokerageType());
        listing.setBrokerageAmountMinor(req.brokerageAmountMinor());
        listing.setAvailableFrom(req.availableFrom());
        listing.setLeaseMinMonths(req.leaseMinMonths());
        listing.setLeaseMaxMonths(req.leaseMaxMonths());
        listing.setOccupancyType(req.occupancyType());
        listing.setAvailableBeds(req.availableBeds());
        listing.setRoomCount(req.roomCount());
        listing.setFurnishing(req.furnishing());
        listing.setPetPolicy(trimToNull(req.petPolicy()));
        listing.setHouseRules(req.houseRules() != null ? req.houseRules() : List.of());
        listing.setAmenities(req.amenities() != null ? req.amenities() : List.of());
        listing.setRegionalAttributes(
                req.regionalAttributes() != null ? req.regionalAttributes() : Map.of());
        listing.setContactVisibility(
                req.contactVisibility() != null
                        ? req.contactVisibility()
                        : ContactVisibility.INQUIRY_ONLY);
        listing.setLocationSnapshot(
                new LocationSnapshot(
                        country,
                        property.getStateName(),
                        property.getCityName(),
                        property.getLocalityName(),
                        property.getPostalCode(),
                        point));
        listing.setImages(List.of());
        listing.setCreatedAt(now);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        recordStatusChange(listing.getId(), null, ListingStatus.DRAFT, principal.userId(), "Draft created");
        auditService.record(
                principal.userId(), "LISTING_CREATED", "LISTING", listing.getId(), Map.of());
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto getListingDetail(String listingId, AuthenticatedUser principal) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        boolean privileged = isOwnerOrAdmin(listing, principal);
        if (!privileged && listing.getStatus() != ListingStatus.ACTIVE) {
            throw new ResourceNotFoundException("Listing not found.");
        }
        PropertyDocument property =
                propertyRepository
                        .findById(listing.getPropertyId())
                        .orElseThrow(() -> new ResourceNotFoundException("Property not found."));
        return toDetailDto(listing, property, privileged);
    }

    public List<ListingSummaryDto> listPublicActive(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        return listingRepository
                .findByStatusAndDeletedAtIsNullOrderByPublishedAtDesc(
                        ListingStatus.ACTIVE, PageRequest.of(0, safeLimit * 2))
                .stream()
                .filter(ListingService::isWithinTwoMonths)
                .limit(safeLimit)
                .map(this::toSummaryDto)
                .toList();
    }

    public static boolean isWithinTwoMonths(ListingDocument doc) {
        Instant twoMonthsAgo = ZonedDateTime.now(ZoneOffset.UTC).minusMonths(2).toInstant();
        LocalDate twoMonthsAgoDate = LocalDate.now(ZoneOffset.UTC).minusMonths(2);
        if (doc.getAvailableFrom() != null && doc.getAvailableFrom().isBefore(twoMonthsAgoDate)) {
            return false;
        }
        Instant latest =
                doc.getLastConfirmedAt() != null
                        ? doc.getLastConfirmedAt()
                        : doc.getLastSeenAt() != null
                                ? doc.getLastSeenAt()
                                : doc.getPublishedAt() != null
                                        ? doc.getPublishedAt()
                                        : doc.getCreatedAt();
        return latest == null || !latest.isBefore(twoMonthsAgo);
    }

    public List<ListingSummaryDto> listMyListings(String userId) {
        return listingRepository
                .findByOwnerUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId)
                .stream()
                .map(this::toSummaryDto)
                .toList();
    }

    public ListingDetailDto updateListing(
            String listingId, AuthenticatedUser principal, UpdateListingRequest req) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        PropertyDocument property =
                propertyRepository
                        .findById(listing.getPropertyId())
                        .orElseThrow(() -> new ResourceNotFoundException("Property not found."));

        Instant now = Instant.now();

        if (req.listingType() != null) listing.setListingType(req.listingType());
        if (req.title() != null) listing.setTitle(req.title().trim());
        if (req.description() != null) listing.setDescription(trimToNull(req.description()));
        if (req.rentMinor() != null) listing.setRentMinor(req.rentMinor());
        if (req.currency() != null) listing.setCurrency(req.currency().trim().toUpperCase(Locale.ROOT));
        if (req.billingPeriod() != null) listing.setBillingPeriod(req.billingPeriod());
        if (req.depositMinor() != null) listing.setDepositMinor(req.depositMinor());
        if (req.depositCurrency() != null) {
            listing.setDepositCurrency(req.depositCurrency().trim().toUpperCase(Locale.ROOT));
        }
        if (req.brokerageType() != null) listing.setBrokerageType(req.brokerageType());
        if (req.brokerageAmountMinor() != null) listing.setBrokerageAmountMinor(req.brokerageAmountMinor());
        if (req.availableFrom() != null) {
            validateAvailableFromNotPast(req.availableFrom());
            listing.setAvailableFrom(req.availableFrom());
        }
        if (req.leaseMinMonths() != null) listing.setLeaseMinMonths(req.leaseMinMonths());
        if (req.leaseMaxMonths() != null) listing.setLeaseMaxMonths(req.leaseMaxMonths());
        if (req.occupancyType() != null) listing.setOccupancyType(req.occupancyType());
        if (req.availableBeds() != null) listing.setAvailableBeds(req.availableBeds());
        if (req.roomCount() != null) listing.setRoomCount(req.roomCount());
        if (req.furnishing() != null) {
            listing.setFurnishing(req.furnishing());
            property.setFurnishing(req.furnishing().name());
        }
        if (req.petPolicy() != null) listing.setPetPolicy(trimToNull(req.petPolicy()));
        if (req.houseRules() != null) listing.setHouseRules(req.houseRules());
        if (req.amenities() != null) listing.setAmenities(req.amenities());
        if (req.regionalAttributes() != null) listing.setRegionalAttributes(req.regionalAttributes());
        if (req.contactVisibility() != null) listing.setContactVisibility(req.contactVisibility());

        if (req.propertyType() != null) property.setPropertyType(req.propertyType());
        if (req.countryCode() != null) property.setCountryCode(req.countryCode().trim().toUpperCase(Locale.ROOT));
        if (req.stateName() != null) property.setStateName(trimToNull(req.stateName()));
        if (req.cityName() != null && !req.cityName().isBlank()) property.setCityName(req.cityName().trim());
        if (req.localityName() != null) property.setLocalityName(trimToNull(req.localityName()));
        if (req.postalCode() != null) property.setPostalCode(trimToNull(req.postalCode()));
        if (req.publicAddress() != null) property.setPublicAddress(trimToNull(req.publicAddress()));
        if (req.privateAddress() != null) {
            property.setPrivateAddressEncrypted(encryptionService.encrypt(req.privateAddress()));
        }
        if (req.buildingName() != null) property.setBuildingName(trimToNull(req.buildingName()));
        if (req.bedroomCount() != null) property.setBedroomCount(req.bedroomCount());
        if (req.bathroomCount() != null) property.setBathroomCount(req.bathroomCount());
        if (req.areaValue() != null) property.setAreaValue(req.areaValue());
        if (req.areaUnit() != null) property.setAreaUnit(trimToNull(req.areaUnit()));
        if (req.latitude() != null && req.longitude() != null) {
            property.setLocation(toGeoJsonPoint(req.latitude(), req.longitude()));
        }

        listing.setLocationSnapshot(
                new LocationSnapshot(
                        property.getCountryCode(),
                        property.getStateName(),
                        property.getCityName(),
                        property.getLocalityName(),
                        property.getPostalCode(),
                        property.getLocation()));

        property.setUpdatedAt(now);
        listing.setUpdatedAt(now);
        propertyRepository.save(property);
        listingRepository.save(listing);

        auditService.record(
                principal.userId(), "LISTING_UPDATED", "LISTING", listing.getId(), Map.of());
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto publish(String listingId, AuthenticatedUser principal) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        if (listing.getStatus() == ListingStatus.REJECTED || listing.getStatus() == ListingStatus.REMOVED) {
            throw new BadRequestException("INVALID_TRANSITION", "Listing cannot be published from " + listing.getStatus());
        }
        validatePublishable(listing);

        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        ListingStatus nextStatus =
                requireReviewForUserListings && !principal.isAdmin()
                        ? ListingStatus.PENDING_REVIEW
                        : ListingStatus.ACTIVE;

        listing.setStatus(nextStatus);
        if (nextStatus == ListingStatus.ACTIVE) {
            listing.setModerationStatus(ModerationStatus.APPROVED);
            if (listing.getPublishedAt() == null) {
                listing.setPublishedAt(now);
            }
            listing.setLastConfirmedAt(now);
            listing.setExpiresAt(now.plus(DEFAULT_EXPIRY_DAYS, ChronoUnit.DAYS));
        }
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        recordStatusChange(listingId, oldStatus, nextStatus, principal.userId(), "User published listing");
        auditService.record(
                principal.userId(),
                "LISTING_PUBLISHED",
                "LISTING",
                listingId,
                Map.of("newStatus", nextStatus.name()));
        if (nextStatus == ListingStatus.ACTIVE && outboxService != null) {
            outboxService.enqueue("ListingPublished", "LISTING", listingId, Map.of());
            outboxService.processPending();
        }
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto pause(String listingId, AuthenticatedUser principal) {
        return transitionOwnedStatus(
                listingId,
                principal,
                ListingStatus.PAUSED,
                List.of(ListingStatus.ACTIVE, ListingStatus.PENDING_REVIEW),
                "Owner paused listing",
                "LISTING_PAUSED");
    }

    public ListingDetailDto markRented(String listingId, AuthenticatedUser principal) {
        return transitionOwnedStatus(
                listingId,
                principal,
                ListingStatus.RENTED,
                List.of(ListingStatus.ACTIVE, ListingStatus.PAUSED, ListingStatus.DRAFT),
                "Owner marked listing rented",
                "LISTING_MARKED_RENTED");
    }

    public ListingDetailDto confirmAvailability(String listingId, AuthenticatedUser principal) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        if (listing.getStatus() != ListingStatus.ACTIVE && listing.getStatus() != ListingStatus.EXPIRED) {
            throw new BadRequestException(
                    "INVALID_TRANSITION", "Only ACTIVE or EXPIRED listings can be reconfirmed.");
        }
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        listing.setStatus(ListingStatus.ACTIVE);
        listing.setLastConfirmedAt(now);
        listing.setExpiresAt(now.plus(DEFAULT_EXPIRY_DAYS, ChronoUnit.DAYS));
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        if (oldStatus != ListingStatus.ACTIVE) {
            recordStatusChange(
                    listingId, oldStatus, ListingStatus.ACTIVE, principal.userId(), "Availability reconfirmed");
        }
        auditService.record(
                principal.userId(), "LISTING_AVAILABILITY_CONFIRMED", "LISTING", listingId, Map.of());
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    public void softDelete(String listingId, AuthenticatedUser principal) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        listing.setStatus(ListingStatus.REMOVED);
        listing.setDeletedAt(now);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        recordStatusChange(
                listingId, oldStatus, ListingStatus.REMOVED, principal.userId(), "Owner deleted listing");
        auditService.record(principal.userId(), "LISTING_DELETED", "LISTING", listingId, Map.of());
    }

    public PresignImageResponse presignImageUpload(
            String listingId, AuthenticatedUser principal, PresignImageRequest req) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        List<ListingImage> current = listing.getImages() != null ? listing.getImages() : List.of();
        if (current.size() >= MAX_IMAGES_PER_LISTING) {
            throw new BadRequestException(
                    "IMAGE_LIMIT_REACHED", "Maximum " + MAX_IMAGES_PER_LISTING + " images allowed.");
        }
        S3MediaService.PresignedUpload upload =
                s3MediaService.presignListingImage(listingId, req.contentType(), req.fileSizeBytes());
        return new PresignImageResponse(
                upload.imageId(),
                upload.objectKey(),
                upload.uploadUrl(),
                upload.publicUrl(),
                upload.expiresInSeconds());
    }

    public ListingDetailDto completeImageUpload(
            String listingId, AuthenticatedUser principal, CompleteImageRequest req) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        String prefix = "listings/" + listingId + "/";
        s3MediaService.verifyUploadedObject(req.objectKey(), prefix);
        return appendListingImage(
                listing,
                principal,
                req.imageId(),
                req.objectKey(),
                req.contentType(),
                req.width(),
                req.height());
    }

    public ListingDetailDto uploadImageDirect(
            String listingId, AuthenticatedUser principal, String contentType, byte[] bytes) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        List<ListingImage> existing = listing.getImages() != null ? listing.getImages() : List.of();
        if (existing.size() >= MAX_IMAGES_PER_LISTING) {
            throw new BadRequestException(
                    "IMAGE_LIMIT_REACHED", "Maximum " + MAX_IMAGES_PER_LISTING + " images allowed.");
        }
        UploadedObject uploaded = s3MediaService.putListingImage(listingId, contentType, bytes);
        return appendListingImage(
                listing,
                principal,
                uploaded.imageId(),
                uploaded.objectKey(),
                contentType,
                null,
                null);
    }

    private ListingDetailDto appendListingImage(
            ListingDocument listing,
            AuthenticatedUser principal,
            String imageId,
            String objectKey,
            String contentType,
            Integer width,
            Integer height) {
        List<ListingImage> images =
                new ArrayList<>(listing.getImages() != null ? listing.getImages() : List.of());
        if (images.size() >= MAX_IMAGES_PER_LISTING) {
            throw new BadRequestException(
                    "IMAGE_LIMIT_REACHED", "Maximum " + MAX_IMAGES_PER_LISTING + " images allowed.");
        }
        ListingImage newImage =
                new ListingImage(
                        imageId,
                        objectKey,
                        null,
                        contentType,
                        width,
                        height,
                        images.size(),
                        ModerationStatus.APPROVED,
                        Instant.now());
        images.add(newImage);
        listing.setImages(images);
        listing.setUpdatedAt(Instant.now());
        listingRepository.save(listing);

        auditService.record(
                principal.userId(),
                "LISTING_IMAGE_ADDED",
                "LISTING",
                listing.getId(),
                Map.of("imageId", imageId));
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto reorderImages(
            String listingId, AuthenticatedUser principal, ReorderImagesRequest req) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        List<ListingImage> existing = listing.getImages() != null ? listing.getImages() : List.of();
        Map<String, ListingImage> byId = new LinkedHashMap<>();
        existing.forEach(img -> byId.put(img.id(), img));

        List<ListingImage> reordered = new ArrayList<>();
        int pos = 0;
        for (String id : req.imageIds()) {
            ListingImage img = byId.remove(id);
            if (img != null) {
                reordered.add(
                        new ListingImage(
                                img.id(),
                                img.objectKey(),
                                img.thumbnailKey(),
                                img.contentType(),
                                img.width(),
                                img.height(),
                                pos++,
                                img.moderationStatus(),
                                img.createdAt()));
            }
        }
        for (ListingImage remaining : byId.values()) {
            reordered.add(
                    new ListingImage(
                            remaining.id(),
                            remaining.objectKey(),
                            remaining.thumbnailKey(),
                            remaining.contentType(),
                            remaining.width(),
                            remaining.height(),
                            pos++,
                            remaining.moderationStatus(),
                            remaining.createdAt()));
        }
        listing.setImages(reordered);
        listing.setUpdatedAt(Instant.now());
        listingRepository.save(listing);
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto deleteImage(
            String listingId, String imageId, AuthenticatedUser principal) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        List<ListingImage> existing = listing.getImages() != null ? listing.getImages() : List.of();
        ListingImage target =
                existing.stream()
                        .filter(i -> i.id().equals(imageId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Image not found."));

        List<ListingImage> updated = new ArrayList<>();
        int pos = 0;
        for (ListingImage img : existing) {
            if (!img.id().equals(imageId)) {
                updated.add(
                        new ListingImage(
                                img.id(),
                                img.objectKey(),
                                img.thumbnailKey(),
                                img.contentType(),
                                img.width(),
                                img.height(),
                                pos++,
                                img.moderationStatus(),
                                img.createdAt()));
            }
        }
        listing.setImages(updated);
        listing.setUpdatedAt(Instant.now());
        listingRepository.save(listing);
        s3MediaService.deleteObjectQuietly(target.objectKey());

        auditService.record(
                principal.userId(),
                "LISTING_IMAGE_DELETED",
                "LISTING",
                listingId,
                Map.of("imageId", imageId));
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    public ListingDetailDto toDetailDto(
            ListingDocument listing, PropertyDocument property, boolean includePrivateFields) {
        String ownerName =
                listing.getOwnerUserId() == null
                        ? null
                        : userRepository
                                .findById(listing.getOwnerUserId())
                                .map(UserDocument::getDisplayName)
                                .orElse("RentMate Member");

        LocationSnapshot snap = listing.getLocationSnapshot();
        Double lat =
                snap != null && snap.coordinates() != null ? snap.coordinates().getY() : null;
        Double lng =
                snap != null && snap.coordinates() != null ? snap.coordinates().getX() : null;

        LocationViewDto locationView =
                new LocationViewDto(
                        property.getCountryCode(),
                        property.getStateName(),
                        property.getCityName(),
                        property.getLocalityName(),
                        property.getPostalCode(),
                        lat,
                        lng,
                        property.getPublicAddress());

        String privateAddress =
                includePrivateFields
                        ? encryptionService.decrypt(property.getPrivateAddressEncrypted())
                        : null;

        List<ListingImageDto> imageDtos =
                (listing.getImages() == null ? List.<ListingImage>of() : listing.getImages())
                        .stream()
                        .sorted(Comparator.comparingInt(ListingImage::position))
                        .map(
                                img ->
                                        new ListingImageDto(
                                                img.id(),
                                                img.objectKey(),
                                                s3MediaService.publicUrl(img.objectKey()),
                                                img.contentType(),
                                                img.width(),
                                                img.height(),
                                                img.position(),
                                                img.moderationStatus()))
                        .toList();

        return new ListingDetailDto(
                listing.getId(),
                listing.getPropertyId(),
                listing.getOwnerUserId(),
                ownerName,
                listing.getListingType(),
                property.getPropertyType(),
                listing.getTitle(),
                listing.getDescription(),
                listing.getStatus(),
                listing.getSourceType(),
                listing.getModerationStatus(),
                listing.getRentMinor(),
                listing.getCurrency(),
                listing.getBillingPeriod(),
                listing.getDepositMinor(),
                listing.getDepositCurrency(),
                listing.getBrokerageType(),
                listing.getBrokerageAmountMinor(),
                listing.getAvailableFrom(),
                listing.getLeaseMinMonths(),
                listing.getLeaseMaxMonths(),
                listing.getOccupancyType(),
                listing.getAvailableBeds(),
                listing.getRoomCount(),
                property.getBedroomCount(),
                property.getBathroomCount(),
                property.getAreaValue(),
                property.getAreaUnit(),
                listing.getFurnishing(),
                listing.getPetPolicy(),
                listing.getHouseRules(),
                listing.getAmenities(),
                listing.getRegionalAttributes(),
                listing.getContactVisibility(),
                locationView,
                privateAddress,
                includePrivateFields ? property.getBuildingName() : null,
                imageDtos,
                listing.getPublishedAt(),
                listing.getExpiresAt(),
                listing.getLastConfirmedAt(),
                listing.getLastSeenAt(),
                listing.getSourceAttribution(),
                listing.getCreatedAt(),
                listing.getUpdatedAt());
    }

    public ListingSummaryDto toSummaryDto(ListingDocument listing) {
        LocationSnapshot snap = listing.getLocationSnapshot();
        String primaryUrl =
                listing.getImages() != null && !listing.getImages().isEmpty()
                        ? s3MediaService.publicUrl(
                                listing.getImages().stream()
                                        .min(Comparator.comparingInt(ListingImage::position))
                                        .get()
                                        .objectKey())
                        : null;

        Map<String, Object> reg = listing.getRegionalAttributes();
        String tenantPref = null;
        String bhk = null;
        long monthlyExtrasMajor = 0L;
        long setupMajor = 0L;
        if (reg != null) {
            Object tp = reg.get("tenantPreference");
            if (tp == null) {
                tp = reg.get("genderPreference");
            }
            if (tp != null && !"ANY".equalsIgnoreCase(String.valueOf(tp))) {
                tenantPref = String.valueOf(tp);
            }
            if (reg.get("bhk") != null) {
                bhk = String.valueOf(reg.get("bhk"));
            }
            if (reg.get("maintenanceMonthlyMajor") instanceof Number n) {
                monthlyExtrasMajor += Math.max(0L, n.longValue());
            }
            if (reg.get("maidCostMonthlyMajor") instanceof Number n) {
                monthlyExtrasMajor += Math.max(0L, n.longValue());
            }
            if (reg.get("cookCostMonthlyMajor") instanceof Number n) {
                monthlyExtrasMajor += Math.max(0L, n.longValue());
            }
            if (reg.get("setupCostMajor") instanceof Number n) {
                setupMajor = Math.max(0L, n.longValue());
            }
        }
        long baseRentMinor = listing.getRentMinor() != null ? listing.getRentMinor() : 0L;
        long depositMinor = listing.getDepositMinor() != null ? listing.getDepositMinor() : 0L;
        long allInMonthlyMinor = baseRentMinor + (monthlyExtrasMajor * 100L);
        long moveInTotalMinor = baseRentMinor + depositMinor + (setupMajor * 100L);

        return new ListingSummaryDto(
                listing.getId(),
                listing.getListingType(),
                listing.getTitle(),
                listing.getStatus(),
                listing.getSourceType(),
                listing.getRentMinor(),
                listing.getCurrency(),
                listing.getBillingPeriod(),
                snap != null ? snap.countryCode() : null,
                snap != null ? snap.cityName() : null,
                snap != null ? snap.localityName() : null,
                listing.getFurnishing(),
                listing.getOccupancyType(),
                listing.getAvailableFrom(),
                primaryUrl,
                listing.getLastConfirmedAt(),
                listing.getLastSeenAt(),
                listing.getSourceAttribution(),
                listing.getPublishedAt(),
                listing.getBrokerageType(),
                tenantPref,
                bhk,
                allInMonthlyMinor,
                moveInTotalMinor,
                null);
    }

    public void recordStatusChange(
            String listingId,
            ListingStatus oldStatus,
            ListingStatus newStatus,
            String changedBy,
            String reason) {
        statusHistoryRepository.save(
                new ListingStatusHistoryDocument(
                        UUID.randomUUID().toString(),
                        listingId,
                        oldStatus,
                        newStatus,
                        changedBy,
                        reason,
                        Instant.now()));
    }

    public ListingDocument loadNonDeletedListing(String listingId) {
        ListingDocument listing =
                listingRepository
                        .findById(listingId)
                        .orElseThrow(() -> new ResourceNotFoundException("Listing not found."));
        if (listing.getDeletedAt() != null || listing.getStatus() == ListingStatus.REMOVED) {
            throw new ResourceNotFoundException("Listing not found.");
        }
        return listing;
    }

    private ListingDetailDto transitionOwnedStatus(
            String listingId,
            AuthenticatedUser principal,
            ListingStatus targetStatus,
            List<ListingStatus> allowedFrom,
            String reason,
            String auditAction) {
        ListingDocument listing = loadNonDeletedListing(listingId);
        requireOwnerOrAdmin(listing, principal);
        if (!allowedFrom.contains(listing.getStatus())) {
            throw new BadRequestException(
                    "INVALID_TRANSITION",
                    "Cannot transition listing from " + listing.getStatus() + " to " + targetStatus);
        }
        ListingStatus oldStatus = listing.getStatus();
        listing.setStatus(targetStatus);
        listing.setUpdatedAt(Instant.now());
        listingRepository.save(listing);

        recordStatusChange(listingId, oldStatus, targetStatus, principal.userId(), reason);
        auditService.record(principal.userId(), auditAction, "LISTING", listingId, Map.of());
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return toDetailDto(listing, property, true);
    }

    private void validatePublishable(ListingDocument listing) {
        if (listing.getTitle() == null || listing.getTitle().isBlank()) {
            throw new BadRequestException("MISSING_TITLE", "Title is required to publish.");
        }
        if (listing.getRentMinor() == null || listing.getRentMinor() < 0) {
            throw new BadRequestException("INVALID_RENT", "Valid rent amount is required to publish.");
        }
        if (listing.getCurrency() == null || listing.getCurrency().length() != 3) {
            throw new BadRequestException("MISSING_CURRENCY", "Currency is required to publish.");
        }
        if (listing.getLocationSnapshot() == null
                || listing.getLocationSnapshot().cityName() == null
                || listing.getLocationSnapshot().cityName().isBlank()) {
            throw new BadRequestException("MISSING_CITY", "City is required to publish.");
        }
        validateAvailableFromNotPast(listing.getAvailableFrom());
    }

    private void validateAvailableFromNotPast(LocalDate availableFrom) {
        if (availableFrom != null && availableFrom.isBefore(LocalDate.now(INDIA_ZONE))) {
            throw new BadRequestException(
                    "INVALID_AVAILABLE_FROM", "Available from date cannot be in the past.");
        }
    }

    private boolean isOwnerOrAdmin(ListingDocument listing, AuthenticatedUser principal) {
        if (principal == null) {
            return false;
        }
        return principal.isAdmin() || principal.userId().equals(listing.getOwnerUserId());
    }

    private void requireOwnerOrAdmin(ListingDocument listing, AuthenticatedUser principal) {
        if (!isOwnerOrAdmin(listing, principal)) {
            throw new ForbiddenException("You do not own this listing.");
        }
    }

    private GeoJsonPoint resolveCoordinates(
            Double latitude,
            Double longitude,
            String countryCode,
            String cityName,
            String localityName,
            String buildingName) {
        GeoJsonPoint explicit = toGeoJsonPoint(latitude, longitude);
        if (explicit != null || locationSearchService == null) {
            return explicit;
        }
        List<String> queries = new ArrayList<>();
        if (buildingName != null && !buildingName.isBlank()) {
            String bq =
                    localityName != null && !localityName.isBlank()
                            ? buildingName.trim() + ", " + localityName.trim() + ", " + cityName
                            : buildingName.trim() + ", " + cityName;
            queries.add(bq);
        }
        if (localityName != null && !localityName.isBlank()) {
            queries.add(localityName.trim() + ", " + cityName);
        }
        queries.add(cityName);

        for (String q : queries) {
            List<LocationSuggestionDto> suggestions =
                    locationSearchService.suggest(q, countryCode, 1);
            if (!suggestions.isEmpty()
                    && suggestions.get(0).latitude() != null
                    && suggestions.get(0).longitude() != null) {
                return new GeoJsonPoint(
                        suggestions.get(0).longitude(), suggestions.get(0).latitude());
            }
        }
        return null;
    }

    private GeoJsonPoint toGeoJsonPoint(Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            return null;
        }
        return new GeoJsonPoint(longitude, latitude);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
