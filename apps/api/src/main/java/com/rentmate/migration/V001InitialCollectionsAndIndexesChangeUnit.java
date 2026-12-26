package com.rentmate.migration;

import com.rentmate.location.CountryDocument;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Duration;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.GeoSpatialIndexType;
import org.springframework.data.mongodb.core.index.GeospatialIndex;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v001-initial-collections-and-indexes", order = "001", author = "rentmate")
public class V001InitialCollectionsAndIndexesChangeUnit {

    private static final List<String> CORE_COLLECTIONS =
            List.of(
                    "users",
                    "user_preferences",
                    "oauth_accounts",
                    "refresh_sessions",
                    "countries",
                    "administrative_areas",
                    "cities",
                    "localities",
                    "properties",
                    "listings",
                    "listing_status_history",
                    "source_providers",
                    "source_connections",
                    "external_records",
                    "ingestion_runs",
                    "favorites",
                    "saved_searches",
                    "listing_interactions",
                    "listing_embeddings",
                    "conversations",
                    "conversation_messages",
                    "notifications",
                    "reports",
                    "audit_events",
                    "outbox_events");

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        for (String collection : CORE_COLLECTIONS) {
            if (!mongoTemplate.collectionExists(collection)) {
                mongoTemplate.createCollection(collection);
            }
        }

        // Users & Auth
        mongoTemplate
                .indexOps("users")
                .ensureIndex(new Index().on("email", Sort.Direction.ASC).unique().sparse());
        mongoTemplate
                .indexOps("users")
                .ensureIndex(new Index().on("phoneE164", Sort.Direction.ASC).unique().sparse());
        mongoTemplate
                .indexOps("oauth_accounts")
                .ensureIndex(
                        new Index()
                                .on("provider", Sort.Direction.ASC)
                                .on("providerSubject", Sort.Direction.ASC)
                                .unique());
        mongoTemplate
                .indexOps("refresh_sessions")
                .ensureIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO));

        // Locations (All-India + Global)
        mongoTemplate
                .indexOps("cities")
                .ensureIndex(
                        new Index()
                                .on("countryCode", Sort.Direction.ASC)
                                .on("normalizedName", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("cities")
                .ensureIndex(new GeospatialIndex("center").typed(GeoSpatialIndexType.GEO_2DSPHERE));
        mongoTemplate
                .indexOps("localities")
                .ensureIndex(
                        new Index()
                                .on("cityId", Sort.Direction.ASC)
                                .on("normalizedName", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("localities")
                .ensureIndex(new GeospatialIndex("center").typed(GeoSpatialIndexType.GEO_2DSPHERE));

        // Properties & Listings
        mongoTemplate
                .indexOps("properties")
                .ensureIndex(new GeospatialIndex("location").typed(GeoSpatialIndexType.GEO_2DSPHERE));
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new Index()
                                .on("status", Sort.Direction.ASC)
                                .on("listingType", Sort.Direction.ASC)
                                .on("publishedAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new Index()
                                .on("currency", Sort.Direction.ASC)
                                .on("rentMinor", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new GeospatialIndex("locationSnapshot.coordinates")
                                .typed(GeoSpatialIndexType.GEO_2DSPHERE));

        // Engagement, Ingestion & Outbox
        mongoTemplate
                .indexOps("favorites")
                .ensureIndex(
                        new Index()
                                .on("userId", Sort.Direction.ASC)
                                .on("listingId", Sort.Direction.ASC)
                                .unique());
        mongoTemplate
                .indexOps("source_providers")
                .ensureIndex(new Index().on("providerCode", Sort.Direction.ASC).unique());
        mongoTemplate
                .indexOps("notifications")
                .ensureIndex(new Index().on("deduplicationKey", Sort.Direction.ASC).unique().sparse());
        mongoTemplate
                .indexOps("outbox_events")
                .ensureIndex(
                        new Index().on("status", Sort.Direction.ASC).on("createdAt", Sort.Direction.ASC));

        // Seed default launch country: India
        if (mongoTemplate.findById("IN", CountryDocument.class) == null) {
            mongoTemplate.save(
                    new CountryDocument("IN", "India", "INR", "en-IN", "Asia/Kolkata", true));
        }
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        mongoTemplate.remove(
                org.springframework.data.mongodb.core.query.Query.query(
                        org.springframework.data.mongodb.core.query.Criteria.where("_id").is("IN")),
                CountryDocument.class);
    }
}
