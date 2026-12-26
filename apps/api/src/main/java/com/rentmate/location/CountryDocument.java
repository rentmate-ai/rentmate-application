package com.rentmate.location;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "countries")
public record CountryDocument(
        @Id String code,
        String name,
        String defaultCurrency,
        String defaultLocale,
        String defaultTimezone,
        boolean enabled) {}
