package com.rentmate.notification;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class OutboxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

    private final OutboxEventRepository outboxRepository;
    private final ProactiveMatchingService proactiveMatchingService;
    private final boolean schedulerEnabled;

    public OutboxService(
            OutboxEventRepository outboxRepository,
            ProactiveMatchingService proactiveMatchingService,
            @Value("${rentmate.notifications.outbox-scheduler-enabled:false}")
                    boolean schedulerEnabled) {
        this.outboxRepository = outboxRepository;
        this.proactiveMatchingService = proactiveMatchingService;
        this.schedulerEnabled = schedulerEnabled;
    }

    public void enqueue(
            String eventType, String aggregateType, String aggregateId, Map<String, Object> payload) {
        OutboxEventDocument event = new OutboxEventDocument();
        event.setId(UUID.randomUUID().toString());
        event.setEventType(eventType);
        event.setAggregateType(aggregateType);
        event.setAggregateId(aggregateId);
        event.setPayload(payload != null ? payload : Map.of());
        event.setStatus("PENDING");
        event.setAttempts(0);
        event.setCreatedAt(Instant.now());
        outboxRepository.save(event);
    }

    @Scheduled(fixedDelay = 15000)
    public void scheduledProcess() {
        if (schedulerEnabled) {
            processPending();
        }
    }

    public int processPending() {
        List<OutboxEventDocument> pending =
                outboxRepository.findTop50ByStatusOrderByCreatedAtAsc("PENDING");
        int processed = 0;
        for (OutboxEventDocument event : pending) {
            try {
                if ("ListingPublished".equals(event.getEventType())
                        || "ExternalRecordImported".equals(event.getEventType())) {
                    proactiveMatchingService.matchSavedSearchesForListing(event.getAggregateId());
                }
                event.setStatus("PROCESSED");
                event.setProcessedAt(Instant.now());
                event.setAttempts(event.getAttempts() + 1);
                outboxRepository.save(event);
                processed++;
            } catch (Exception ex) {
                log.warn("Outbox event {} failed: {}", event.getId(), ex.getMessage());
                event.setAttempts(event.getAttempts() + 1);
                if (event.getAttempts() >= 5) {
                    event.setStatus("FAILED");
                }
                outboxRepository.save(event);
            }
        }
        return processed;
    }
}
