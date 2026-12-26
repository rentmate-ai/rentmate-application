package com.rentmate.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.crypto.FieldEncryptionService;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.listing.ListingDtos.CreateListingRequest;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.UpdateListingRequest;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.BrokerageType;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingEnums.OccupancyType;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import com.rentmate.property.PropertyType;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListingServiceTest {

    private Map<String, ListingDocument> listingStore;
    private Map<String, PropertyDocument> propertyStore;
    private ListingService listingService;
    private AuthenticatedUser owner;
    private AuthenticatedUser otherUser;

    @BeforeEach
    void setUp() {
        listingStore = new ConcurrentHashMap<>();
        propertyStore = new ConcurrentHashMap<>();

        ListingRepository listingRepo = mock(ListingRepository.class);
        when(listingRepo.save(any()))
                .thenAnswer(
                        inv -> {
                            ListingDocument doc = inv.getArgument(0);
                            listingStore.put(doc.getId(), doc);
                            return doc;
                        });
        when(listingRepo.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(listingStore.get(inv.<String>getArgument(0))));

        PropertyRepository propertyRepo = mock(PropertyRepository.class);
        when(propertyRepo.save(any()))
                .thenAnswer(
                        inv -> {
                            PropertyDocument doc = inv.getArgument(0);
                            propertyStore.put(doc.getId(), doc);
                            return doc;
                        });
        when(propertyRepo.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(propertyStore.get(inv.<String>getArgument(0))));

        ListingStatusHistoryRepository historyRepo = mock(ListingStatusHistoryRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        UserDocument ownerDoc = new UserDocument();
        ownerDoc.setId("owner-1");
        ownerDoc.setDisplayName("Rohan");
        when(userRepo.findById("owner-1")).thenReturn(Optional.of(ownerDoc));

        listingService =
                new ListingService(
                        listingRepo,
                        propertyRepo,
                        historyRepo,
                        userRepo,
                        new FieldEncryptionService(""),
                        mock(S3MediaService.class),
                        mock(AuditService.class),
                        "IN",
                        "INR",
                        false);

        owner = new AuthenticatedUser("owner-1", "rohan@example.com", Set.of(UserRole.OWNER));
        otherUser = new AuthenticatedUser("other-2", "seeker@example.com", Set.of(UserRole.SEEKER));
    }

    @Test
    void lifecycleAndOwnershipAndPrivateFieldVisibility() {
        CreateListingRequest createReq =
                new CreateListingRequest(
                        ListingType.PRIVATE_ROOM,
                        PropertyType.APARTMENT,
                        "Spacious private room in Koramangala 4th Block",
                        "Sunny room with attached bathroom",
                        "IN",
                        "Karnataka",
                        "Bengaluru",
                        "Koramangala",
                        "560034",
                        "Near Sony World Signal, Koramangala",
                        "Flat 302, Green Terrace, 80 Feet Road",
                        "Green Terrace",
                        12.9352,
                        77.6245,
                        3,
                        new BigDecimal("3.0"),
                        new BigDecimal("1450"),
                        "SQ_FT",
                        1800000L,
                        "INR",
                        BillingPeriod.MONTHLY,
                        5000000L,
                        "INR",
                        BrokerageType.NO_BROKERAGE,
                        0L,
                        LocalDate.now().plusDays(7),
                        6,
                        11,
                        OccupancyType.SINGLE,
                        1,
                        1,
                        FurnishingStatus.FURNISHED,
                        "NO_PETS",
                        List.of("NO_SMOKING"),
                        List.of("WIFI", "ATTACHED_BATHROOM"),
                        Map.of("bhk", "3BHK"),
                        ContactVisibility.INQUIRY_ONLY);

        ListingDetailDto draft = listingService.createDraft(owner, createReq);
        assertThat(draft.status()).isEqualTo(ListingStatus.DRAFT);
        assertThat(draft.privateAddress()).isEqualTo("Flat 302, Green Terrace, 80 Feet Road");

        // Non-owner cannot view DRAFT or modify it
        assertThatThrownBy(() -> listingService.getListingDetail(draft.id(), otherUser))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                listingService.updateListing(
                                        draft.id(),
                                        otherUser,
                                        new UpdateListingRequest(
                                                null, null, "Hacked title", null, null, null, null, null, null, null,
                                                null, null, null, null, null, null, null, null, null, null, null, null,
                                                null, null, null, null, null, null, null, null, null, null, null, null,
                                                null, null, null)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> listingService.publish(draft.id(), otherUser))
                .isInstanceOf(ForbiddenException.class);

        // Owner publishes -> ACTIVE
        ListingDetailDto active = listingService.publish(draft.id(), owner);
        assertThat(active.status()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(active.publishedAt()).isNotNull();

        // Public / other user sees public fields, never privateAddress
        ListingDetailDto publicView = listingService.getListingDetail(draft.id(), null);
        assertThat(publicView.title()).isEqualTo("Spacious private room in Koramangala 4th Block");
        assertThat(publicView.privateAddress()).isNull();
        assertThat(publicView.buildingName()).isNull();

        // Pause -> Mark Rented -> Soft Delete
        assertThat(listingService.pause(draft.id(), owner).status()).isEqualTo(ListingStatus.PAUSED);
        assertThat(listingService.markRented(draft.id(), owner).status()).isEqualTo(ListingStatus.RENTED);
        listingService.softDelete(draft.id(), owner);
        assertThatThrownBy(() -> listingService.getListingDetail(draft.id(), owner))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsPastAvailableFromDateOnCreateAndUpdate() {
        LocalDate yesterday = LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(1);
        CreateListingRequest pastCreate =
                new CreateListingRequest(
                        ListingType.PRIVATE_ROOM,
                        PropertyType.APARTMENT,
                        "Private room in Indiranagar",
                        "Room available",
                        "IN",
                        "Karnataka",
                        "Bengaluru",
                        "Indiranagar",
                        "560038",
                        null,
                        null,
                        null,
                        null,
                        null,
                        2,
                        new BigDecimal("2.0"),
                        new BigDecimal("1100"),
                        "SQ_FT",
                        1500000L,
                        "INR",
                        BillingPeriod.MONTHLY,
                        3000000L,
                        "INR",
                        BrokerageType.NO_BROKERAGE,
                        0L,
                        yesterday,
                        null,
                        null,
                        OccupancyType.SINGLE,
                        1,
                        1,
                        FurnishingStatus.FURNISHED,
                        null,
                        List.of(),
                        List.of(),
                        Map.of(),
                        ContactVisibility.INQUIRY_ONLY);

        assertThatThrownBy(() -> listingService.createDraft(owner, pastCreate))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("past");

        CreateListingRequest validCreate =
                new CreateListingRequest(
                        ListingType.PRIVATE_ROOM,
                        PropertyType.APARTMENT,
                        "Private room in Indiranagar",
                        "Room available",
                        "IN",
                        "Karnataka",
                        "Bengaluru",
                        "Indiranagar",
                        "560038",
                        null,
                        null,
                        null,
                        null,
                        null,
                        2,
                        new BigDecimal("2.0"),
                        new BigDecimal("1100"),
                        "SQ_FT",
                        1500000L,
                        "INR",
                        BillingPeriod.MONTHLY,
                        3000000L,
                        "INR",
                        BrokerageType.NO_BROKERAGE,
                        0L,
                        LocalDate.now(ZoneId.of("Asia/Kolkata")),
                        null,
                        null,
                        OccupancyType.SINGLE,
                        1,
                        1,
                        FurnishingStatus.FURNISHED,
                        null,
                        List.of(),
                        List.of(),
                        Map.of(),
                        ContactVisibility.INQUIRY_ONLY);

        ListingDetailDto created = listingService.createDraft(owner, validCreate);
        assertThatThrownBy(
                        () ->
                                listingService.updateListing(
                                        created.id(),
                                        owner,
                                        new UpdateListingRequest(
                                                null, null, null, null, null, null, null, null, null, null,
                                                null, null, null, null, null, null, null, null, null, null, null, null,
                                                null, null, null, yesterday, null, null, null, null, null, null, null,
                                                null, null, null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("past");
    }
}
