package com.rentmate.migration;

import com.rentmate.location.CityDocument;
import com.rentmate.location.LocalityDocument;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.time.Duration;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.Index;

@ChangeUnit(id = "v003-milestone2-search-and-locations", order = "003", author = "rentmate")
public class V003Milestone2SearchAndEngagementChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(
                        new Index()
                                .on("locationSnapshot.countryCode", Sort.Direction.ASC)
                                .on("locationSnapshot.cityName", Sort.Direction.ASC)
                                .on("status", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(new Index().on("availableFrom", Sort.Direction.ASC));
        mongoTemplate
                .indexOps("saved_searches")
                .ensureIndex(
                        new Index()
                                .on("userId", Sort.Direction.ASC)
                                .on("updatedAt", Sort.Direction.DESC));
        mongoTemplate
                .indexOps("listing_interactions")
                .ensureIndex(new Index().on("createdAt", Sort.Direction.ASC).expire(Duration.ofDays(90)));

        seedIndianCitiesAndLocalities(mongoTemplate);
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Seeded location documents are idempotent; no destructive drop on rollback.
    }

    private void seedIndianCitiesAndLocalities(MongoTemplate mongoTemplate) {
        List<CityDocument> cities =
                List.of(
                        city("in-bengaluru", "Karnataka", "Bengaluru", List.of("Bangalore", "BLR"), 12.9716, 77.5946),
                        city("in-hyderabad", "Telangana", "Hyderabad", List.of("Hyd", "Cyberabad"), 17.3850, 78.4867),
                        city("in-mumbai", "Maharashtra", "Mumbai", List.of("Bombay"), 19.0760, 72.8777),
                        city("in-delhi", "Delhi", "New Delhi", List.of("Delhi", "NCR"), 28.6139, 77.2090),
                        city("in-gurugram", "Haryana", "Gurugram", List.of("Gurgaon"), 28.4595, 77.0266),
                        city("in-noida", "Uttar Pradesh", "Noida", List.of("Greater Noida"), 28.5355, 77.3910),
                        city("in-pune", "Maharashtra", "Pune", List.of("Poona"), 18.5204, 73.8567),
                        city("in-chennai", "Tamil Nadu", "Chennai", List.of("Madras"), 13.0827, 80.2707),
                        city("in-kolkata", "West Bengal", "Kolkata", List.of("Calcutta"), 22.5726, 88.3639),
                        city("in-ahmedabad", "Gujarat", "Ahmedabad", List.of("Amdavad"), 23.0225, 72.5714),
                        city("in-jaipur", "Rajasthan", "Jaipur", List.of("Pink City"), 26.9124, 75.7873),
                        city("in-kochi", "Kerala", "Kochi", List.of("Cochin"), 9.9312, 76.2673),
                        city("in-chandigarh", "Chandigarh", "Chandigarh", List.of("Mohali", "Panchkula"), 30.7333, 76.7794),
                        city("in-indore", "Madhya Pradesh", "Indore", List.of(), 22.7196, 75.8577),
                        city("in-lucknow", "Uttar Pradesh", "Lucknow", List.of(), 26.8467, 80.9462),
                        city("in-coimbatore", "Tamil Nadu", "Coimbatore", List.of("Kovai"), 11.0168, 76.9558),
                        city("in-visakhapatnam", "Andhra Pradesh", "Visakhapatnam", List.of("Vizag", "Waltair"), 17.6868, 83.2185),
                        city("in-thiruvananthapuram", "Kerala", "Thiruvananthapuram", List.of("Trivandrum"), 8.5241, 76.9366),
                        city("in-surat", "Gujarat", "Surat", List.of(), 21.1702, 72.8311),
                        city("in-nagpur", "Maharashtra", "Nagpur", List.of(), 21.1458, 79.0882));

        for (CityDocument city : cities) {
            if (mongoTemplate.findById(city.getId(), CityDocument.class) == null) {
                mongoTemplate.save(city);
            }
        }

        List<LocalityDocument> localities =
                List.of(
                        locality("in-blr-koramangala", "in-bengaluru", "Bengaluru", "Karnataka", "Koramangala", List.of("Koramangala 4th Block"), List.of("560034", "560095"), 12.9352, 77.6245),
                        locality("in-blr-indiranagar", "in-bengaluru", "Bengaluru", "Karnataka", "Indiranagar", List.of("100 Feet Road"), List.of("560038"), 12.9784, 77.6408),
                        locality("in-blr-whitefield", "in-bengaluru", "Bengaluru", "Karnataka", "Whitefield", List.of("ITPL"), List.of("560066", "560048"), 12.9698, 77.7500),
                        locality("in-blr-hsr", "in-bengaluru", "Bengaluru", "Karnataka", "HSR Layout", List.of("HSR"), List.of("560102"), 12.9121, 77.6446),
                        locality("in-hyd-gachibowli", "in-hyderabad", "Hyderabad", "Telangana", "Gachibowli", List.of("Financial District"), List.of("500032"), 17.4401, 78.3489),
                        locality("in-hyd-hitec", "in-hyderabad", "Hyderabad", "Telangana", "HITEC City", List.of("Hitech City", "Madhapur"), List.of("500081"), 17.4435, 78.3772),
                        locality("in-hyd-kondapur", "in-hyderabad", "Hyderabad", "Telangana", "Kondapur", List.of(), List.of("500084"), 17.4622, 78.3568),
                        locality("in-bom-bandra", "in-mumbai", "Mumbai", "Maharashtra", "Bandra West", List.of("Bandra"), List.of("400050"), 19.0596, 72.8295),
                        locality("in-bom-powai", "in-mumbai", "Mumbai", "Maharashtra", "Powai", List.of("Hiranandani"), List.of("400076"), 19.1176, 72.9060),
                        locality("in-bom-andheri", "in-mumbai", "Mumbai", "Maharashtra", "Andheri West", List.of("Andheri"), List.of("400053", "400058"), 19.1363, 72.8277),
                        locality("in-pnq-hinjewadi", "in-pune", "Pune", "Maharashtra", "Hinjewadi", List.of("Hinjawadi"), List.of("411057"), 18.5913, 73.7389),
                        locality("in-pnq-kharadi", "in-pune", "Pune", "Maharashtra", "Kharadi", List.of("EON IT Park"), List.of("411014"), 18.5515, 73.9348),
                        locality("in-ggn-cybercity", "in-gurugram", "Gurugram", "Haryana", "DLF Cyber City", List.of("Cyber Hub", "DLF Phase 2"), List.of("122002"), 28.4950, 77.0895),
                        locality("in-maa-omr", "in-chennai", "Chennai", "Tamil Nadu", "OMR Thoraipakkam", List.of("OMR", "Sholinganallur"), List.of("600097", "600119"), 12.9380, 80.2325));

        for (LocalityDocument loc : localities) {
            if (mongoTemplate.findById(loc.getId(), LocalityDocument.class) == null) {
                mongoTemplate.save(loc);
            }
        }
    }

    private CityDocument city(
            String id,
            String state,
            String name,
            List<String> aliases,
            double lat,
            double lng) {
        return new CityDocument(
                id,
                "IN",
                state,
                name,
                name.toLowerCase(),
                aliases,
                new GeoJsonPoint(lng, lat),
                null);
    }

    private LocalityDocument locality(
            String id,
            String cityId,
            String cityName,
            String state,
            String name,
            List<String> aliases,
            List<String> pins,
            double lat,
            double lng) {
        return new LocalityDocument(
                id,
                "IN",
                cityId,
                cityName,
                state,
                name,
                name.toLowerCase(),
                aliases,
                pins,
                new GeoJsonPoint(lng, lat),
                null);
    }
}
