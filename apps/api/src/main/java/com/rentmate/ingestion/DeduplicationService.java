package com.rentmate.ingestion;

import com.rentmate.ingestion.IngestionModels.NormalizedExternalListing;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Service
public class DeduplicationService {

    public enum DedupeOutcome {
        NEW_LISTING,
        UPDATE_EXISTING_RECORD,
        HIGH_CONFIDENCE_DUPLICATE_LINK,
        MEDIUM_CONFIDENCE_REVIEW
    }

    public record DedupeDecision(
            DedupeOutcome outcome,
            ExternalRecordDocument matchedRecord,
            String matchedListingId) {}

    private final ExternalRecordRepository externalRecordRepository;
    private final MongoTemplate mongoTemplate;

    public DeduplicationService(
            ExternalRecordRepository externalRecordRepository, MongoTemplate mongoTemplate) {
        this.externalRecordRepository = externalRecordRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public DedupeDecision evaluate(
            String providerId, NormalizedExternalListing norm, String textFingerprint) {
        // Layer 1: Exact (providerId, externalRecordId)
        if (norm.externalRecordId() != null && !norm.externalRecordId().isBlank()) {
            Optional<ExternalRecordDocument> byExtId =
                    externalRecordRepository.findByProviderIdAndExternalRecordId(
                            providerId, norm.externalRecordId());
            if (byExtId.isPresent()) {
                return new DedupeDecision(
                        DedupeOutcome.UPDATE_EXISTING_RECORD,
                        byExtId.get(),
                        byExtId.get().getListingId());
            }
        }

        // Layer 2: Canonical source URL
        if (norm.canonicalSourceUrl() != null && !norm.canonicalSourceUrl().isBlank()) {
            Optional<ExternalRecordDocument> byUrl =
                    externalRecordRepository.findByCanonicalSourceUrl(norm.canonicalSourceUrl());
            if (byUrl.isPresent()) {
                return new DedupeDecision(
                        DedupeOutcome.HIGH_CONFIDENCE_DUPLICATE_LINK,
                        byUrl.get(),
                        byUrl.get().getListingId());
            }
        }

        // Layer 3: Exact normalized title + city + rent fingerprint across external records
        List<ExternalRecordDocument> byFingerprint =
                externalRecordRepository.findByTextFingerprint(textFingerprint);
        if (!byFingerprint.isEmpty()) {
            ExternalRecordDocument first = byFingerprint.get(0);
            return new DedupeDecision(
                    DedupeOutcome.HIGH_CONFIDENCE_DUPLICATE_LINK, first, first.getListingId());
        }

        // Layer 4: Medium-confidence similarity (same city + locality + rent within 5% on active listings)
        if (norm.cityName() != null
                && norm.localityName() != null
                && norm.rentMinor() != null
                && norm.rentMinor() > 0) {
            long low = Math.round(norm.rentMinor() * 0.95);
            long high = Math.round(norm.rentMinor() * 1.05);
            Query q =
                    Query.query(
                            Criteria.where("status")
                                    .is(ListingStatus.ACTIVE)
                                    .and("deletedAt")
                                    .is(null)
                                    .and("currency")
                                    .is(norm.currency())
                                    .and("rentMinor")
                                    .gte(low)
                                    .lte(high)
                                    .and("locationSnapshot.cityName")
                                    .regex("^" + Pattern.quote(norm.cityName()) + "$", "i")
                                    .and("locationSnapshot.localityName")
                                    .regex("^" + Pattern.quote(norm.localityName()) + "$", "i"))
                            .limit(1);
            ListingDocument similar = mongoTemplate.findOne(q, ListingDocument.class);
            if (similar != null) {
                return new DedupeDecision(
                        DedupeOutcome.MEDIUM_CONFIDENCE_REVIEW, null, similar.getId());
            }
        }

        return new DedupeDecision(DedupeOutcome.NEW_LISTING, null, null);
    }
}
