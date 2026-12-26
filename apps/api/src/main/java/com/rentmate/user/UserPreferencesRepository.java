package com.rentmate.user;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserPreferencesRepository extends MongoRepository<UserPreferencesDocument, String> {}
