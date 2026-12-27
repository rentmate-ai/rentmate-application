package com.rentmate.admin;

import com.rentmate.admin.AdminControlDtos.AdminListingDetailDto;
import com.rentmate.admin.AdminControlDtos.AdminOverviewDto;
import com.rentmate.admin.AdminControlDtos.AdminReviewDetailDto;
import com.rentmate.admin.AdminControlDtos.AdminUserDetailDto;
import com.rentmate.admin.AdminControlDtos.BlockUserRequest;
import com.rentmate.analytics.AnalyticsDtos.QuickVisitorSummary;
import com.rentmate.analytics.AnalyticsService;
import com.rentmate.audit.AuditEventDocument;
import com.rentmate.audit.AuditEventRepository;
import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.auth.RefreshSessionDocument;
import com.rentmate.auth.RefreshSessionRepository;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.ingestion.SourceProviderRepository;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.listing.S3MediaService;
import com.rentmate.moderation.ReportDocument;
import com.rentmate.moderation.ReportRepository;
import com.rentmate.moderation.ReportStatus;
import com.rentmate.review.ListingReviewDocument;
import com.rentmate.review.ListingReviewRepository;
import com.rentmate.review.ReviewService;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import com.rentmate.user.UserRole;
import com.rentmate.user.UserStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

@Service
public class AdminControlService {

    private final UserRepository userRepository;
    private final ListingRepository listingRepository;
    private final ReportRepository reportRepository;
    private final ListingReviewRepository reviewRepository;
    private final SourceProviderRepository sourceProviderRepository;
    private final RefreshSessionRepository refreshSessionRepository;
    private final AuditEventRepository auditEventRepository;
    private final ListingService listingService;
    private final S3MediaService s3MediaService;
    private final AuditService auditService;
    private AnalyticsService analyticsService;

    @Autowired(required = false)
    public void setAnalyticsService(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    public AdminControlService(
            UserRepository userRepository,
            ListingRepository listingRepository,
            ReportRepository reportRepository,
            ListingReviewRepository reviewRepository,
            SourceProviderRepository sourceProviderRepository,
            RefreshSessionRepository refreshSessionRepository,
            AuditEventRepository auditEventRepository,
            ListingService listingService,
            S3MediaService s3MediaService,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.listingRepository = listingRepository;
        this.reportRepository = reportRepository;
        this.reviewRepository = reviewRepository;
        this.sourceProviderRepository = sourceProviderRepository;
        this.refreshSessionRepository = refreshSessionRepository;
        this.auditEventRepository = auditEventRepository;
        this.listingService = listingService;
        this.s3MediaService = s3MediaService;
        this.auditService = auditService;
    }

    public AdminOverviewDto getOverview() {
        List<UserDocument> users = userRepository.findAll();
        List<ListingDocument> listings = listingRepository.findAll();

        long blockedUsers = users.stream().filter(u -> u.getStatus() == UserStatus.SUSPENDED).count();
        long activeUsers =
                users.stream()
                        .filter(
                                u ->
                                        u.getStatus() != UserStatus.SUSPENDED
                                                && u.getStatus() != UserStatus.DELETED)
                        .count();

        long nonDeletedListings = listings.stream().filter(l -> l.getDeletedAt() == null).count();
        long activeListings =
                listings.stream()
                        .filter(l -> l.getDeletedAt() == null && l.getStatus() == ListingStatus.ACTIVE)
                        .count();
        long blockedListings =
                listings.stream()
                        .filter(l -> l.getStatus() == ListingStatus.REJECTED || l.getStatus() == ListingStatus.REMOVED)
                        .count();
        long pendingListings =
                listings.stream()
                        .filter(
                                l ->
                                        l.getDeletedAt() == null
                                                && l.getStatus() == ListingStatus.PENDING_REVIEW)
                        .count();
        long openReports = reportRepository.countByStatus(ReportStatus.OPEN);
        long visibleReviews =
                reviewRepository.findAll().stream()
                        .filter(r -> ReviewService.STATUS_VISIBLE.equals(r.getStatus()))
                        .count();
        long sources = sourceProviderRepository.count();
        QuickVisitorSummary visitorSummary =
                analyticsService != null
                        ? analyticsService.getQuickVisitorSummary()
                        : new QuickVisitorSummary(0L, 0L);

        return new AdminOverviewDto(
                users.size(),
                activeUsers,
                blockedUsers,
                nonDeletedListings,
                activeListings,
                blockedListings,
                pendingListings,
                openReports,
                visibleReviews,
                sources,
                visitorSummary.todayUniqueVisitors(),
                visitorSummary.totalPageViews());
    }

    public List<AdminUserDetailDto> listUsers(String q, UserStatus status, UserRole role) {
        List<UserDocument> users = userRepository.findAll();
        List<ListingDocument> listings = listingRepository.findAll();
        List<ReportDocument> reports = reportRepository.findAll();

        Map<String, Long> totalByUser = new HashMap<>();
        Map<String, Long> activeByUser = new HashMap<>();
        for (ListingDocument l : listings) {
            if (l.getOwnerUserId() == null || l.getDeletedAt() != null) continue;
            totalByUser.merge(l.getOwnerUserId(), 1L, Long::sum);
            if (l.getStatus() == ListingStatus.ACTIVE) {
                activeByUser.merge(l.getOwnerUserId(), 1L, Long::sum);
            }
        }
        Map<String, Long> reportsByUser = new HashMap<>();
        for (ReportDocument r : reports) {
            if (r.getReportedUserId() != null) {
                reportsByUser.merge(r.getReportedUserId(), 1L, Long::sum);
            }
        }

        String needle = q != null ? q.trim().toLowerCase(Locale.ROOT) : "";
        return users.stream()
                .filter(u -> status == null || u.getStatus() == status)
                .filter(u -> role == null || (u.getRoles() != null && u.getRoles().contains(role)))
                .filter(
                        u ->
                                needle.isEmpty()
                                        || contains(u.getEmail(), needle)
                                        || contains(u.getDisplayName(), needle)
                                        || contains(u.getCity(), needle)
                                        || contains(u.getId(), needle))
                .sorted(
                        Comparator.comparing(
                                        UserDocument::getCreatedAt,
                                        Comparator.nullsLast(Comparator.naturalOrder()))
                                .reversed())
                .map(
                        u ->
                                new AdminUserDetailDto(
                                        u.getId(),
                                        u.getEmail(),
                                        u.getDisplayName(),
                                        u.getPhoneE164(),
                                        u.getStatus(),
                                        u.getRoles(),
                                        u.getCountryCode(),
                                        u.getCity(),
                                        u.getEmailVerifiedAt() != null,
                                        u.getLastLoginAt(),
                                        u.getCreatedAt(),
                                        u.getBlockedReason(),
                                        u.getBlockedAt(),
                                        u.getBlockedBy(),
                                        totalByUser.getOrDefault(u.getId(), 0L),
                                        activeByUser.getOrDefault(u.getId(), 0L),
                                        reportsByUser.getOrDefault(u.getId(), 0L)))
                .toList();
    }

    public AdminUserDetailDto blockUser(
            String userId, AuthenticatedUser admin, BlockUserRequest req) {
        if (admin.userId().equals(userId)) {
            throw new BadRequestException("CANNOT_BLOCK_SELF", "You cannot block your own admin account.");
        }
        UserDocument user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Instant now = Instant.now();
        String reason =
                req != null && req.reason() != null && !req.reason().isBlank()
                        ? req.reason().trim()
                        : "Blocked by administrator";
        user.setStatus(UserStatus.SUSPENDED);
        user.setBlockedReason(reason);
        user.setBlockedAt(now);
        user.setBlockedBy(admin.userId());
        user.setUpdatedAt(now);
        userRepository.save(user);

        // Immediately revoke all active refresh sessions
        List<RefreshSessionDocument> activeSessions =
                refreshSessionRepository.findByUserIdAndRevokedAtIsNull(userId);
        for (RefreshSessionDocument s : activeSessions) {
            refreshSessionRepository.save(
                    new RefreshSessionDocument(
                            s.id(),
                            s.userId(),
                            s.tokenHash(),
                            s.expiresAt(),
                            now,
                            s.deviceLabel(),
                            s.createdAt()));
        }

        if (req == null || req.blockListings()) {
            List<ListingDocument> userListings =
                    listingRepository.findByOwnerUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(userId);
            for (ListingDocument l : userListings) {
                if (l.getStatus() != ListingStatus.REJECTED && l.getStatus() != ListingStatus.REMOVED) {
                    ListingStatus prev = l.getStatus();
                    l.setStatus(ListingStatus.REJECTED);
                    l.setModerationStatus(ModerationStatus.REJECTED);
                    l.setUpdatedAt(now);
                    listingRepository.save(l);
                    listingService.recordStatusChange(
                            l.getId(), prev, ListingStatus.REJECTED, admin.userId(), "Owner blocked: " + reason);
                }
            }
        }

        auditService.record(
                admin.userId(),
                "ADMIN_USER_BLOCKED",
                "USER",
                userId,
                Map.of("reason", reason, "blockListings", req == null || req.blockListings()));

        return listUsers(user.getId(), null, null).stream().findFirst().orElseThrow();
    }

    public AdminUserDetailDto unblockUser(String userId, AuthenticatedUser admin) {
        UserDocument user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User not found."));

        Instant now = Instant.now();
        user.setStatus(UserStatus.ACTIVE);
        user.setBlockedReason(null);
        user.setBlockedAt(null);
        user.setBlockedBy(null);
        user.setUpdatedAt(now);
        userRepository.save(user);

        auditService.record(admin.userId(), "ADMIN_USER_UNBLOCKED", "USER", userId, Map.of());
        return listUsers(user.getId(), null, null).stream().findFirst().orElseThrow();
    }

    public AdminUserDetailDto updateUserRoles(
            String userId, AuthenticatedUser admin, Set<UserRole> newRoles) {
        UserDocument user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (admin.userId().equals(userId) && !newRoles.contains(UserRole.ADMIN)) {
            throw new BadRequestException(
                    "CANNOT_REMOVE_OWN_ADMIN", "You cannot remove your own ADMIN role.");
        }
        user.setRoles(new HashSet<>(newRoles));
        user.setUpdatedAt(Instant.now());
        userRepository.save(user);

        auditService.record(
                admin.userId(),
                "ADMIN_USER_ROLES_UPDATED",
                "USER",
                userId,
                Map.of("roles", newRoles.stream().map(Enum::name).collect(Collectors.toSet())));
        return listUsers(user.getId(), null, null).stream().findFirst().orElseThrow();
    }

    public List<AdminListingDetailDto> listAllListings(String q, ListingStatus status) {
        List<ListingDocument> listings = listingRepository.findAll();
        Map<String, UserDocument> usersById =
                userRepository.findAll().stream()
                        .collect(Collectors.toMap(UserDocument::getId, u -> u, (a, b) -> a));

        Map<String, Long> reportsByListing = new HashMap<>();
        for (ReportDocument r : reportRepository.findAll()) {
            if (r.getListingId() != null) {
                reportsByListing.merge(r.getListingId(), 1L, Long::sum);
            }
        }
        Map<String, Long> reviewsByListing = new HashMap<>();
        for (ListingReviewDocument rev : reviewRepository.findAll()) {
            if (ReviewService.STATUS_VISIBLE.equals(rev.getStatus())) {
                reviewsByListing.merge(rev.getListingId(), 1L, Long::sum);
            }
        }

        String needle = q != null ? q.trim().toLowerCase(Locale.ROOT) : "";
        return listings.stream()
                .filter(l -> status == ListingStatus.REMOVED || l.getDeletedAt() == null)
                .filter(l -> status == null || l.getStatus() == status)
                .filter(
                        l -> {
                            if (needle.isEmpty()) return true;
                            UserDocument owner =
                                    l.getOwnerUserId() != null ? usersById.get(l.getOwnerUserId()) : null;
                            String city =
                                    l.getLocationSnapshot() != null
                                            ? l.getLocationSnapshot().cityName()
                                            : null;
                            String loc =
                                    l.getLocationSnapshot() != null
                                            ? l.getLocationSnapshot().localityName()
                                            : null;
                            return contains(l.getTitle(), needle)
                                    || contains(l.getId(), needle)
                                    || contains(city, needle)
                                    || contains(loc, needle)
                                    || (owner != null
                                            && (contains(owner.getEmail(), needle)
                                                    || contains(owner.getDisplayName(), needle)));
                        })
                .sorted(
                        Comparator.comparing(
                                        ListingDocument::getUpdatedAt,
                                        Comparator.nullsLast(Comparator.naturalOrder()))
                                .reversed())
                .map(
                        l -> {
                            UserDocument owner =
                                    l.getOwnerUserId() != null ? usersById.get(l.getOwnerUserId()) : null;
                            String city =
                                    l.getLocationSnapshot() != null
                                            ? l.getLocationSnapshot().cityName()
                                            : null;
                            String loc =
                                    l.getLocationSnapshot() != null
                                            ? l.getLocationSnapshot().localityName()
                                            : null;
                            String primaryImg =
                                    l.getImages() != null && !l.getImages().isEmpty()
                                            ? s3MediaService.publicUrl(l.getImages().get(0).objectKey())
                                            : null;
                            return new AdminListingDetailDto(
                                    l.getId(),
                                    l.getTitle(),
                                    l.getListingType(),
                                    l.getStatus(),
                                    l.getModerationStatus(),
                                    l.getSourceType(),
                                    l.getRentMinor(),
                                    l.getCurrency(),
                                    city,
                                    loc,
                                    l.getOwnerUserId(),
                                    owner != null ? owner.getDisplayName() : null,
                                    owner != null ? owner.getEmail() : null,
                                    owner != null ? owner.getStatus() : null,
                                    reportsByListing.getOrDefault(l.getId(), 0L),
                                    reviewsByListing.getOrDefault(l.getId(), 0L),
                                    l.getPublishedAt(),
                                    l.getCreatedAt(),
                                    l.getUpdatedAt(),
                                    primaryImg);
                        })
                .toList();
    }

    public AdminListingDetailDto blockListing(
            String listingId, AuthenticatedUser admin, String reason) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        String note =
                reason != null && !reason.isBlank() ? reason.trim() : "Blocked by administrator";

        listing.setStatus(ListingStatus.REJECTED);
        listing.setModerationStatus(ModerationStatus.REJECTED);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        listingService.recordStatusChange(
                listingId, oldStatus, ListingStatus.REJECTED, admin.userId(), note);
        auditService.record(
                admin.userId(),
                "ADMIN_LISTING_BLOCKED",
                "LISTING",
                listingId,
                Map.of("reason", note));
        return listAllListings(listingId, null).stream().findFirst().orElseThrow();
    }

    public AdminListingDetailDto unblockListing(
            String listingId, AuthenticatedUser admin, String reason) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        String note =
                reason != null && !reason.isBlank() ? reason.trim() : "Restored by administrator";

        listing.setStatus(ListingStatus.ACTIVE);
        listing.setModerationStatus(ModerationStatus.APPROVED);
        if (listing.getPublishedAt() == null) {
            listing.setPublishedAt(now);
        }
        listing.setLastConfirmedAt(now);
        listing.setExpiresAt(now.plus(30, ChronoUnit.DAYS));
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        listingService.recordStatusChange(
                listingId, oldStatus, ListingStatus.ACTIVE, admin.userId(), note);
        auditService.record(
                admin.userId(),
                "ADMIN_LISTING_UNBLOCKED",
                "LISTING",
                listingId,
                Map.of("reason", note));
        return listAllListings(listingId, null).stream().findFirst().orElseThrow();
    }

    public void deleteListing(String listingId, AuthenticatedUser admin, String reason) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        listing.setStatus(ListingStatus.REMOVED);
        listing.setDeletedAt(now);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        String note =
                reason != null && !reason.isBlank() ? reason.trim() : "Removed by administrator";
        listingService.recordStatusChange(
                listingId, oldStatus, ListingStatus.REMOVED, admin.userId(), note);
        auditService.record(
                admin.userId(),
                "ADMIN_LISTING_DELETED",
                "LISTING",
                listingId,
                Map.of("reason", note));
    }

    public List<AdminReviewDetailDto> listReviews() {
        Map<String, String> titleByListingId =
                listingRepository.findAll().stream()
                        .collect(Collectors.toMap(ListingDocument::getId, ListingDocument::getTitle, (a, b) -> a));

        return reviewRepository
                .findAllByOrderByCreatedAtDesc(PageRequest.of(0, 100))
                .stream()
                .map(
                        r ->
                                new AdminReviewDetailDto(
                                        r.getId(),
                                        r.getListingId(),
                                        titleByListingId.getOrDefault(r.getListingId(), "Listing"),
                                        r.getAuthorUserId(),
                                        r.getAuthorDisplayName(),
                                        r.getRating(),
                                        r.getComment(),
                                        r.getStatus(),
                                        r.getCreatedAt()))
                .toList();
    }

    public List<AuditEventDocument> listAuditLogs() {
        return auditEventRepository
                .findAll(PageRequest.of(0, 60, Sort.by(Sort.Direction.DESC, "createdAt")))
                .getContent();
    }

    private static boolean contains(String field, String needle) {
        return field != null && field.toLowerCase(Locale.ROOT).contains(needle);
    }
}
