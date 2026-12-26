package com.rentmate.migration;

import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v004-milestone3-ai-indexes", order = "004", author = "rentmate")
public class V004Milestone3AiIndexesChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("conversations")
                .ensureIndex(
                        new Index()
                                .on("userId", Sort.Direction.ASC)
                                .on("status", Sort.Direction.ASC)
                                .on("updatedAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("conversation_messages")
                .ensureIndex(
                        new Index()
                                .on("conversationId", Sort.Direction.ASC)
                                .on("createdAt", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("listing_embeddings")
                .ensureIndex(
                        new Index()
                                .on("status", Sort.Direction.ASC)
                                .on("countryCode", Sort.Direction.ASC)
                                .on("currency", Sort.Direction.ASC));
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive index rollback.
    }
}
