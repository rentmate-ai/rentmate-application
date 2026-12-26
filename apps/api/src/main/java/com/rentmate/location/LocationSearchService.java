package com.rentmate.location;

import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationDtos.LocationType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.stereotype.Service;

@Service
public class LocationSearchService {

    private static final Logger log = LoggerFactory.getLogger(LocationSearchService.class);
    private static final Pattern PROXIMITY_PREFIX_RE =
            Pattern.compile(
                    "^(?:near(?:by)?|around|close\\s+to|next\\s+to|opposite|opp\\.?|beside|in)\\s+",
                    Pattern.CASE_INSENSITIVE);

    private final CityRepository cityRepository;
    private final LocalityRepository localityRepository;
    private final GeocodingProvider geocodingProvider;
    private final MongoTemplate mongoTemplate;
    private final boolean atlasSearchEnabled;

    public LocationSearchService(
            CityRepository cityRepository,
            LocalityRepository localityRepository,
            GeocodingProvider geocodingProvider,
            MongoTemplate mongoTemplate,
            @Value("${rentmate.atlas-search-enabled:true}") boolean atlasSearchEnabled) {
        this.cityRepository = cityRepository;
        this.localityRepository = localityRepository;
        this.geocodingProvider = geocodingProvider;
        this.mongoTemplate = mongoTemplate;
        this.atlasSearchEnabled = atlasSearchEnabled;
    }

    public List<LocationSuggestionDto> suggest(String rawQuery, String countryCode, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 15);
        String cc =
                countryCode != null && !countryCode.isBlank()
                        ? countryCode.trim().toUpperCase(Locale.ROOT)
                        : "IN";
        String query = rawQuery != null ? PROXIMITY_PREFIX_RE.matcher(rawQuery.trim()).replaceFirst("").trim() : "";
        if (query.isEmpty()) {
            return List.of();
        }

        Map<String, LocationSuggestionDto> merged = new LinkedHashMap<>();

        // Stage 1: MongoDB Atlas Search ($search fuzzy + autocomplete) when index exists in Atlas
        if (atlasSearchEnabled) {
            tryAtlasSearch("cities", LocationType.CITY, query, cc, safeLimit)
                    .forEach(s -> merged.putIfAbsent(dedupKey(s), s));
            tryAtlasSearch("localities", LocationType.LOCALITY, query, cc, safeLimit)
                    .forEach(s -> merged.putIfAbsent(dedupKey(s), s));
        }

        // Stage 2: Deterministic fuzzy + alias + PIN code matching over MongoDB collections
        scoreLocalCitiesAndLocalities(query, cc)
                .forEach(s -> merged.putIfAbsent(dedupKey(s), s));

        // Stage 3: Geocoding provider fallback for any Indian town, micro-locality, or PIN code not yet cached
        if (merged.size() < 3 && query.length() >= 3) {
            List<LocationSuggestionDto> geocoded = geocodingProvider.suggest(query, cc, safeLimit);
            for (LocationSuggestionDto geo : geocoded) {
                merged.putIfAbsent(dedupKey(geo), geo);
                cacheGeocodedPlaceQuietly(geo);
            }
        }

        return merged.values().stream()
                .sorted(Comparator.comparingDouble(LocationSuggestionDto::score).reversed())
                .limit(safeLimit)
                .toList();
    }

    private List<LocationSuggestionDto> scoreLocalCitiesAndLocalities(String query, String cc) {
        List<LocationSuggestionDto> scored = new ArrayList<>();
        String normalizedQuery = FuzzyMatcher.normalize(query);

        for (CityDocument city : cityRepository.findByCountryCode(cc)) {
            double score = FuzzyMatcher.scoreAgainst(query, city.getName(), city.getAliases());
            if (score >= 0.55) {
                Double lat = city.getCenter() != null ? city.getCenter().getY() : null;
                Double lng = city.getCenter() != null ? city.getCenter().getX() : null;
                String label =
                        city.getStateName() != null
                                ? city.getName() + ", " + city.getStateName()
                                : city.getName();
                scored.add(
                        new LocationSuggestionDto(
                                city.getId(),
                                LocationType.CITY,
                                label,
                                city.getName(),
                                city.getName(),
                                city.getStateName(),
                                cc,
                                null,
                                lat,
                                lng,
                                score,
                                "LOCAL_INDEX"));
            }
        }

        for (LocalityDocument loc : localityRepository.findByCountryCode(cc)) {
            double score = FuzzyMatcher.scoreAgainst(query, loc.getName(), loc.getAliases());
            String matchedPin = null;
            if (loc.getPostalCodes() != null && loc.getPostalCodes().contains(normalizedQuery)) {
                score = Math.max(score, 0.98);
                matchedPin = normalizedQuery;
            }
            if (score >= 0.55) {
                Double lat = loc.getCenter() != null ? loc.getCenter().getY() : null;
                Double lng = loc.getCenter() != null ? loc.getCenter().getX() : null;
                String label =
                        loc.getName()
                                + (loc.getCityName() != null ? ", " + loc.getCityName() : "")
                                + (loc.getStateName() != null ? ", " + loc.getStateName() : "");
                scored.add(
                        new LocationSuggestionDto(
                                loc.getId(),
                                matchedPin != null ? LocationType.PIN_CODE : LocationType.LOCALITY,
                                label,
                                loc.getName(),
                                loc.getCityName(),
                                loc.getStateName(),
                                cc,
                                matchedPin,
                                lat,
                                lng,
                                score * 0.99,
                                "LOCAL_INDEX"));
            }
        }
        return scored;
    }

    private List<LocationSuggestionDto> tryAtlasSearch(
            String collection, LocationType type, String query, String cc, int limit) {
        try {
            Document searchStage =
                    new Document(
                            "$search",
                            new Document("index", "location_fuzzy_idx")
                                    .append(
                                            "compound",
                                            new Document(
                                                            "filter",
                                                            List.of(
                                                                    new Document(
                                                                            "equals",
                                                                            new Document("path", "countryCode")
                                                                                    .append("value", cc))))
                                                    .append(
                                                            "should",
                                                            List.of(
                                                                    new Document(
                                                                            "autocomplete",
                                                                            new Document("query", query)
                                                                                    .append("path", "name")
                                                                                    .append(
                                                                                            "fuzzy",
                                                                                            new Document("maxEdits", 2)
                                                                                                    .append("prefixLength", 1))),
                                                                    new Document(
                                                                            "autocomplete",
                                                                            new Document("query", query)
                                                                                    .append("path", "aliases")
                                                                                    .append(
                                                                                            "fuzzy",
                                                                                            new Document("maxEdits", 2)
                                                                                                    .append("prefixLength", 1)))))
                                                    .append("minimumShouldMatch", 1)));

            Document limitStage = new Document("$limit", limit);
            Document projectStage =
                    new Document(
                            "$project",
                            new Document("name", 1)
                                    .append("cityName", 1)
                                    .append("stateName", 1)
                                    .append("countryCode", 1)
                                    .append("center", 1)
                                    .append("score", new Document("$meta", "searchScore")));

            List<Document> docs = new ArrayList<>();
            mongoTemplate
                    .getCollection(collection)
                    .aggregate(List.of(searchStage, limitStage, projectStage))
                    .into(docs);

            List<LocationSuggestionDto> out = new ArrayList<>();
            for (Document d : docs) {
                String name = d.getString("name");
                String cityName =
                        type == LocationType.CITY ? name : d.getString("cityName");
                String stateName = d.getString("stateName");
                Document center = d.get("center", Document.class);
                Double lng = null;
                Double lat = null;
                if (center != null) {
                    List<?> coords = center.get("coordinates", List.class);
                    if (coords != null && coords.size() >= 2) {
                        lng = ((Number) coords.get(0)).doubleValue();
                        lat = ((Number) coords.get(1)).doubleValue();
                    }
                }
                String label =
                        (type == LocationType.LOCALITY && cityName != null ? name + ", " + cityName : name)
                                + (stateName != null ? ", " + stateName : "");
                out.add(
                        new LocationSuggestionDto(
                                String.valueOf(d.get("_id")),
                                type,
                                label,
                                name,
                                cityName,
                                stateName,
                                cc,
                                null,
                                lat,
                                lng,
                                0.95,
                                "ATLAS_SEARCH"));
            }
            return out;
        } catch (Exception ex) {
            // Gracefully fall back if Atlas Search index isn't provisioned yet or running against local Mongo
            log.debug("Atlas Search unavailable on {}: {}", collection, ex.getMessage());
            return List.of();
        }
    }

    private void cacheGeocodedPlaceQuietly(LocationSuggestionDto geo) {
        try {
            if (geo.latitude() == null || geo.longitude() == null || geo.cityName() == null) {
                return;
            }
            String normCity = FuzzyMatcher.normalize(geo.cityName());
            if (normCity.isEmpty()) {
                return;
            }
            boolean cityExists =
                    cityRepository.findByCountryCode(geo.countryCode()).stream()
                            .anyMatch(c -> normCity.equals(c.getNormalizedName()));
            if (!cityExists) {
                cityRepository.save(
                        new CityDocument(
                                UUID.randomUUID().toString(),
                                geo.countryCode(),
                                geo.stateName(),
                                geo.cityName(),
                                normCity,
                                List.of(),
                                new GeoJsonPoint(geo.longitude(), geo.latitude()),
                                geo.id()));
            }
        } catch (Exception ex) {
            log.debug("Failed caching geocoded place: {}", ex.getMessage());
        }
    }

    private String dedupKey(LocationSuggestionDto s) {
        return (s.type() + ":" + FuzzyMatcher.normalize(s.name()) + ":" + FuzzyMatcher.normalize(s.cityName()));
    }
}
