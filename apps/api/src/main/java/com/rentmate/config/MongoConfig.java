package com.rentmate.config;

import io.mongock.runner.springboot.EnableMongock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@Configuration
@ConditionalOnProperty(name = "rentmate.mongo.enabled", havingValue = "true", matchIfMissing = true)
@EnableMongoAuditing
@EnableMongock
public class MongoConfig {}
