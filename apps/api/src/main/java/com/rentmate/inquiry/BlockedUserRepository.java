package com.rentmate.inquiry;

import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface BlockedUserRepository extends MongoRepository<BlockedUserDocument, String> {
    boolean existsByUserIdAndBlockedUserId(String userId, String blockedUserId);

    Optional<BlockedUserDocument> findByUserIdAndBlockedUserId(String userId, String blockedUserId);

    List<BlockedUserDocument> findByUserIdOrderByCreatedAtDesc(String userId);
}
