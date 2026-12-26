package com.rentmate.migration;

import com.rentmate.currency.FxRateDocument;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v006-milestone5-proactive-and-global", order = "006", author = "rentmate")
public class V006Milestone5ProactiveAndGlobalChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("inquiries")
                .ensureIndex(
                        new Index()
                                .on("senderUserId", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("inquiries")
                .ensureIndex(
                        new Index()
                                .on("ownerUserId", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("blocked_users")
                .ensureIndex(
                        new Index()
                                .on("userId", Sort.Direction.ASC)
                                .on("blockedUserId", Sort.Direction.ASC)
                                .unique());
        mongoTemplate
                .indexOps("fx_rates")
                .ensureIndex(
                        new Index()
                                .on("baseCurrency", Sort.Direction.ASC)
                                .on("targetCurrency", Sort.Direction.ASC)
                                .unique());

        Instant now = Instant.now();
        List<FxRateDocument> baselineRates =
                List.of(
                        new FxRateDocument("INR-USD", "INR", "USD", new BigDecimal("0.011900"), "REFERENCE_SEED", now),
                        new FxRateDocument("INR-GBP", "INR", "GBP", new BigDecimal("0.009400"), "REFERENCE_SEED", now),
                        new FxRateDocument("INR-EUR", "INR", "EUR", new BigDecimal("0.011000"), "REFERENCE_SEED", now),
                        new FxRateDocument("INR-AED", "INR", "AED", new BigDecimal("0.043700"), "REFERENCE_SEED", now),
                        new FxRateDocument("INR-SGD", "INR", "SGD", new BigDecimal("0.016000"), "REFERENCE_SEED", now),
                        new FxRateDocument("USD-INR", "USD", "INR", new BigDecimal("84.000000"), "REFERENCE_SEED", now));

        for (FxRateDocument rate : baselineRates) {
            if (mongoTemplate.findById(rate.id(), FxRateDocument.class) == null) {
                mongoTemplate.save(rate);
            }
        }
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive rollback.
    }
}
