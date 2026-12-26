package com.rentmate.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.audit.AuditService;
import com.rentmate.ingestion.IngestionModels.SourceRecord;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.SourceType;
import com.rentmate.listing.ListingRepository;
import com.rentmate.listing.ListingService;
import com.rentmate.location.LocationSearchService;
import com.rentmate.property.PropertyRepository;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

class ExternalWebLlmServiceTest {

    @Test
    void stripsHtmlAndDiscoversPostLinks() {
        ExternalWebLlmService service =
                new ExternalWebLlmService(
                        new ExternalUrlGuard(), new ObjectMapper(), "http://localhost:8000");

        String html =
                "<html><head><link rel=\"alternate\" href=\"https://graph.facebook.com/v27.0/oembed_group?url=https%3A%2F%2Fwww.facebook.com%2Fgroups%2Ffindmyroomhyderabad%2F\" />"
                        + "<style>.x{}</style><script>var a=1;</script></head>"
                        + "<body><h1>Hyderabad Flats</h1>"
                        + "<p>Private room in Kondapur Rs 18000 call 9876543210</p>"
                        + "<a href=\"https://www.facebook.com/groups/findmyroomhyderabad/posts/999\">View post</a>"
                        + "</body></html>";

        String readable = service.htmlToReadableText(html, URI.create("https://www.facebook.com/groups/findmyroomhyderabad/"));
        assertTrue(readable.contains("Private room in Kondapur Rs 18000 call 9876543210"));
        assertTrue(readable.contains("https://www.facebook.com/groups/findmyroomhyderabad/posts/999"));
        assertTrue(!readable.contains("oembed_group"));
        assertTrue(!service.isHumanPostUrl("https://graph.facebook.com/v27.0/oembed_group?url=abc"));
    }

    @Test
    void ingestionPostsOnBehalfOfAdminWithSourceUrlAndContactDetails() {
        SourceProviderRepository providerRepo = mock(SourceProviderRepository.class);
        SourceConnectionRepository connRepo = mock(SourceConnectionRepository.class);
        ExternalRecordRepository extRepo = mock(ExternalRecordRepository.class);
        IngestionRunRepository runRepo = mock(IngestionRunRepository.class);
        PropertyRepository propRepo = mock(PropertyRepository.class);
        ListingRepository listingRepo = mock(ListingRepository.class);
        ListingService listingService = mock(ListingService.class);
        LocationSearchService locService = mock(LocationSearchService.class);
        AuditService auditService = mock(AuditService.class);

        when(locService.suggest(any(), any(), any(Integer.class))).thenReturn(List.of());
        when(propRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(extRepo.findByProviderIdAndExternalRecordId(any(), any())).thenReturn(Optional.empty());
        when(extRepo.findByCanonicalSourceUrl(any())).thenReturn(Optional.empty());
        when(extRepo.findByTextFingerprint(any())).thenReturn(List.of());
        when(extRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(runRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(connRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        AtomicReference<ListingDocument> savedListing = new AtomicReference<>();
        when(listingRepo.save(any()))
                .thenAnswer(
                        i -> {
                            ListingDocument doc = i.getArgument(0);
                            savedListing.set(doc);
                            return doc;
                        });

        SourceProviderDocument provider = new SourceProviderDocument();
        provider.setId("prov-1");
        provider.setProviderCode("FB_HYD");
        provider.setDisplayName("Hyderabad Public Group");
        provider.setProviderType("PUBLIC_WEB_LLM");
        provider.setTargetSourceType(SourceType.PUBLIC_FEED);
        provider.setOwnerAdminUserId("admin-user-99");
        provider.setEnabled(true);
        provider.setAutoPublishConfidenceThreshold(0.5);
        when(providerRepo.findById("prov-1")).thenReturn(Optional.of(provider));
        when(providerRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        ExternalNormalizationService normService = new ExternalNormalizationService(locService);
        DeduplicationService dedupeService =
                new DeduplicationService(extRepo, mock(MongoTemplate.class));
        IngestionOrchestratorService orchestrator =
                new IngestionOrchestratorService(
                        providerRepo,
                        connRepo,
                        extRepo,
                        runRepo,
                        propRepo,
                        listingRepo,
                        listingService,
                        normService,
                        dedupeService,
                        auditService,
                        List.of(),
                        true);

        SourceRecord record =
                new SourceRecord(
                        "ext-fb-1",
                        "https://facebook.com/groups/hyd/posts/12345",
                        "Furnished room in Kondapur",
                        "Clean private room near HITEC City",
                        "Hyderabad",
                        "Kondapur",
                        "Telangana",
                        null,
                        "IN",
                        1900000L,
                        null,
                        "INR",
                        "PRIVATE_ROOM",
                        "APARTMENT",
                        "FURNISHED",
                        List.of("WIFI"),
                        null,
                        null,
                        null,
                        Instant.now(),
                        Instant.now(),
                        "hash-1",
                        Map.of(
                                "contactPhone", "+919876543210",
                                "contactEmail", "poster@example.com",
                                "externalPostUrl", "https://facebook.com/groups/hyd/posts/12345",
                                "postedOnBehalfOfAdmin", true,
                                "confidence", 0.9));

        var run = orchestrator.triggerRun("prov-1", "admin-user-99", List.of(record));
        assertEquals("COMPLETED", run.getStatus());
        assertEquals(1, run.getRecordsCreated());

        ListingDocument created = savedListing.get();
        assertEquals("admin-user-99", created.getOwnerUserId());
        assertEquals(ListingStatus.ACTIVE, created.getStatus());
        assertEquals(
                "https://facebook.com/groups/hyd/posts/12345",
                created.getSourceAttribution().get("sourceUrl"));
        assertEquals("+919876543210", created.getSourceAttribution().get("contactPhone"));
        assertEquals(Boolean.TRUE, created.getSourceAttribution().get("postedOnBehalfOfAdmin"));
        @SuppressWarnings("unchecked")
        Map<String, Object> extContact =
                (Map<String, Object>) created.getRegionalAttributes().get("externalContact");
        assertEquals("+919876543210", extContact.get("contactPhone"));
        assertEquals("poster@example.com", extContact.get("contactEmail"));
    }
}
