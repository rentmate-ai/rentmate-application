package com.rentmate.migration;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Duration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v002-milestone1-auth-and-listing-indexes", order = "002", author = "rentmate")
public class V002Milestone1IndexesChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        if (!mongoTemplate.collectionExists("auth_tokens")) {
            mongoTemplate.createCollection("auth_tokens");
        }

        mongoTemplate
                .indexOps("auth_tokens")
                .ensureIndex(new Index().on("tokenHash", Sort.Direction.ASC).unique());
        mongoTemplate
                .indexOps("auth_tokens")
                .ensureIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO));

        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new Index()
                                .on("ownerUserId", Sort.Direction.ASC)
                                .on("deletedAt", Sort.Direction.ASC)
                                .on("updatedAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new Index()
                                .on("status", Sort.Direction.ASC)
                                .on("deletedAt", Sort.Direction.ASC)
                                .on("publishedAt", Sort.Direction.DESC));

        mongoTemplate
                .indexOps("listing_status_history")
                .ensureIndex(
                        new Index()
                                .on("listingId", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.DESC));

        mongoTemplate
                .indexOps("reports")
                .ensureIndex(
                        new Index()
                                .on("status", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.DESC));

        mongoTemplate
                .indexOps("audit_events")
                .ensureIndex(
                        new Index()
                                .on("resourceType", Sort.Direction.ASC)
                                .on("resourceId", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.DESC));
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        if (mongoTemplate.collectionExists("auth_tokens")) {
            mongoTemplate.dropCollection("auth_tokens");
        }
    }
}
