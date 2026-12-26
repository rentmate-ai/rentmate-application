package com.rentmate.moderation;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.moderation.ModerationDtos.CreateReportRequest;
import com.rentmate.moderation.ModerationDtos.ReportDto;
import com.rentmate.moderation.ModerationDtos.ResolveReportRequest;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
public class ModerationService {

    private final ReportRepository reportRepository;
    private final ListingRepository listingRepository;
    private final PropertyRepository propertyRepository;
    private final ListingService listingService;
    private final AuditService auditService;

    public ModerationService(
            ReportRepository reportRepository,
            ListingRepository listingRepository,
            PropertyRepository propertyRepository,
            ListingService listingService,
            AuditService auditService) {
        this.reportRepository = reportRepository;
        this.listingRepository = listingRepository;
        this.propertyRepository = propertyRepository;
        this.listingService = listingService;
        this.auditService = auditService;
    }

    public ReportDto createReport(AuthenticatedUser principal, CreateReportRequest req) {
        if ((req.listingId() == null || req.listingId().isBlank())
                && (req.reportedUserId() == null || req.reportedUserId().isBlank())) {
            throw new BadRequestException(
                    "MISSING_REPORT_TARGET", "Either listingId or reportedUserId is required.");
        }
        if (req.listingId() != null && !req.listingId().isBlank()) {
            listingService.loadNonDeletedListing(req.listingId());
        }

        ReportDocument report = new ReportDocument();
        report.setId(UUID.randomUUID().toString());
        report.setReporterUserId(principal.userId());
        report.setListingId(req.listingId());
        report.setReportedUserId(req.reportedUserId());
        report.setReason(req.reason());
        report.setDescription(req.description());
        report.setStatus(ReportStatus.OPEN);
        report.setCreatedAt(Instant.now());
        reportRepository.save(report);

        auditService.record(
                principal.userId(),
                "REPORT_CREATED",
                "REPORT",
                report.getId(),
                Map.of("reason", req.reason().name()));
        return toDto(report);
    }

    public List<ListingSummaryDto> getReviewQueue() {
        return listingRepository
                .findByStatusAndDeletedAtIsNullOrderByUpdatedAtDesc(
                        ListingStatus.PENDING_REVIEW, PageRequest.of(0, 50))
                .stream()
                .map(listingService::toSummaryDto)
                .toList();
    }

    public ListingDetailDto approveListing(
            String listingId, AuthenticatedUser admin, String reason) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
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
                listingId,
                oldStatus,
                ListingStatus.ACTIVE,
                admin.userId(),
                reason != null ? reason : "Approved by moderator");
        auditService.record(admin.userId(), "ADMIN_LISTING_APPROVED", "LISTING", listingId, Map.of());
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return listingService.toDetailDto(listing, property, true);
    }

    public ListingDetailDto rejectListing(
            String listingId, AuthenticatedUser admin, String reason) {
        ListingDocument listing = listingService.loadNonDeletedListing(listingId);
        Instant now = Instant.now();
        ListingStatus oldStatus = listing.getStatus();
        listing.setStatus(ListingStatus.REJECTED);
        listing.setModerationStatus(ModerationStatus.REJECTED);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        listingService.recordStatusChange(
                listingId,
                oldStatus,
                ListingStatus.REJECTED,
                admin.userId(),
                reason != null ? reason : "Rejected by moderator");
        auditService.record(admin.userId(), "ADMIN_LISTING_REJECTED", "LISTING", listingId, Map.of());
        PropertyDocument property = propertyRepository.findById(listing.getPropertyId()).orElseThrow();
        return listingService.toDetailDto(listing, property, true);
    }

    public List<ReportDto> listReports(ReportStatus status) {
        ReportStatus target = status != null ? status : ReportStatus.OPEN;
        return reportRepository.findByStatusOrderByCreatedAtDesc(target).stream()
                .map(this::toDto)
                .toList();
    }

    public ReportDto resolveReport(
            String reportId, AuthenticatedUser admin, ResolveReportRequest req) {
        if (req.status() == ReportStatus.OPEN) {
            throw new BadRequestException("INVALID_STATUS", "Resolution status must not be OPEN.");
        }
        ReportDocument report =
                reportRepository
                        .findById(reportId)
                        .orElseThrow(() -> new ResourceNotFoundException("Report not found."));
        report.setStatus(req.status());
        report.setResolutionNote(req.resolutionNote());
        report.setResolvedBy(admin.userId());
        report.setResolvedAt(Instant.now());
        reportRepository.save(report);

        auditService.record(
                admin.userId(),
                "ADMIN_REPORT_RESOLVED",
                "REPORT",
                reportId,
                Map.of("status", req.status().name()));
        return toDto(report);
    }

    private ReportDto toDto(ReportDocument report) {
        return new ReportDto(
                report.getId(),
                report.getReporterUserId(),
                report.getListingId(),
                report.getReportedUserId(),
                report.getReason(),
                report.getDescription(),
                report.getStatus(),
                report.getResolutionNote(),
                report.getResolvedBy(),
                report.getCreatedAt(),
                report.getResolvedAt());
    }
}
