package com.rentmate.auth;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AuthTokenRepository extends MongoRepository<AuthTokenDocument, String> {
    Optional<AuthTokenDocument> findByTokenHashAndPurpose(
            String tokenHash, AuthTokenDocument.TokenPurpose purpose);
}
