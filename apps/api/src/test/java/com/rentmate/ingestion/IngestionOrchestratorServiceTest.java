package com.rentmate.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rentmate.audit.AuditService;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.location.LocationSearchService;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

class IngestionOrchestratorServiceTest {

    private Map<String, ExternalRecordDocument> extStore;
    private Map<String, ListingDocument> listingStore;
    private SourceProviderRepository providerRepo;
    private SourceConnectionRepository connectionRepo;
    private IngestionRunRepository runRepo;
    private IngestionOrchestratorService orchestrator;
    private SourceProviderDocument provider;

    @BeforeEach
    void setUp() {
        extStore = new ConcurrentHashMap<>();
        listingStore = new ConcurrentHashMap<>();

        providerRepo = mock(SourceProviderRepository.class);
        connectionRepo = mock(SourceConnectionRepository.class);
        ExternalRecordRepository extRepo = mock(ExternalRecordRepository.class);
        runRepo = mock(IngestionRunRepository.class);
        PropertyRepository propRepo = mock(PropertyRepository.class);
        ListingRepository listingRepo = mock(ListingRepository.class);
        ListingService listingService = mock(ListingService.class);
        LocationSearchService locSearch = mock(LocationSearchService.class);
        when(locSearch.suggest(any(), any(), any(Integer.class))).thenReturn(List.of());

        when(propRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(listingRepo.save(any()))
                .thenAnswer(
                        inv -> {
                            ListingDocument d = inv.getArgument(0);
                            listingStore.put(d.getId(), d);
                            return d;
                        });
        when(listingRepo.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(listingStore.get(inv.<String>getArgument(0))));
        when(extRepo.save(any()))
                .thenAnswer(
                        inv -> {
                            ExternalRecordDocument e = inv.getArgument(0);
                            extStore.put(e.getProviderId() + ":" + e.getExternalRecordId(), e);
                            return e;
                        });
        when(extRepo.findByProviderIdAndExternalRecordId(any(), any()))
                .thenAnswer(
                        inv ->
                                Optional.ofNullable(
                                        extStore.get(inv.getArgument(0) + ":" + inv.getArgument(1))));
        when(extRepo.findByCanonicalSourceUrl(any())).thenReturn(Optional.empty());
        when(extRepo.findByTextFingerprint(any())).thenReturn(List.of());
        when(runRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(connectionRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ExternalNormalizationService normService = new ExternalNormalizationService(locSearch);
        DeduplicationService dedupeService =
                new DeduplicationService(extRepo, mock(MongoTemplate.class));

        orchestrator =
                new IngestionOrchestratorService(
                        providerRepo,
                        connectionRepo,
                        extRepo,
                        runRepo,
                        propRepo,
                        listingRepo,
                        listingService,
                        normService,
                        dedupeService,
                        mock(AuditService.class),
                        List.of(),
                        false);

        provider = new SourceProviderDocument();
        provider.setId("prov-1");
        provider.setProviderCode("approved-partner");
        provider.setDisplayName("Approved Partner");
        provider.setProviderType("LICENSED_JSON_FEED");
        provider.setTargetSourceType(SourceType.PARTNER_FEED);
        provider.setEnabled(false);
        provider.setAutoPublishConfidenceThreshold(0.85);
        provider.setMinimumIntervalSeconds(3600);
        when(providerRepo.findById("prov-1")).thenReturn(Optional.of(provider));
    }

    @Test
    void disabledSourceIsSkippedAndRepeatedIngestionIsIdempotent() {
        SourceRecord highConfidence =
                new SourceRecord(
                        "ext-1",
                        "https://partner.example.com/1",
                        "Furnished room in Koramangala",
                        "Clean room with Wi-Fi and attached bathroom",
                        "Bengaluru",
                        "Koramangala",
                        "Karnataka",
                        "560034",
                        "IN",
                        1700000L,
                        null,
                        "INR",
                        "PRIVATE_ROOM",
                        "APARTMENT",
                        "FURNISHED",
                        List.of("WIFI"),
                        null,
                        12.9352,
                        77.6245,
                        Instant.now(),
                        Instant.now(),
                        "hash-1",
                        Map.of());

        SourceRecord lowConfidence =
                new SourceRecord(
                        "ext-2",
                        null,
                        "Room available",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "IN",
                        null,
                        null,
                        "INR",
                        null,
                        null,
                        null,
                        List.of(),
                        null,
                        null,
                        null,
                        Instant.now(),
                        Instant.now(),
                        "hash-2",
                        Map.of());

        // Disabled by default -> SKIPPED_DISABLED
        IngestionRunDocument skippedRun =
                orchestrator.triggerRun("prov-1", "admin-1", List.of(highConfidence));
        assertThat(skippedRun.getStatus()).isEqualTo("SKIPPED_DISABLED");
        assertThat(listingStore).isEmpty();

        // Enable provider -> run 1 creates 2 records (1 ACTIVE, 1 PENDING_REVIEW)
        provider.setEnabled(true);
        IngestionRunDocument run1 =
                orchestrator.triggerRun("prov-1", "admin-1", List.of(highConfidence, lowConfidence));
        assertThat(run1.getStatus()).isEqualTo("COMPLETED");
        assertThat(run1.getRecordsCreated()).isEqualTo(2);
        assertThat(listingStore.values())
                .anySatisfy(
                        l -> {
                            assertThat(l.getStatus()).isEqualTo(ListingStatus.ACTIVE);
                            assertThat(l.getSourceType()).isEqualTo(SourceType.PARTNER_FEED);
                            assertThat(l.getSourceAttribution()).containsEntry("providerCode", "approved-partner");
                        });
        assertThat(listingStore.values())
                .anySatisfy(l -> assertThat(l.getStatus()).isEqualTo(ListingStatus.PENDING_REVIEW));

        // Run 2 with identical records -> idempotent (skipped, no duplicate listings)
        IngestionRunDocument run2 =
                orchestrator.triggerRun("prov-1", "admin-1", List.of(highConfidence, lowConfidence));
        assertThat(run2.getRecordsCreated()).isEqualTo(0);
        assertThat(run2.getRecordsSkipped()).isEqualTo(2);
        assertThat(listingStore).hasSize(2);
    }
}
