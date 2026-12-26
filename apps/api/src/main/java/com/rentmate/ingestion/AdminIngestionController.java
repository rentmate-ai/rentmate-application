package com.rentmate.ingestion;

import com.rentmate.audit.AuditService;
import com.rentmate.auth.AuthenticatedUser;
import com.rentmate.common.api.ApiResponse;
import com.rentmate.common.api.RequestIdFilter;
import com.rentmate.common.exception.ConflictException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.moderation.ReportRepository;
import com.rentmate.moderation.ReportStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'DATA_OPS')")
public class AdminIngestionController {

    public record CreateSourceRequest(
            @NotBlank String providerCode,
            @NotBlank String displayName,
            @NotBlank String providerType,
            SourceType targetSourceType,
            String feedUrl,
            String termsUrl,
            @Min(60) Integer minimumIntervalSeconds,
            Double autoPublishConfidenceThreshold,
            Boolean enabled) {}

    public record UpdateSourceRequest(
            String displayName,
            String providerType,
            Boolean enabled,
            String feedUrl,
            String termsUrl,
            @Min(60) Integer minimumIntervalSeconds,
            Double autoPublishConfidenceThreshold) {}

    public record ImportFromTextRequest(
            @NotBlank String rawText,
            String sourceUrl,
            String sourceName,
            Boolean autoPublish) {}

    public record TriggerRunRequest(List<SourceRecord> sandboxRecords) {}

    public record SourceView(
            SourceProviderDocument provider, SourceConnectionDocument connection) {}

    private final SourceProviderRepository providerRepository;
    private final SourceConnectionRepository connectionRepository;
    private final IngestionRunRepository runRepository;
    private final IngestionOrchestratorService orchestratorService;
    private final ExternalUrlGuard urlGuard;
    private final MongoTemplate mongoTemplate;
    private final ReportRepository reportRepository;
    private final ListingRepository listingRepository;
    private final AuditService auditService;
    private ExternalWebLlmService externalWebLlmService;

    @Autowired(required = false)
    public void setExternalWebLlmService(ExternalWebLlmService externalWebLlmService) {
        this.externalWebLlmService = externalWebLlmService;
    }

    public AdminIngestionController(
            SourceProviderRepository providerRepository,
            SourceConnectionRepository connectionRepository,
            IngestionRunRepository runRepository,
            IngestionOrchestratorService orchestratorService,
            ExternalUrlGuard urlGuard,
            MongoTemplate mongoTemplate,
            ReportRepository reportRepository,
            ListingRepository listingRepository,
            AuditService auditService) {
        this.providerRepository = providerRepository;
        this.connectionRepository = connectionRepository;
        this.runRepository = runRepository;
        this.orchestratorService = orchestratorService;
        this.urlGuard = urlGuard;
        this.mongoTemplate = mongoTemplate;
        this.reportRepository = reportRepository;
        this.listingRepository = listingRepository;
        this.auditService = auditService;
    }

    @GetMapping("/sources")
    public ApiResponse<List<SourceView>> listSources(HttpServletRequest request) {
        List<SourceView> views =
                providerRepository.findAll().stream()
                        .map(
                                p ->
                                        new SourceView(
                                                p,
                                                connectionRepository
                                                        .findByProviderId(p.getId())
                                                        .orElse(null)))
                        .toList();
        return ApiResponse.ok(views, requestId(request));
    }

    @PostMapping("/sources")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SourceProviderDocument> createSource(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody CreateSourceRequest req,
            HttpServletRequest request) {
        if (providerRepository.findByProviderCode(req.providerCode().trim()).isPresent()) {
            throw new ConflictException("PROVIDER_EXISTS", "Provider code already registered.");
        }
        if (req.feedUrl() != null && !req.feedUrl().isBlank()) {
            urlGuard.validateSafeUrl(req.feedUrl());
        }
        Instant now = Instant.now();
        SourceProviderDocument doc = new SourceProviderDocument();
        doc.setId(UUID.randomUUID().toString());
        doc.setProviderCode(req.providerCode().trim());
        doc.setDisplayName(req.displayName().trim());
        doc.setProviderType(req.providerType().trim());
        doc.setTargetSourceType(
                req.targetSourceType() != null ? req.targetSourceType() : SourceType.PARTNER_FEED);
        doc.setFeedUrl(req.feedUrl());
        doc.setTermsUrl(req.termsUrl());
        doc.setEnabled(Boolean.TRUE.equals(req.enabled()));
        doc.setOwnerAdminUserId(actor.userId());
        doc.setAiExtractionEnabled(doc.getProviderType().toUpperCase().contains("LLM"));
        doc.setMinimumIntervalSeconds(
                req.minimumIntervalSeconds() != null ? req.minimumIntervalSeconds() : 3600);
        doc.setNextRunAt(doc.isEnabled() ? now : null);
        doc.setAutoPublishConfidenceThreshold(
                req.autoPublishConfidenceThreshold() != null
                        ? req.autoPublishConfidenceThreshold()
                        : 0.7);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        providerRepository.save(doc);

        auditService.record(
                actor.userId(),
                "SOURCE_PROVIDER_CREATED",
                "SOURCE_PROVIDER",
                doc.getId(),
                Map.of("providerCode", doc.getProviderCode()));
        return ApiResponse.ok(doc, requestId(request));
    }

    @PatchMapping("/sources/{id}")
    public ApiResponse<SourceProviderDocument> updateSource(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody UpdateSourceRequest req,
            HttpServletRequest request) {
        SourceProviderDocument doc =
                providerRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Source provider not found."));
        if (req.displayName() != null && !req.displayName().isBlank()) {
            doc.setDisplayName(req.displayName().trim());
        }
        if (req.providerType() != null && !req.providerType().isBlank()) {
            doc.setProviderType(req.providerType().trim());
            doc.setAiExtractionEnabled(doc.getProviderType().toUpperCase().contains("LLM"));
        }
        if (req.feedUrl() != null && !req.feedUrl().isBlank()) {
            urlGuard.validateSafeUrl(req.feedUrl());
            doc.setFeedUrl(req.feedUrl().trim());
        }
        if (req.termsUrl() != null) doc.setTermsUrl(req.termsUrl());
        if (req.enabled() != null) {
            doc.setEnabled(req.enabled());
            if (req.enabled() && doc.getNextRunAt() == null) {
                doc.setNextRunAt(Instant.now());
            }
        }
        if (req.minimumIntervalSeconds() != null) {
            doc.setMinimumIntervalSeconds(req.minimumIntervalSeconds());
        }
        if (req.autoPublishConfidenceThreshold() != null) {
            doc.setAutoPublishConfidenceThreshold(req.autoPublishConfidenceThreshold());
        }
        if (doc.getOwnerAdminUserId() == null) {
            doc.setOwnerAdminUserId(actor.userId());
        }
        doc.setUpdatedAt(Instant.now());
        providerRepository.save(doc);

        auditService.record(
                actor.userId(),
                "SOURCE_PROVIDER_UPDATED",
                "SOURCE_PROVIDER",
                id,
                Map.of("enabled", doc.isEnabled()));
        return ApiResponse.ok(doc, requestId(request));
    }

    @DeleteMapping("/sources/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String, String>> deleteSource(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser actor,
            HttpServletRequest request) {
        SourceProviderDocument doc =
                providerRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Source provider not found."));
        providerRepository.delete(doc);
        auditService.record(
                actor.userId(), "SOURCE_PROVIDER_DELETED", "SOURCE_PROVIDER", id, Map.of());
        return ApiResponse.ok(Map.of("deleted", id), requestId(request));
    }

    @PostMapping("/sources/import-from-text")
    public ApiResponse<IngestionRunDocument> importFromTextWithLlm(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody ImportFromTextRequest req,
            HttpServletRequest request)
            throws Exception {
        if (externalWebLlmService == null) {
            throw new IllegalStateException("ExternalWebLlmService not configured.");
        }
        if (req.sourceUrl() != null && !req.sourceUrl().isBlank()) {
            urlGuard.validateSafeUrl(req.sourceUrl());
        }
        String srcName =
                req.sourceName() != null && !req.sourceName().isBlank()
                        ? req.sourceName().trim()
                        : "Admin External Post Import";
        List<SourceRecord> records =
                externalWebLlmService.extractRecordsFromText(
                        req.rawText(), req.sourceUrl(), srcName);

        String code = "ADMIN_LLM_TEXT_" + actor.userId().substring(0, Math.min(8, actor.userId().length()));
        SourceProviderDocument provider =
                providerRepository
                        .findByProviderCode(code)
                        .orElseGet(
                                () -> {
                                    Instant now = Instant.now();
                                    SourceProviderDocument p = new SourceProviderDocument();
                                    p.setId(UUID.randomUUID().toString());
                                    p.setProviderCode(code);
                                    p.setDisplayName(srcName);
                                    p.setProviderType("PUBLIC_WEB_LLM");
                                    p.setTargetSourceType(SourceType.PUBLIC_FEED);
                                    p.setEnabled(true);
                                    p.setAiExtractionEnabled(true);
                                    p.setOwnerAdminUserId(actor.userId());
                                    p.setMinimumIntervalSeconds(3600);
                                    p.setAutoPublishConfidenceThreshold(0.5);
                                    p.setCreatedAt(now);
                                    p.setUpdatedAt(now);
                                    return providerRepository.save(p);
                                });
        provider.setOwnerAdminUserId(actor.userId());
        provider.setEnabled(true);
        provider.setAutoPublishConfidenceThreshold(
                Boolean.FALSE.equals(req.autoPublish()) ? 1.1 : 0.4);
        providerRepository.save(provider);

        IngestionRunDocument run =
                orchestratorService.triggerRun(provider.getId(), actor.userId(), records);
        return ApiResponse.ok(run, requestId(request));
    }

    @PostMapping("/sources/{id}/runs")
    public ApiResponse<IngestionRunDocument> triggerRun(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser actor,
            @RequestBody(required = false) TriggerRunRequest req,
            HttpServletRequest request) {
        List<SourceRecord> sandbox = req != null ? req.sandboxRecords() : null;
        return ApiResponse.ok(
                orchestratorService.triggerRun(id, actor.userId(), sandbox), requestId(request));
    }

    @GetMapping("/ingestion-runs")
    public ApiResponse<List<IngestionRunDocument>> listRuns(HttpServletRequest request) {
        return ApiResponse.ok(
                runRepository.findAllByOrderByStartedAtDesc(PageRequest.of(0, 50)),
                requestId(request));
    }

    @GetMapping("/ingestion-runs/{id}")
    public ApiResponse<IngestionRunDocument> getRun(
            @PathVariable String id, HttpServletRequest request) {
        IngestionRunDocument run =
                runRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Ingestion run not found."));
        return ApiResponse.ok(run, requestId(request));
    }

    @GetMapping("/metrics")
    public ApiResponse<Map<String, Object>> metrics(HttpServletRequest request) {
        long activeTotal =
                mongoTemplate.count(
                        Query.query(Criteria.where("status").is(ListingStatus.ACTIVE).and("deletedAt").is(null)),
                        "listings");
        long pendingReview =
                mongoTemplate.count(
                        Query.query(
                                Criteria.where("status").is(ListingStatus.PENDING_REVIEW).and("deletedAt").is(null)),
                        "listings");
        long externalActive =
                mongoTemplate.count(
                        Query.query(
                                Criteria.where("status")
                                        .is(ListingStatus.ACTIVE)
                                        .and("deletedAt")
                                        .is(null)
                                        .and("sourceType")
                                        .ne(SourceType.USER_POSTED)),
                        "listings");
        long openReports = reportRepository.findByStatusOrderByCreatedAtDesc(ReportStatus.OPEN).size();

        return ApiResponse.ok(
                Map.of(
                        "activeListingsTotal", activeTotal,
                        "externalActiveListings", externalActive,
                        "pendingReviewCount", pendingReview,
                        "openReportsCount", openReports,
                        "registeredSourcesCount", providerRepository.count()),
                requestId(request));
    }

    private String requestId(HttpServletRequest request) {
        return String.valueOf(request.getAttribute(RequestIdFilter.REQUEST_ID_ATTR));
    }
}
