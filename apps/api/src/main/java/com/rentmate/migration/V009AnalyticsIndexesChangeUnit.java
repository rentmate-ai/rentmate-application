package com.rentmate.migration;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Duration;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v009-analytics-visitor-indexes", order = "009", author = "rentmate")
public class V009AnalyticsIndexesChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("visitor_events")
                .ensureIndex(
                        new Index()
                                .on("dayKey", Sort.Direction.DESC)
                                .on("visitorId", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("visitor_events")
                .ensureIndex(
                        new Index()
                                .on("createdAt", Sort.Direction.ASC)
                                .expire(Duration.ofDays(180)));
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive rollback.
    }
}
