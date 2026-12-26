package com.rentmate.migration;

import com.rentmate.ingestion.SourceProviderDocument;
import com.rentmate.listing.ListingEnums.SourceType;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v005-milestone4-ingestion-indexes", order = "005", author = "rentmate")
public class V005Milestone4IngestionIndexesChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("external_records")
                .ensureIndex(
                        new Index()
                                .on("providerId", Sort.Direction.ASC)
                                .on("externalRecordId", Sort.Direction.ASC)
                                .unique()
                                .sparse());
        mongoTemplate
                .indexOps("external_records")
                .ensureIndex(new Index().on("canonicalSourceUrl", Sort.Direction.ASC).sparse());
        mongoTemplate
                .indexOps("external_records")
                .ensureIndex(new Index().on("textFingerprint", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("ingestion_runs")
                .ensureIndex(
                        new Index()
                                .on("providerId", Sort.Direction.ASC)
                                .on("startedAt", Sort.Direction.DESC));

        // Seed reference source provider templates (disabled by default per policy)
        Instant now = Instant.now();
        if (mongoTemplate.findById("src-partner-json-template", SourceProviderDocument.class)
                == null) {
            SourceProviderDocument partner = new SourceProviderDocument();
            partner.setId("src-partner-json-template");
            partner.setProviderCode("partner-json-feed");
            partner.setDisplayName("Licensed Partner JSON Feed (Template)");
            partner.setProviderType("LICENSED_JSON_FEED");
            partner.setTargetSourceType(SourceType.PARTNER_FEED);
            partner.setEnabled(false);
            partner.setMinimumIntervalSeconds(3600);
            partner.setAutoPublishConfidenceThreshold(0.85);
            partner.setRateLimitConfig(Map.of("requestsPerHour", 60));
            partner.setRetentionPolicy(Map.of("graceDaysAfterMissing", 3));
            partner.setCreatedAt(now);
            partner.setUpdatedAt(now);
            mongoTemplate.save(partner);
        }

        if (mongoTemplate.findById("src-public-rss-template", SourceProviderDocument.class)
                == null) {
            SourceProviderDocument rss = new SourceProviderDocument();
            rss.setId("src-public-rss-template");
            rss.setProviderCode("public-rss-feed");
            rss.setDisplayName("Permitted Public RSS Feed (Template)");
            rss.setProviderType("RSS_FEED");
            rss.setTargetSourceType(SourceType.PUBLIC_FEED);
            rss.setEnabled(false);
            rss.setMinimumIntervalSeconds(3600);
            rss.setAutoPublishConfidenceThreshold(0.85);
            rss.setRateLimitConfig(Map.of("requestsPerHour", 24));
            rss.setRetentionPolicy(Map.of("graceDaysAfterMissing", 2));
            rss.setCreatedAt(now);
            rss.setUpdatedAt(now);
            mongoTemplate.save(rss);
        }
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive index rollback.
    }
}
