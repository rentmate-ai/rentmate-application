package com.rentmate.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.admin.AdminControlDtos.BlockUserRequest;
import com.rentmate.audit.AuditEventRepository;
import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.auth.RefreshSessionDocument;
import com.rentmate.auth.RefreshSessionRepository;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ForbiddenException;
import com.rentmate.ingestion.SourceProviderRepository;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.listing.S3MediaService;
import com.rentmate.moderation.ReportRepository;
import com.rentmate.review.ListingReviewDocument;
import com.rentmate.review.ListingReviewRepository;
import com.rentmate.review.ReviewDtos.CreateReviewRequest;
import com.rentmate.review.ReviewDtos.ListingReviewsResponse;
import com.rentmate.review.ReviewService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdminAndReviewTest {

    private UserRepository userRepository;
    private ListingRepository listingRepository;
    private ReportRepository reportRepository;
    private ListingReviewRepository reviewRepository;
    private SourceProviderRepository sourceProviderRepository;
    private RefreshSessionRepository refreshSessionRepository;
    private AuditEventRepository auditEventRepository;
    private ListingService listingService;
    private S3MediaService s3MediaService;
    private AuditService auditService;

    private ReviewService reviewService;
    private AdminControlService adminControlService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        listingRepository = mock(ListingRepository.class);
        reportRepository = mock(ReportRepository.class);
        reviewRepository = mock(ListingReviewRepository.class);
        sourceProviderRepository = mock(SourceProviderRepository.class);
        refreshSessionRepository = mock(RefreshSessionRepository.class);
        auditEventRepository = mock(AuditEventRepository.class);
        listingService = mock(ListingService.class);
        s3MediaService = mock(S3MediaService.class);
        auditService = mock(AuditService.class);

        reviewService = new ReviewService(reviewRepository, listingService, userRepository, auditService);
        adminControlService =
                new AdminControlService(
                        userRepository,
                        listingRepository,
                        reportRepository,
                        reviewRepository,
                        sourceProviderRepository,
                        refreshSessionRepository,
                        auditEventRepository,
                        listingService,
                        s3MediaService,
                        auditService);
    }

    @Test
    void reviewCreationComputesAverageAndEnforcesDeleteOwnership() {
        ListingDocument listing = new ListingDocument();
        listing.setId("listing-1");
        when(listingService.loadNonDeletedListing("listing-1")).thenReturn(listing);

        UserDocument author = new UserDocument();
        author.setId("user-1");
        author.setDisplayName("Ananya");
        when(userRepository.findById("user-1")).thenReturn(Optional.of(author));
        when(reviewRepository.save(any(ListingReviewDocument.class))).thenAnswer(i -> i.getArgument(0));

        AuthenticatedUser member = new AuthenticatedUser("user-1", "a@example.com", Set.of(UserRole.SEEKER));
        var created = reviewService.createForListing("listing-1", member, new CreateReviewRequest(5, "Very clean society!"));
        assertEquals("Ananya", created.authorDisplayName());
        assertEquals(5, created.rating());

        ListingReviewDocument savedDoc = new ListingReviewDocument();
        savedDoc.setId(created.id());
        savedDoc.setListingId("listing-1");
        savedDoc.setAuthorUserId("user-1");
        savedDoc.setAuthorDisplayName("Ananya");
        savedDoc.setRating(5);
        savedDoc.setComment("Very clean society!");
        savedDoc.setStatus(ReviewService.STATUS_VISIBLE);
        savedDoc.setCreatedAt(Instant.now());

        ListingReviewDocument commentOnly = new ListingReviewDocument();
        commentOnly.setId("rev-2");
        commentOnly.setListingId("listing-1");
        commentOnly.setAuthorUserId("user-2");
        commentOnly.setAuthorDisplayName("Ravi");
        commentOnly.setRating(null);
        commentOnly.setComment("Is two-wheeler parking included?");
        commentOnly.setStatus(ReviewService.STATUS_VISIBLE);
        commentOnly.setCreatedAt(Instant.now());

        when(reviewRepository.findByListingIdAndStatusOrderByCreatedAtDesc("listing-1", ReviewService.STATUS_VISIBLE))
                .thenReturn(List.of(savedDoc, commentOnly));

        ListingReviewsResponse summary = reviewService.listForListing("listing-1");
        assertEquals(5.0, summary.averageRating());
        assertEquals(1, summary.totalReviews());
        assertEquals(2, summary.totalComments());

        when(reviewRepository.findById("rev-2")).thenReturn(Optional.of(commentOnly));
        assertThrows(ForbiddenException.class, () -> reviewService.deleteReview("rev-2", member));

        AuthenticatedUser admin = new AuthenticatedUser("admin-1", "admin@example.com", Set.of(UserRole.ADMIN));
        reviewService.deleteReview("rev-2", admin);
        assertEquals(ReviewService.STATUS_HIDDEN, commentOnly.getStatus());
    }

    @Test
    void adminCannotBlockSelfAndBlockingUserRevokesSessionsAndListings() {
        AuthenticatedUser admin = new AuthenticatedUser("admin-1", "admin@example.com", Set.of(UserRole.ADMIN));

        assertThrows(
                BadRequestException.class,
                () -> adminControlService.blockUser("admin-1", admin, new BlockUserRequest("self", true)));

        UserDocument target = new UserDocument();
        target.setId("user-9");
        target.setEmail("spam@example.com");
        target.setDisplayName("Spammer");
        target.setStatus(UserStatus.ACTIVE);
        target.setRoles(Set.of(UserRole.SEEKER));
        target.setCreatedAt(Instant.now());

        ListingDocument userListing = new ListingDocument();
        userListing.setId("post-9");
        userListing.setOwnerUserId("user-9");
        userListing.setStatus(ListingStatus.ACTIVE);
        userListing.setModerationStatus(ModerationStatus.APPROVED);
        userListing.setCreatedAt(Instant.now());
        userListing.setUpdatedAt(Instant.now());

        RefreshSessionDocument session =
                new RefreshSessionDocument(
                        "sess-1",
                        "user-9",
                        "hash",
                        Instant.now().plusSeconds(3600),
                        null,
                        "Chrome",
                        Instant.now());

        when(userRepository.findById("user-9")).thenReturn(Optional.of(target));
        when(userRepository.findAll()).thenReturn(List.of(target));
        when(listingRepository.findAll()).thenReturn(List.of(userListing));
        when(reportRepository.findAll()).thenReturn(List.of());
        when(refreshSessionRepository.findByUserIdAndRevokedAtIsNull("user-9"))
                .thenReturn(List.of(session));
        when(listingRepository.findByOwnerUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc("user-9"))
                .thenReturn(List.of(userListing));

        var result =
                adminControlService.blockUser(
                        "user-9", admin, new BlockUserRequest("Fake broker spam", true));

        assertEquals(UserStatus.SUSPENDED, target.getStatus());
        assertEquals("Fake broker spam", target.getBlockedReason());
        assertEquals(ListingStatus.REJECTED, userListing.getStatus());
        assertEquals(ModerationStatus.REJECTED, userListing.getModerationStatus());
        verify(refreshSessionRepository).save(any(RefreshSessionDocument.class));
        assertEquals(UserStatus.SUSPENDED, result.status());

        var restored = adminControlService.unblockUser("user-9", admin);
        assertEquals(UserStatus.ACTIVE, restored.status());
        assertNull(target.getBlockedReason());
    }

    @Test
    void adminCanBlockAndUnblockAnyListing() {
        AuthenticatedUser admin = new AuthenticatedUser("admin-1", "admin@example.com", Set.of(UserRole.ADMIN));
        ListingDocument listing = new ListingDocument();
        listing.setId("post-22");
        listing.setTitle("Suspicious 2BHK");
        listing.setStatus(ListingStatus.ACTIVE);
        listing.setModerationStatus(ModerationStatus.APPROVED);
        listing.setRentMinor(2500000L);
        listing.setCurrency("INR");
        listing.setCreatedAt(Instant.now());
        listing.setUpdatedAt(Instant.now());

        when(listingService.loadNonDeletedListing("post-22")).thenReturn(listing);
        when(listingRepository.findAll()).thenReturn(List.of(listing));
        when(userRepository.findAll()).thenReturn(List.of());
        when(reportRepository.findAll()).thenReturn(List.of());
        when(reviewRepository.findAll()).thenReturn(List.of());

        var blocked = adminControlService.blockListing("post-22", admin, "Policy violation");
        assertEquals(ListingStatus.REJECTED, blocked.status());
        assertEquals(ModerationStatus.REJECTED, blocked.moderationStatus());

        var unblocked = adminControlService.unblockListing("post-22", admin, "Verified");
        assertEquals(ListingStatus.ACTIVE, unblocked.status());
        assertEquals(ModerationStatus.APPROVED, unblocked.moderationStatus());
    }
}
