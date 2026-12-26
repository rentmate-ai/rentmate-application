package com.rentmate.ingestion;

import com.rentmate.common.crypto.TokenHashUtil;
import com.rentmate.listing.ListingEnums.BillingPeriod;
import com.rentmate.listing.ListingEnums.FurnishingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.location.FuzzyMatcher;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationSearchService;
import com.rentmate.property.PropertyType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class ExternalNormalizationService {

    private static final Pattern INR_AMOUNT =
            Pattern.compile("(?:rs\\.?|inr|₹)\\s*([0-9,]+(?:\\.\\d+)?)\\s*(k|lakh|lac)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN_K =
            Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s*(k)\\b", Pattern.CASE_INSENSITIVE);

    private final LocationSearchService locationSearchService;

    public ExternalNormalizationService(LocationSearchService locationSearchService) {
        this.locationSearchService = locationSearchService;
    }

    public IngestionModels.NormalizedExternalListing normalize(
            IngestionModels.SourceRecord record, SourceProviderDocument provider) {
        String title = safeTrim(record.rawTitle(), "Rental listing");
        String description = safeTrim(record.rawDescription(), null);
        String combined = (title + " " + (description != null ? description : "")).toLowerCase(Locale.ROOT);

        String country =
                record.rawCountryCode() != null && !record.rawCountryCode().isBlank()
                        ? record.rawCountryCode().trim().toUpperCase(Locale.ROOT)
                        : "IN";

        Long rentMinor = record.rentMinor();
        if (rentMinor == null) {
            rentMinor = extractInrMinor(record.rawPriceText() != null ? record.rawPriceText() : combined);
        }
        String currency =
                record.currency() != null && !record.currency().isBlank()
                        ? record.currency().trim().toUpperCase(Locale.ROOT)
                        : "INR";

        ListingType listingType = parseListingType(record.rawListingType(), combined);
        PropertyType propertyType = parsePropertyType(record.rawPropertyType(), combined);
        FurnishingStatus furnishing = parseFurnishing(record.rawFurnishing(), combined);

        String cityName = safeTrim(record.rawCity(), null);
        String localityName = safeTrim(record.rawLocality(), null);
        String stateName = safeTrim(record.rawState(), null);
        Double lat = record.latitude();
        Double lng = record.longitude();

        if (cityName == null || (lat == null && lng == null)) {
            String locHint =
                    localityName != null && cityName != null
                            ? localityName + ", " + cityName
                            : (cityName != null ? cityName : extractCityHint(combined));
            if (locHint != null) {
                List<LocationSuggestionDto> matches =
                        locationSearchService.suggest(locHint, country, 1);
                if (!matches.isEmpty()) {
                    LocationSuggestionDto top = matches.get(0);
                    if (cityName == null) cityName = top.cityName() != null ? top.cityName() : top.name();
                    if (stateName == null) stateName = top.stateName();
                    if (lat == null) lat = top.latitude();
                    if (lng == null) lng = top.longitude();
                }
            }
        }

        List<String> missing = new ArrayList<>();
        if (record.rawTitle() == null || record.rawTitle().isBlank()) missing.add("title");
        if (rentMinor == null || rentMinor <= 0) missing.add("rentMinor");
        if (cityName == null) missing.add("cityName");
        if (record.canonicalSourceUrl() == null || record.canonicalSourceUrl().isBlank()) {
            missing.add("canonicalSourceUrl");
        }

        double confidence = 1.0 - (missing.size() * 0.22);
        if (description == null || description.length() < 15) confidence -= 0.08;
        if (record.rawMetadata() != null
                && record.rawMetadata().get("confidence") instanceof Number num) {
            confidence = num.doubleValue();
        }
        confidence = Math.max(0.0, Math.min(1.0, Math.round(confidence * 1000.0) / 1000.0));

        Map<String, Object> attribution = new LinkedHashMap<>();
        attribution.put("providerCode", provider.getProviderCode());
        attribution.put("providerName", provider.getDisplayName());
        attribution.put("sourceUrl", record.canonicalSourceUrl());
        if (provider.getTermsUrl() != null) {
            attribution.put("termsUrl", provider.getTermsUrl());
        }
        if (record.rawMetadata() != null) {
            for (String contactKey :
                    List.of(
                            "contactPhone",
                            "contactWhatsapp",
                            "contactEmail",
                            "contactName",
                            "contactHandle",
                            "otherContactInfo",
                            "externalPostUrl",
                            "postedOnBehalfOfAdmin")) {
                Object val = record.rawMetadata().get(contactKey);
                if (val != null) {
                    attribution.put(contactKey, val);
                }
            }
        }

        return new IngestionModels.NormalizedExternalListing(
                record.externalRecordId(),
                record.canonicalSourceUrl(),
                title,
                description,
                listingType,
                propertyType,
                country,
                stateName,
                cityName,
                localityName,
                safeTrim(record.rawPostalCode(), null),
                lat,
                lng,
                rentMinor != null ? rentMinor : 0L,
                currency,
                BillingPeriod.MONTHLY,
                furnishing,
                null,
                record.availableFrom(),
                record.rawAmenities() != null ? record.rawAmenities() : List.of(),
                confidence,
                missing,
                record.sourcePublishedAt(),
                record.sourceUpdatedAt(),
                record.payloadHash() != null
                        ? record.payloadHash()
                        : TokenHashUtil.sha256Hex(title + "|" + record.canonicalSourceUrl()),
                attribution);
    }

    public String computeTextFingerprint(IngestionModels.NormalizedExternalListing norm) {
        String base =
                FuzzyMatcher.normalize(norm.title())
                        + "|"
                        + FuzzyMatcher.normalize(norm.cityName())
                        + "|"
                        + (norm.rentMinor() != null ? norm.rentMinor() : 0L)
                        + "|"
                        + norm.currency();
        return TokenHashUtil.sha256Hex(base);
    }

    private Long extractInrMinor(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher m = INR_AMOUNT.matcher(text);
        if (m.find()) {
            return parseAmountMinor(m.group(1), m.group(2));
        }
        Matcher km = PLAIN_K.matcher(text);
        if (km.find()) {
            return parseAmountMinor(km.group(1), km.group(2));
        }
        return null;
    }

    private Long parseAmountMinor(String numberStr, String unit) {
        try {
            double val = Double.parseDouble(numberStr.replace(",", ""));
            if (unit != null) {
                String u = unit.toLowerCase(Locale.ROOT);
                if ("k".equals(u)) val *= 1_000;
                else if (u.startsWith("la")) val *= 100_000;
            }
            return Math.round(val * 100.0);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private ListingType parseListingType(String raw, String combined) {
        if (raw != null && !raw.isBlank()) {
            try {
                return ListingType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {}
        }
        if (combined.contains("replacement")) return ListingType.REPLACEMENT;
        if (combined.contains("flatmate") || combined.contains("roommate")) return ListingType.ROOMMATE_WANTED;
        if (combined.contains("shared") || combined.contains("sharing")) return ListingType.SHARED_ROOM;
        if (combined.contains("private room") || combined.contains("single room")) return ListingType.PRIVATE_ROOM;
        return ListingType.ENTIRE_PROPERTY;
    }

    private PropertyType parsePropertyType(String raw, String combined) {
        if (raw != null && !raw.isBlank()) {
            try {
                return PropertyType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {}
        }
        if (combined.contains("villa") || combined.contains("independent house")) return PropertyType.HOUSE;
        if (combined.contains("studio") || combined.contains("1rk")) return PropertyType.STUDIO;
        return PropertyType.APARTMENT;
    }

    private FurnishingStatus parseFurnishing(String raw, String combined) {
        if (raw != null && !raw.isBlank()) {
            try {
                return FurnishingStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {}
        }
        if (combined.contains("semi-furnished") || combined.contains("semi furnished")) {
            return FurnishingStatus.SEMI_FURNISHED;
        }
        if (combined.contains("unfurnished")) return FurnishingStatus.UNFURNISHED;
        if (combined.contains("furnished")) return FurnishingStatus.FURNISHED;
        return null;
    }

    private String extractCityHint(String combined) {
        for (String city :
                List.of(
                        "bengaluru", "bangalore", "hyderabad", "mumbai", "pune",
                        "chennai", "gurugram", "gurgaon", "noida", "delhi", "kolkata")) {
            if (combined.contains(city)) {
                return city;
            }
        }
        return null;
    }

    private String safeTrim(String val, String fallback) {
        return val == null || val.isBlank() ? fallback : val.trim();
    }
}
