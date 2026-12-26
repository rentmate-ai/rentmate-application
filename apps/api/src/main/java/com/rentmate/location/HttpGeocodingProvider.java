package com.rentmate.location;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationDtos.LocationType;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Provider-abstracted geocoder supporting Google Geocoding API (when key configured) and
 * OpenStreetMap Nominatim (India-scoped) as a zero-key fallback.
 */
@Service
public class HttpGeocodingProvider implements GeocodingProvider {

    private static final Logger log = LoggerFactory.getLogger(HttpGeocodingProvider.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String provider;
    private final String apiKey;

    public HttpGeocodingProvider(
            ObjectMapper objectMapper,
            @Value("${rentmate.geocoding.provider:nominatim}") String provider,
            @Value("${rentmate.geocoding.api-key:}") String apiKey) {
        this.objectMapper = objectMapper;
        this.provider = provider != null ? provider.trim().toLowerCase(Locale.ROOT) : "nominatim";
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    @Override
    public List<LocationSuggestionDto> suggest(String query, String countryCode, int limit) {
        if ("disabled".equals(provider) || query == null || query.trim().length() < 3) {
            return List.of();
        }
        if ("google".equals(provider) && hasRealKey()) {
            return suggestWithGoogle(query.trim(), countryCode, limit);
        }
        return suggestWithNominatim(query.trim(), countryCode, limit);
    }

    private boolean hasRealKey() {
        return !apiKey.isBlank() && !apiKey.startsWith("replace_with_");
    }

    private List<LocationSuggestionDto> suggestWithGoogle(
            String query, String countryCode, int limit) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String cc = countryCode != null ? countryCode.toUpperCase(Locale.ROOT) : "IN";
            String url =
                    "https://maps.googleapis.com/maps/api/geocode/json?address="
                            + encoded
                            + "&components=country:"
                            + cc
                            + "&key="
                            + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).GET().build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return List.of();
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode results = root.path("results");
            List<LocationSuggestionDto> out = new ArrayList<>();
            for (int i = 0; i < Math.min(results.size(), limit); i++) {
                JsonNode r = results.get(i);
                JsonNode loc = r.path("geometry").path("location");
                double lat = loc.path("lat").asDouble();
                double lng = loc.path("lng").asDouble();
                String formatted = r.path("formatted_address").asText(query);
                String city = extractGoogleComponent(r, "locality");
                String state = extractGoogleComponent(r, "administrative_area_level_1");
                String postal = extractGoogleComponent(r, "postal_code");
                String name = city != null ? city : formatted.split(",")[0].trim();
                out.add(
                        new LocationSuggestionDto(
                                r.path("place_id").asText("google-" + i),
                                LocationType.GEOCODED_PLACE,
                                formatted,
                                name,
                                city != null ? city : name,
                                state,
                                cc,
                                postal,
                                lat,
                                lng,
                                0.78 - (i * 0.03),
                                "GOOGLE_GEOCODER"));
            }
            return out;
        } catch (Exception ex) {
            log.warn("Google geocoding failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private List<LocationSuggestionDto> suggestWithNominatim(
            String query, String countryCode, int limit) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            String cc = countryCode != null ? countryCode.toLowerCase(Locale.ROOT) : "in";
            String url =
                    "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&countrycodes="
                            + cc
                            + "&limit="
                            + Math.min(limit, 5)
                            + "&q="
                            + encoded;
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(4))
                            .header("User-Agent", "RentMateAI/1.0 (contact@rentmate.local)")
                            .GET()
                            .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return List.of();
            }
            JsonNode results = objectMapper.readTree(response.body());
            List<LocationSuggestionDto> out = new ArrayList<>();
            for (int i = 0; i < results.size(); i++) {
                JsonNode r = results.get(i);
                JsonNode addr = r.path("address");
                String city =
                        firstNonBlank(
                                addr.path("city").asText(null),
                                addr.path("town").asText(null),
                                addr.path("village").asText(null),
                                addr.path("state_district").asText(null));
                String locality =
                        firstNonBlank(
                                addr.path("suburb").asText(null),
                                addr.path("neighbourhood").asText(null),
                                addr.path("city_district").asText(null));
                String state = addr.path("state").asText(null);
                String postal = addr.path("postcode").asText(null);
                String name = locality != null ? locality : (city != null ? city : r.path("name").asText(query));
                out.add(
                        new LocationSuggestionDto(
                                "osm-" + r.path("place_id").asText(String.valueOf(i)),
                                locality != null ? LocationType.LOCALITY : LocationType.CITY,
                                r.path("display_name").asText(name),
                                name,
                                city != null ? city : name,
                                state,
                                cc.toUpperCase(Locale.ROOT),
                                postal,
                                Double.parseDouble(r.path("lat").asText("0")),
                                Double.parseDouble(r.path("lon").asText("0")),
                                0.74 - (i * 0.03),
                                "NOMINATIM_GEOCODER"));
            }
            return out;
        } catch (Exception ex) {
            log.debug("Nominatim geocoding unavailable or timed out: {}", ex.getMessage());
            return List.of();
        }
    }

    private String extractGoogleComponent(JsonNode result, String targetType) {
        for (JsonNode comp : result.path("address_components")) {
            for (JsonNode type : comp.path("types")) {
                if (targetType.equals(type.asText())) {
                    return comp.path("long_name").asText();
                }
            }
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
