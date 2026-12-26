package com.rentmate.notification;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface NotificationPreferenceRepository
        extends MongoRepository<NotificationPreferenceDocument, String> {}
