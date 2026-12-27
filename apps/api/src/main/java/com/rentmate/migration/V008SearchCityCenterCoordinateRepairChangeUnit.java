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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

@ChangeUnit(id = "v008-search-city-center-coord-repair", order = "008", author = "rentmate")
public class V008SearchCityCenterCoordinateRepairChangeUnit {

    @Execution
    public void execute(MongoTemplate mongoTemplate) {
        List<LocalityDocument> localities = mongoTemplate.findAll(LocalityDocument.class);
        List<CityDocument> cities = mongoTemplate.findAll(CityDocument.class);
        List<ListingDocument> allListings =
                mongoTemplate.find(
                        Query.query(Criteria.where("deletedAt").is(null)), ListingDocument.class);

        // Learn accurate coordinates from existing non-city-center listings/properties by building/title
        Map<String, GeoJsonPoint> knownSocietyPoints = new HashMap<>();
        for (ListingDocument doc : allListings) {
            LocationSnapshot snap = doc.getLocationSnapshot();
            if (snap == null || snap.coordinates() == null || isNearCityCenter(snap, cities)) {
                continue;
            }
            if (doc.getPropertyId() != null) {
                PropertyDocument prop =
                        mongoTemplate.findById(doc.getPropertyId(), PropertyDocument.class);
                if (prop != null && prop.getBuildingName() != null && !prop.getBuildingName().isBlank()) {
                    knownSocietyPoints.putIfAbsent(
                            FuzzyMatcher.normalize(prop.getBuildingName()), snap.coordinates());
                }
            }
        }

        for (ListingDocument doc : allListings) {
            LocationSnapshot snap = doc.getLocationSnapshot();
            if (snap == null) {
                continue;
            }
            boolean hasLocality = snap.localityName() != null && !snap.localityName().isBlank();
            boolean needsRepair =
                    snap.coordinates() == null || (hasLocality && isNearCityCenter(snap, cities));
            if (!needsRepair) {
                continue;
            }

            PropertyDocument prop =
                    doc.getPropertyId() != null
                            ? mongoTemplate.findById(doc.getPropertyId(), PropertyDocument.class)
                            : null;

            GeoJsonPoint repaired =
                    findBestLocalityOrSocietyPoint(doc, prop, snap, localities, knownSocietyPoints);
            if (repaired == null) {
                continue;
            }

            doc.setLocationSnapshot(
                    new LocationSnapshot(
                            snap.countryCode(),
                            snap.stateName(),
                            snap.cityName(),
                            snap.localityName(),
                            snap.postalCode(),
                            repaired));
            mongoTemplate.save(doc);

            if (prop != null) {
                prop.setLocation(repaired);
                mongoTemplate.save(prop);
            }
        }
    }

    private boolean isNearCityCenter(LocationSnapshot snap, List<CityDocument> cities) {
        if (snap.coordinates() == null || snap.cityName() == null) {
            return false;
        }
        double lat = snap.coordinates().getY();
        double lng = snap.coordinates().getX();
        for (CityDocument city : cities) {
            if (city.getCenter() == null) {
                continue;
            }
            if (FuzzyMatcher.scoreAgainst(snap.cityName(), city.getName(), city.getAliases()) >= 0.70) {
                if (Math.abs(lat - city.getCenter().getY()) < 0.0025
                        && Math.abs(lng - city.getCenter().getX()) < 0.0025) {
                    return true;
                }
            }
        }
        return false;
    }

    private GeoJsonPoint findBestLocalityOrSocietyPoint(
            ListingDocument doc,
            PropertyDocument prop,
            LocationSnapshot snap,
            List<LocalityDocument> localities,
            Map<String, GeoJsonPoint> knownSocietyPoints) {
        if (prop != null && prop.getBuildingName() != null) {
            GeoJsonPoint byBuilding =
                    knownSocietyPoints.get(FuzzyMatcher.normalize(prop.getBuildingName()));
            if (byBuilding != null) {
                return byBuilding;
            }
        }
        String normTitle =
                FuzzyMatcher.normalize(
                        (doc.getTitle() != null ? doc.getTitle() : "")
                                + " "
                                + (doc.getDescription() != null ? doc.getDescription() : ""));
        for (Map.Entry<String, GeoJsonPoint> entry : knownSocietyPoints.entrySet()) {
            if (entry.getKey().length() >= 5 && normTitle.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        if (snap.localityName() != null && !snap.localityName().isBlank()) {
            double bestScore = 0.0;
            GeoJsonPoint bestCenter = null;
            for (LocalityDocument loc : localities) {
                if (loc.getCenter() == null) {
                    continue;
                }
                if (snap.cityName() != null
                        && loc.getCityName() != null
                        && !loc.getCityName()
                                .toLowerCase(Locale.ROOT)
                                .equals(snap.cityName().toLowerCase(Locale.ROOT))) {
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
        return null;
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        // Non-destructive repair.
    }
}
