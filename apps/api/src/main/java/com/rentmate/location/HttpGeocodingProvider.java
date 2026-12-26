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
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Provider-abstracted geocoder & POI resolver supporting Google Places API (New) +
 * Google Geocoding API (when key configured) and OpenStreetMap Nominatim as fallback.
 */
@Service
public class HttpGeocodingProvider implements GeocodingProvider {

    private static final Logger log = LoggerFactory.getLogger(HttpGeocodingProvider.class);
    private static final List<String> MAJOR_INDIAN_CITIES =
            List.of(
                    "Hyderabad",
                    "Bengaluru",
                    "Bangalore",
                    "Mumbai",
                    "New Delhi",
                    "Delhi",
                    "Pune",
                    "Chennai",
                    "Gurugram",
                    "Gurgaon",
                    "Noida",
                    "Kolkata",
                    "Ahmedabad",
                    "Jaipur",
                    "Kochi",
                    "Chandigarh",
                    "Indore",
                    "Lucknow",
                    "Coimbatore",
                    "Visakhapatnam",
                    "Nagpur",
                    "Surat",
                    "Thiruvananthapuram");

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
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    }

    @Override
    public List<LocationSuggestionDto> suggest(String query, String countryCode, int limit) {
        if ("disabled".equals(provider) || query == null || query.trim().length() < 3) {
            return List.of();
        }
        String trimmed = query.trim();
        if ("google".equals(provider) && hasRealKey()) {
            List<LocationSuggestionDto> places = suggestWithGooglePlacesV1(trimmed, countryCode, limit);
            if (!places.isEmpty()) {
                return places;
            }
            List<LocationSuggestionDto> geocoded = suggestWithGoogleGeocode(trimmed, countryCode, limit);
            if (!geocoded.isEmpty()) {
                return geocoded;
            }
        }
        return suggestWithNominatim(trimmed, countryCode, limit);
    }

    private boolean hasRealKey() {
        return !apiKey.isBlank() && !apiKey.startsWith("replace_with_");
    }

    private List<LocationSuggestionDto> suggestWithGooglePlacesV1(
            String query, String countryCode, int limit) {
        try {
            String cc = countryCode != null ? countryCode.toUpperCase(Locale.ROOT) : "IN";
            String payload =
                    objectMapper.writeValueAsString(
                            Map.of(
                                    "textQuery", query,
                                    "regionCode", cc,
                                    "maxResultCount", Math.min(Math.max(limit, 1), 8)));
            HttpRequest request =
                    HttpRequest.newBuilder(
                                    URI.create("https://places.googleapis.com/v1/places:searchText"))
                            .timeout(Duration.ofSeconds(5))
                            .header("Content-Type", "application/json")
                            .header("X-Goog-Api-Key", apiKey)
                            .header(
                                    "X-Goog-FieldMask",
                                    "places.id,places.displayName,places.formattedAddress,places.location,places.addressComponents")
                            .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                            .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.debug("Google Places v1 returned status={}", response.statusCode());
                return List.of();
            }
            return parseGooglePlacesV1Response(objectMapper, response.body(), query, cc, limit);
        } catch (Exception ex) {
            log.warn("Google Places v1 lookup failed: {}", ex.getMessage());
            return List.of();
        }
    }

    static List<LocationSuggestionDto> parseGooglePlacesV1Response(
            ObjectMapper mapper, String body, String query, String cc, int limit) {
        try {
            JsonNode root = mapper.readTree(body);
            JsonNode places = root.path("places");
            if (!places.isArray() || places.isEmpty()) {
                return List.of();
            }
            List<LocationSuggestionDto> out = new ArrayList<>();
            int max = Math.min(places.size(), Math.max(limit, 1));
            for (int i = 0; i < max; i++) {
                JsonNode p = places.get(i);
                JsonNode loc = p.path("location");
                if (loc.path("latitude").isMissingNode() || loc.path("longitude").isMissingNode()) {
                    continue;
                }
                double lat = loc.path("latitude").asDouble();
                double lng = loc.path("longitude").asDouble();
                String displayName = p.path("displayName").path("text").asText("").trim();
                String formatted = p.path("formattedAddress").asText("").trim();

                JsonNode comps = p.path("addressComponents");
                String neighborhood = extractV1Component(comps, "neighborhood");
                String sublocality1 = extractV1Component(comps, "sublocality_level_1");
                String sublocality = extractV1Component(comps, "sublocality");
                String locality = extractV1Component(comps, "locality");
                String admin2 = extractV1Component(comps, "administrative_area_level_2");
                String state = extractV1Component(comps, "administrative_area_level_1");
                String postal = extractV1Component(comps, "postal_code");

                String area = firstNonBlank(sublocality1, neighborhood, sublocality);
                String city = resolvePlaceCity(locality, admin2, formatted);
                if (city == null) {
                    city = firstNonBlank(area, displayName, query);
                }

                String name = !displayName.isEmpty() ? displayName : firstNonBlank(area, city, query);
                String label;
                if (!displayName.isEmpty() && !formatted.isEmpty()) {
                    label =
                            formatted.toLowerCase(Locale.ROOT).startsWith(displayName.toLowerCase(Locale.ROOT))
                                    ? formatted
                                    : displayName + ", " + formatted;
                } else {
                    label = firstNonBlank(formatted, displayName, query);
                }

                out.add(
                        new LocationSuggestionDto(
                                p.path("id").asText("gplace-" + i),
                                LocationType.GEOCODED_PLACE,
                                label,
                                name,
                                city,
                                state,
                                cc,
                                postal,
                                lat,
                                lng,
                                0.86 - (i * 0.03),
                                "GOOGLE_PLACES"));
            }
            return out;
        } catch (Exception ex) {
            log.warn("Failed parsing Google Places v1 response: {}", ex.getMessage());
            return List.of();
        }
    }

    private static String extractV1Component(JsonNode comps, String targetType) {
        if (!comps.isArray()) {
            return null;
        }
        for (JsonNode comp : comps) {
            for (JsonNode type : comp.path("types")) {
                if (targetType.equals(type.asText())) {
                    String val = comp.path("longText").asText(null);
                    if (val != null && !val.isBlank()) {
                        return val;
                    }
                }
            }
        }
        return null;
    }

    private static String resolvePlaceCity(String locality, String admin2, String formatted) {
        if (formatted != null && !formatted.isBlank()) {
            String lowFmt = formatted.toLowerCase(Locale.ROOT);
            for (String known : MAJOR_INDIAN_CITIES) {
                if (lowFmt.contains(known.toLowerCase(Locale.ROOT))) {
                    if ("Bangalore".equals(known)) return "Bengaluru";
                    if ("Gurgaon".equals(known)) return "Gurugram";
                    return known;
                }
            }
        }
        return firstNonBlank(locality, admin2);
    }

    private List<LocationSuggestionDto> suggestWithGoogleGeocode(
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
            if (!"OK".equals(root.path("status").asText())) {
                return List.of();
            }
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
                String subloc = extractGoogleComponent(r, "sublocality_level_1");
                String name = firstNonBlank(subloc, city, formatted.split(",")[0].trim());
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

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }
}
