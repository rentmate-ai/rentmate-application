package com.rentmate.ingestion;

import com.rentmate.audit.AuditService;
import com.rentmate.common.exception.BadRequestException;
import com.rentmate.common.exception.ResourceNotFoundException;
import com.rentmate.ingestion.DeduplicationService.DedupeDecision;
import com.rentmate.ingestion.DeduplicationService.DedupeOutcome;
import com.rentmate.ingestion.IngestionModels.FetchBatchResult;
import com.rentmate.ingestion.IngestionModels.FetchCursor;
import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.listing.ListingEnums.ContactVisibility;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ModerationStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationSearchService;
import com.rentmate.notification.OutboxService;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class IngestionOrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(IngestionOrchestratorService.class);
    private static final int CIRCUIT_FAILURE_THRESHOLD = 5;

    private final SourceProviderRepository providerRepository;
    private final SourceConnectionRepository connectionRepository;
    private final ExternalRecordRepository externalRecordRepository;
    private final IngestionRunRepository runRepository;
    private final PropertyRepository propertyRepository;
    private final ListingRepository listingRepository;
    private final ListingService listingService;
    private final ExternalNormalizationService normalizationService;
    private final DeduplicationService deduplicationService;
    private final AuditService auditService;
    private final Map<String, ListingSourceConnector> connectorsByType;
    private final boolean schedulerEnabled;
    private OutboxService outboxService;
    private LocationSearchService locationSearchService;

    @Autowired(required = false)
    public void setOutboxService(OutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @Autowired(required = false)
    public void setLocationSearchService(LocationSearchService locationSearchService) {
        this.locationSearchService = locationSearchService;
    }

    public IngestionOrchestratorService(
            SourceProviderRepository providerRepository,
            SourceConnectionRepository connectionRepository,
            ExternalRecordRepository externalRecordRepository,
            IngestionRunRepository runRepository,
            PropertyRepository propertyRepository,
            ListingRepository listingRepository,
            ListingService listingService,
            ExternalNormalizationService normalizationService,
            DeduplicationService deduplicationService,
            AuditService auditService,
            List<ListingSourceConnector> connectors,
            @Value("${rentmate.ingestion.scheduler-enabled:false}") boolean schedulerEnabled) {
        this.providerRepository = providerRepository;
        this.connectionRepository = connectionRepository;
        this.externalRecordRepository = externalRecordRepository;
        this.runRepository = runRepository;
        this.propertyRepository = propertyRepository;
        this.listingRepository = listingRepository;
        this.listingService = listingService;
        this.normalizationService = normalizationService;
        this.deduplicationService = deduplicationService;
        this.auditService = auditService;
        this.connectorsByType =
                connectors.stream()
                        .collect(Collectors.toMap(ListingSourceConnector::providerType, Function.identity()));
        this.schedulerEnabled = schedulerEnabled;
    }

    /** Periodic scheduler across enabled providers respecting nextRunAt and minimumIntervalSeconds. */
    @Scheduled(fixedDelay = 60000)
    public void scheduledHourlyIngestion() {
        if (!schedulerEnabled) {
            return;
        }
        Instant now = Instant.now();
        for (SourceProviderDocument provider : providerRepository.findAll()) {
            if (!provider.isEnabled()) {
                continue;
            }
            if (provider.getNextRunAt() != null && provider.getNextRunAt().isAfter(now)) {
                continue;
            }
            SourceConnectionDocument conn =
                    connectionRepository.findByProviderId(provider.getId()).orElse(null);
            if (conn != null
                    && conn.getLastSuccessAt() != null
                    && conn.getLastSuccessAt()
                            .plusSeconds(Math.max(provider.getMinimumIntervalSeconds(), 60))
                            .isAfter(now)) {
                continue;
            }
            try {
                String actorId =
                        provider.getOwnerAdminUserId() != null
                                ? provider.getOwnerAdminUserId()
                                : "scheduler";
                triggerRun(provider.getId(), actorId, null);
            } catch (Exception ex) {
                log.warn("Scheduled ingestion failed for provider={}: {}", provider.getProviderCode(), ex.getMessage());
            }
        }
    }

    public IngestionRunDocument triggerRun(
            String providerId, String actorUserId, List<SourceRecord> inlineSandboxRecords) {
        SourceProviderDocument provider =
                providerRepository
                        .findById(providerId)
                        .orElseThrow(() -> new ResourceNotFoundException("Source provider not found."));

        Instant now = Instant.now();
        IngestionRunDocument run = new IngestionRunDocument();
        run.setId(UUID.randomUUID().toString());
        run.setProviderId(provider.getId());
        run.setProviderCode(provider.getProviderCode());
        run.setStartedAt(now);

        if (!provider.isEnabled()) {
            run.setStatus("SKIPPED_DISABLED");
            run.setFinishedAt(Instant.now());
            run.setErrorSummary(Map.of("message", "Provider is disabled pending legal/source approval."));
            return runRepository.save(run);
        }

        if (runRepository.existsByProviderIdAndStatus(provider.getId(), "RUNNING")) {
            run.setStatus("SKIPPED_LOCKED");
            run.setFinishedAt(Instant.now());
            run.setErrorSummary(Map.of("message", "Concurrent ingestion run already in progress."));
            return runRepository.save(run);
        }

        SourceConnectionDocument connection =
                connectionRepository
                        .findByProviderId(provider.getId())
                        .orElseGet(() -> createDefaultConnection(provider.getId()));

        if (connection.getCircuitOpenUntil() != null && connection.getCircuitOpenUntil().isAfter(now)) {
            run.setStatus("CIRCUIT_OPEN");
            run.setFinishedAt(Instant.now());
            run.setErrorSummary(
                    Map.of("circuitOpenUntil", connection.getCircuitOpenUntil().toString()));
            return runRepository.save(run);
        }

        run.setStatus("RUNNING");
        runRepository.save(run);

        try {
            FetchBatchResult batch;
            ListingSourceConnector connector = connectorsByType.get(provider.getProviderType());
            if (inlineSandboxRecords != null) {
                batch = new FetchBatchResult(inlineSandboxRecords, null, false, null, null);
            } else {
                if (connector == null) {
                    throw new BadRequestException(
                            "UNSUPPORTED_CONNECTOR", "No connector registered for " + provider.getProviderType());
                }
                FetchCursor cursor =
                        new FetchCursor(connection.getCursorWatermark(), connection.getLastSuccessAt());
                batch = connector.fetch(provider, connection, cursor, 50);
            }

            if (batch.rateLimited()) {
                run.setRateLimitCount(1);
                recordConnectionFailure(connection, "RATE_LIMITED");
                run.setStatus("FAILED");
                run.setFinishedAt(Instant.now());
                run.setErrorSummary(Map.of("code", "RATE_LIMITED", "message", batch.errorMessage()));
                return runRepository.save(run);
            }

            if (batch.errorCode() != null) {
                recordConnectionFailure(connection, batch.errorCode());
                run.setStatus("FAILED");
                run.setFinishedAt(Instant.now());
                run.setErrorSummary(
                        Map.of("code", batch.errorCode(), "message", String.valueOf(batch.errorMessage())));
                return runRepository.save(run);
            }

            int created = 0;
            int updated = 0;
            int skipped = 0;
            int failed = 0;

            for (SourceRecord record : batch.records()) {
                try {
                    NormalizedExternalListing norm =
                            connector != null
                                    ? connector.normalize(record, provider)
                                    : normalizationService.normalize(record, provider);
                    RecordProcessOutcome outcome = processNormalizedRecord(provider, norm, record);
                    switch (outcome) {
                        case CREATED -> created++;
                        case UPDATED -> updated++;
                        case SKIPPED -> skipped++;
                    }
                } catch (Exception recEx) {
                    failed++;
                    log.warn("Failed processing external record for {}: {}", provider.getProviderCode(), recEx.getMessage());
                }
            }

            Instant finishedAt = Instant.now();
            run.setRecordsFetched(batch.records().size());
            run.setRecordsCreated(created);
            run.setRecordsUpdated(updated);
            run.setRecordsSkipped(skipped);
            run.setRecordsFailed(failed);
            run.setStatus("COMPLETED");
            run.setFinishedAt(finishedAt);

            provider.setLastRunAt(finishedAt);
            provider.setNextRunAt(
                    finishedAt.plusSeconds(Math.max(provider.getMinimumIntervalSeconds(), 60)));
            provider.setUpdatedAt(finishedAt);
            providerRepository.save(provider);

            connection.setStatus("HEALTHY");
            connection.setConsecutiveFailures(0);
            connection.setCircuitOpenUntil(null);
            connection.setLastSuccessAt(Instant.now());
            connection.setLastErrorCode(null);
            if (batch.nextCursor() != null) {
                connection.setCursorWatermark(batch.nextCursor());
            }
            connection.setUpdatedAt(Instant.now());
            connectionRepository.save(connection);

            auditService.record(
                    actorUserId,
                    "INGESTION_RUN_COMPLETED",
                    "SOURCE_PROVIDER",
                    provider.getId(),
                    Map.of("created", created, "updated", updated, "skipped", skipped, "failed", failed));
            return runRepository.save(run);
        } catch (Exception ex) {
            recordConnectionFailure(connection, "UNEXPECTED_ERROR");
            run.setStatus("FAILED");
            run.setFinishedAt(Instant.now());
            run.setErrorSummary(Map.of("message", ex.getMessage() != null ? ex.getMessage() : "Error"));
            return runRepository.save(run);
        }
    }

    RecordProcessOutcome processNormalizedRecord(
            SourceProviderDocument provider, NormalizedExternalListing norm) {
        return processNormalizedRecord(provider, norm, null);
    }

    RecordProcessOutcome processNormalizedRecord(
            SourceProviderDocument provider, NormalizedExternalListing norm, SourceRecord sourceRecord) {
        String textFingerprint = normalizationService.computeTextFingerprint(norm);
        DedupeDecision decision =
                deduplicationService.evaluate(provider.getId(), norm, textFingerprint);
        Instant now = Instant.now();

        if (decision.outcome() == DedupeOutcome.UPDATE_EXISTING_RECORD
                || decision.outcome() == DedupeOutcome.HIGH_CONFIDENCE_DUPLICATE_LINK) {
            ExternalRecordDocument existingRec = decision.matchedRecord();
            boolean payloadUnchanged =
                    existingRec != null && norm.payloadHash().equals(existingRec.getPayloadHash());

            if (existingRec != null) {
                existingRec.setLastSeenAt(now);
                existingRec.setSourceUpdatedAt(norm.sourceUpdatedAt());
                existingRec.setPayloadHash(norm.payloadHash());
                externalRecordRepository.save(existingRec);
            }

            if (decision.matchedListingId() != null) {
                listingRepository
                        .findById(decision.matchedListingId())
                        .ifPresent(
                                listing -> {
                                    listing.setLastSeenAt(now);
                                    if (norm.attribution() != null) {
                                        listing.setSourceAttribution(norm.attribution());
                                    }
                                    if (!payloadUnchanged) {
                                        listing.setTitle(norm.title());
                                        listing.setRentMinor(norm.rentMinor());
                                        listing.setUpdatedAt(now);
                                    }
                                    listingRepository.save(listing);
                                });
            }
            return payloadUnchanged ? RecordProcessOutcome.SKIPPED : RecordProcessOutcome.UPDATED;
        }

        // Create new property + canonical listing + external provenance record
        boolean autoApprove =
                decision.outcome() == DedupeOutcome.NEW_LISTING
                        && norm.confidence() >= provider.getAutoPublishConfidenceThreshold()
                        && norm.cityName() != null
                        && norm.rentMinor() > 0;

        ListingStatus initialStatus =
                autoApprove ? ListingStatus.ACTIVE : ListingStatus.PENDING_REVIEW;
        ModerationStatus modStatus =
                autoApprove ? ModerationStatus.APPROVED : ModerationStatus.FLAGGED;

        GeoJsonPoint point =
                norm.latitude() != null && norm.longitude() != null
                        ? new GeoJsonPoint(norm.longitude(), norm.latitude())
                        : resolveCoordinatesForIngestion(
                                norm.countryCode(), norm.cityName(), norm.localityName());

        PropertyDocument prop = new PropertyDocument();
        prop.setId(UUID.randomUUID().toString());
        prop.setCountryCode(norm.countryCode());
        prop.setStateName(norm.stateName());
        prop.setCityName(norm.cityName());
        prop.setLocalityName(norm.localityName());
        prop.setPostalCode(norm.postalCode());
        prop.setPropertyType(norm.propertyType());
        prop.setLocation(point);
        prop.setFurnishing(norm.furnishing() != null ? norm.furnishing().name() : null);
        prop.setCreatedAt(now);
        prop.setUpdatedAt(now);
        propertyRepository.save(prop);

        ListingDocument listing = new ListingDocument();
        listing.setId(UUID.randomUUID().toString());
        listing.setPropertyId(prop.getId());
        listing.setOwnerUserId(provider.getOwnerAdminUserId());
        listing.setListingType(norm.listingType());
        listing.setTitle(norm.title());
        listing.setDescription(norm.description());
        listing.setStatus(initialStatus);
        listing.setSourceType(
                provider.getTargetSourceType() != null
                        ? provider.getTargetSourceType()
                        : SourceType.PARTNER_FEED);
        listing.setModerationStatus(modStatus);
        listing.setRentMinor(norm.rentMinor());
        listing.setCurrency(norm.currency());
        listing.setBillingPeriod(norm.billingPeriod());
        listing.setAvailableFrom(norm.availableFrom());
        listing.setFurnishing(norm.furnishing());
        listing.setAmenities(norm.amenities());

        Map<String, Object> regionalAttrs = new java.util.LinkedHashMap<>();
        List<String> houseRules = List.of();
        ContactVisibility contactVis = ContactVisibility.INQUIRY_ONLY;
        if (sourceRecord != null && sourceRecord.rawMetadata() != null) {
            Map<String, Object> meta = sourceRecord.rawMetadata();
            if (meta.get("depositMinor") instanceof Number n) {
                listing.setDepositMinor(n.longValue());
                listing.setDepositCurrency(norm.currency());
            }
            if (meta.get("houseRules") instanceof List<?> rawRules) {
                houseRules = rawRules.stream().map(String::valueOf).toList();
            }
            for (String k :
                    List.of(
                            "bhk",
                            "setupCostMajor",
                            "maintenanceMonthlyMajor",
                            "maidAvailable",
                            "maidCostMonthlyMajor",
                            "cookAvailable",
                            "cookCostMonthlyMajor",
                            "tenantPreference",
                            "externalPostUrl")) {
                if (meta.get(k) != null) {
                    regionalAttrs.put(k, meta.get(k));
                }
            }
            Map<String, Object> extContact = new java.util.LinkedHashMap<>();
            for (String ck :
                    List.of(
                            "contactPhone",
                            "contactWhatsapp",
                            "contactEmail",
                            "contactName",
                            "contactHandle",
                            "otherContactInfo")) {
                if (meta.get(ck) != null) {
                    extContact.put(ck, meta.get(ck));
                }
            }
            if (!extContact.isEmpty()) {
                regionalAttrs.put("externalContact", extContact);
                contactVis = ContactVisibility.AUTHENTICATED_USERS;
            }
        }
        listing.setHouseRules(houseRules);
        listing.setRegionalAttributes(regionalAttrs);
        listing.setContactVisibility(contactVis);
        listing.setLocationSnapshot(
                new LocationSnapshot(
                        norm.countryCode(),
                        norm.stateName(),
                        norm.cityName(),
                        norm.localityName(),
                        norm.postalCode(),
                        point));
        listing.setImages(List.of());
        listing.setSourceAttribution(norm.attribution());
        listing.setLastSeenAt(now);
        if (autoApprove) {
            listing.setPublishedAt(now);
        }
        listing.setCreatedAt(now);
        listing.setUpdatedAt(now);
        listingRepository.save(listing);

        listingService.recordStatusChange(
                listing.getId(),
                null,
                initialStatus,
                "ingestion:" + provider.getProviderCode(),
                decision.outcome() == DedupeOutcome.MEDIUM_CONFIDENCE_REVIEW
                        ? "Flagged potential duplicate for human review"
                        : "Imported from external source");

        ExternalRecordDocument ext = new ExternalRecordDocument();
        ext.setId(UUID.randomUUID().toString());
        ext.setProviderId(provider.getId());
        ext.setExternalRecordId(norm.externalRecordId());
        ext.setCanonicalSourceUrl(norm.canonicalSourceUrl());
        ext.setListingId(listing.getId());
        ext.setPayloadHash(norm.payloadHash());
        ext.setTextFingerprint(textFingerprint);
        ext.setExtractionStatus(autoApprove ? "NORMALIZED" : "NEEDS_REVIEW");
        ext.setExtractionConfidence(norm.confidence());
        ext.setFirstSeenAt(now);
        ext.setLastSeenAt(now);
        ext.setSourcePublishedAt(norm.sourcePublishedAt());
        ext.setSourceUpdatedAt(norm.sourceUpdatedAt());
        ext.setAttribution(norm.attribution());
        externalRecordRepository.save(ext);
        if (autoApprove && outboxService != null) {
            outboxService.enqueue("ExternalRecordImported", "LISTING", listing.getId(), Map.of());
            outboxService.processPending();
        }

        return RecordProcessOutcome.CREATED;
    }

    private GeoJsonPoint resolveCoordinatesForIngestion(
            String countryCode, String cityName, String localityName) {
        if (locationSearchService == null || cityName == null || cityName.isBlank()) {
            return null;
        }
        String cc = countryCode != null && !countryCode.isBlank() ? countryCode : "IN";
        List<String> queries =
                localityName != null && !localityName.isBlank()
                        ? List.of(localityName.trim() + ", " + cityName.trim(), cityName.trim())
                        : List.of(cityName.trim());
        for (String q : queries) {
            try {
                List<LocationSuggestionDto> suggestions = locationSearchService.suggest(q, cc, 1);
                if (!suggestions.isEmpty()
                        && suggestions.get(0).latitude() != null
                        && suggestions.get(0).longitude() != null) {
                    return new GeoJsonPoint(
                            suggestions.get(0).longitude(), suggestions.get(0).latitude());
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private SourceConnectionDocument createDefaultConnection(String providerId) {
        Instant now = Instant.now();
        SourceConnectionDocument conn = new SourceConnectionDocument();
        conn.setId(UUID.randomUUID().toString());
        conn.setProviderId(providerId);
        conn.setStatus("HEALTHY");
        conn.setConsecutiveFailures(0);
        conn.setCreatedAt(now);
        conn.setUpdatedAt(now);
        return connectionRepository.save(conn);
    }

    private void recordConnectionFailure(SourceConnectionDocument conn, String errorCode) {
        Instant now = Instant.now();
        int failures = conn.getConsecutiveFailures() + 1;
        conn.setConsecutiveFailures(failures);
        conn.setLastErrorAt(now);
        conn.setLastErrorCode(errorCode);
        if (failures >= CIRCUIT_FAILURE_THRESHOLD) {
            conn.setStatus("CIRCUIT_OPEN");
            conn.setCircuitOpenUntil(now.plus(30, ChronoUnit.MINUTES));
        } else {
            conn.setStatus("DEGRADED");
        }
        conn.setUpdatedAt(now);
        connectionRepository.save(conn);
    }

    public enum RecordProcessOutcome {
        CREATED,
        UPDATED,
        SKIPPED
    }
}
