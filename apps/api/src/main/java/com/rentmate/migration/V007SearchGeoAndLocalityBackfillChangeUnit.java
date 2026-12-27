package com.rentmate.migration;

import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDocument.LocationSnapshot;
import com.rentmate.location.CityDocument;
import com.rentmate.location.FuzzyMatcher;
import com.rentmate.location.LocalityDocument;
import com.rentmate.property.PropertyDocument;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

@ChangeUnit(id = "v007-search-geo-and-locality-backfill", order = "007", author = "rentmate")
public class V007SearchGeoAndLocalityBackfillChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        mongoTemplate
                .indexOps("listings")
                .ensureIndex(new Index().on("regionalAttributes.tenantPreference", Sort.Direction.ASC));

        List<LocalityDocument> extraLocalities =
                List.of(
                        new LocalityDocument(
                                "in-hyd-financial-district",
                                "IN",
                                "in-hyderabad",
                                "Hyderabad",
                                "Telangana",
                                "Financial District",
                                "financial district",
                                List.of("ISB Road", "Wipro Circle", "Q City", "Amazon Hyderabad"),
                                List.of("500032"),
                                new GeoJsonPoint(78.3400, 17.4176),
                                null),
                        new LocalityDocument(
                                "in-hyd-nanakramguda",
                                "IN",
                                "in-hyderabad",
                                "Hyderabad",
                                "Telangana",
                                "Nanakramguda",
                                "nanakramguda",
                                List.of("Financial District", "Amazon Campus", "ISB Road"),
                                List.of("500032"),
                                new GeoJsonPoint(78.3430, 17.4190),
                                null));

        for (LocalityDocument loc : extraLocalities) {
            if (mongoTemplate.findById(loc.getId(), LocalityDocument.class) == null) {
                mongoTemplate.save(loc);
            }
        }

        List<LocalityDocument> allLocalities = mongoTemplate.findAll(LocalityDocument.class);
        List<CityDocument> allCities = mongoTemplate.findAll(CityDocument.class);

        Query missingGeoQuery =
                Query.query(
                        new Criteria()
                                .andOperator(
                                        Criteria.where("deletedAt").is(null),
                                        Criteria.where("locationSnapshot").ne(null),
                                        Criteria.where("locationSnapshot.coordinates").is(null)));

        List<ListingDocument> missingGeo = mongoTemplate.find(missingGeoQuery, ListingDocument.class);
        for (ListingDocument doc : missingGeo) {
            LocationSnapshot snap = doc.getLocationSnapshot();
            if (snap == null) {
                continue;
            }
            GeoJsonPoint resolved = resolvePoint(snap, allLocalities, allCities);
            if (resolved == null) {
                continue;
            }
            doc.setLocationSnapshot(
                    new LocationSnapshot(
                            snap.countryCode(),
                            snap.stateName(),
                            snap.cityName(),
                            snap.localityName(),
                            snap.postalCode(),
                            resolved));
            mongoTemplate.save(doc);

            if (doc.getPropertyId() != null) {
                PropertyDocument prop =
                        mongoTemplate.findById(doc.getPropertyId(), PropertyDocument.class);
                if (prop != null && prop.getLocation() == null) {
                    prop.setLocation(resolved);
                    mongoTemplate.save(prop);
                }
            }
        }
    }

    private GeoJsonPoint resolvePoint(
            LocationSnapshot snap, List<LocalityDocument> localities, List<CityDocument> cities) {
        if (snap.localityName() != null && !snap.localityName().isBlank()) {
            double bestScore = 0.0;
            GeoJsonPoint bestCenter = null;
            for (LocalityDocument loc : localities) {
                if (loc.getCenter() == null) {
                    continue;
                }
                if (snap.cityName() != null
                        && loc.getCityName() != null
                        && !loc.getCityName().equalsIgnoreCase(snap.cityName())) {
                    continue;
                }
                double s =
                        FuzzyMatcher.scoreAgainst(
                                snap.localityName(), loc.getName(), loc.getAliases());
                if (s > bestScore) {
                    bestScore = s;
                    bestCenter = loc.getCenter();
                }
            }
            if (bestScore >= 0.55 && bestCenter != null) {
                return bestCenter;
            }
        }
        if (snap.cityName() != null && !snap.cityName().isBlank()) {
            for (CityDocument city : cities) {
                if (city.getCenter() == null) {
                    continue;
                }
                if (FuzzyMatcher.scoreAgainst(snap.cityName(), city.getName(), city.getAliases())
                        >= 0.70) {
                    return city.getCenter();
                }
            }
        }
        return null;
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive backfill.
    }
}
