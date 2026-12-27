package com.rentmate.search;

import com.rentmate.common.exception.BadRequestException;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingDtos.ListingDetailDto;
import com.rentmate.listing.ListingDtos.ListingSummaryDto;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingEnums.ListingType;
import com.rentmate.listing.ListingService;
import com.rentmate.property.PropertyDocument;
import com.rentmate.property.PropertyRepository;
import com.rentmate.search.SearchDtos.CompareListingsDto;
import com.rentmate.search.SearchDtos.FacetBucket;
import com.rentmate.search.SearchDtos.MapPinDto;
import com.rentmate.search.SearchDtos.SearchFacetsDto;
import com.rentmate.search.SearchDtos.SearchFilter;
import com.rentmate.search.SearchDtos.SearchResultsDto;
import com.rentmate.search.SearchDtos.SearchSort;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.geo.Box;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.FacetOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

    private static final double EARTH_RADIUS_KM = 6378.1;
    private static final Set<String> LOCATION_NOISE_WORDS =
            Set.of(
                    "find",
                    "search",
                    "show",
                    "need",
                    "want",
                    "looking",
                    "in",
                    "at",
                    "near",
                    "nearby",
                    "around",
                    "flat",
                    "flats",
                    "room",
                    "rooms",
                    "house",
                    "apartment",
                    "apartments",
                    "apt",
                    "apts",
                    "society",
                    "socienty",
                    "socity",
                    "residency",
                    "enclave",
                    "towers",
                    "tower",
                    "complex",
                    "colony",
                    "for",
                    "with",
                    "the",
                    "me",
                    "chahiye");

    private final MongoTemplate mongoTemplate;
    private final ListingService listingService;
    private final PropertyRepository propertyRepository;

    public SearchService(
            MongoTemplate mongoTemplate,
            ListingService listingService,
            PropertyRepository propertyRepository) {
        this.listingService = listingService;
        this.mongoTemplate = mongoTemplate;
        this.propertyRepository = propertyRepository;
    }

    public SearchPageResult searchListings(SearchFilter rawFilter, String cursor, int limit) {
        SearchFilter filter = normalizeAndValidate(rawFilter);
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        int offset = decodeCursor(cursor);

        Criteria criteria = buildHardCriteria(filter);
        long total = mongoTemplate.count(Query.query(criteria), ListingDocument.class);

        Query query = Query.query(criteria);
        query.with(resolveSort(filter.sort()));
        boolean needsPreferenceOrGeoRank =
                (filter.latitude() != null && filter.longitude() != null
                                && (filter.sort() == SearchSort.NEAREST
                                        || filter.sort() == SearchSort.RELEVANCE))
                        || filter.tenantPreference() != null;

        List<ListingDocument> docs;
        boolean hasNext;
        List<ListingDocument> pageDocs;
        if (needsPreferenceOrGeoRank && offset == 0) {
            int rankFetchLimit = Math.min(Math.max(safeLimit * 3, 50), 100);
            query.limit(rankFetchLimit + 1);
            List<ListingDocument> fetched = mongoTemplate.find(query, ListingDocument.class);
            hasNext = total > safeLimit || fetched.size() > safeLimit;
            docs = sortByPreferenceAndDistance(fetched, filter);
            pageDocs = docs.size() > safeLimit ? docs.subList(0, safeLimit) : docs;
        } else {
            query.skip(offset);
            query.limit(safeLimit + 1);
            docs = mongoTemplate.find(query, ListingDocument.class);
            hasNext = docs.size() > safeLimit;
            pageDocs = hasNext ? docs.subList(0, safeLimit) : docs;
        }

        boolean hasGeoTarget = filter.latitude() != null && filter.longitude() != null;
        List<ListingSummaryDto> items =
                pageDocs.stream()
                        .map(
                                doc -> {
                                    ListingSummaryDto dto = listingService.toSummaryDto(doc);
                                    if (hasGeoTarget) {
                                        double dist =
                                                distanceKm(
                                                        doc,
                                                        filter.latitude(),
                                                        filter.longitude());
                                        if (dist < Double.MAX_VALUE) {
                                            double rounded = Math.round(dist * 10.0) / 10.0;
                                            return dto.withDistanceKm(rounded);
                                        }
                                    }
                                    return dto;
                                })
                        .toList();
        String nextCursor = hasNext ? encodeCursor(offset + safeLimit) : null;

        return new SearchPageResult(new SearchResultsDto(items, total, filter), nextCursor);
    }

    public SearchFacetsDto getFacets(SearchFilter rawFilter) {
        SearchFilter filter = normalizeAndValidate(rawFilter);
        Criteria criteria = buildHardCriteria(filter);

        FacetOperation facet =
                Aggregation.facet(
                                Aggregation.group("listingType").count().as("count"),
                                Aggregation.sort(Sort.Direction.DESC, "count"))
                        .as("listingTypes")
                        .and(
                                Aggregation.group("furnishing").count().as("count"),
                                Aggregation.sort(Sort.Direction.DESC, "count"))
                        .as("furnishing")
                        .and(
                                Aggregation.group("locationSnapshot.cityName").count().as("count"),
                                Aggregation.sort(Sort.Direction.DESC, "count"),
                                Aggregation.limit(15))
                        .as("cities")
                        .and(
                                Aggregation.group("brokerageType").count().as("count"),
                                Aggregation.sort(Sort.Direction.DESC, "count"))
                        .as("brokerageTypes");

        Aggregation agg = Aggregation.newAggregation(Aggregation.match(criteria), facet);
        Document raw =
                mongoTemplate
                        .aggregate(agg, "listings", Document.class)
                        .getUniqueMappedResult();

        long total = mongoTemplate.count(Query.query(criteria), ListingDocument.class);
        if (raw == null) {
            return new SearchFacetsDto(total, List.of(), List.of(), List.of(), List.of());
        }
        return new SearchFacetsDto(
                total,
                extractBuckets(raw.getList("listingTypes", Document.class)),
                extractBuckets(raw.getList("furnishing", Document.class)),
                extractBuckets(raw.getList("cities", Document.class)),
                extractBuckets(raw.getList("brokerageTypes", Document.class)));
    }

    public List<MapPinDto> searchMap(SearchFilter rawFilter, int limit) {
        SearchFilter filter = normalizeAndValidate(rawFilter);
        Criteria criteria = buildHardCriteria(filter);
        criteria.and("locationSnapshot.coordinates").ne(null);

        Query query = Query.query(criteria);
        query.limit(Math.min(Math.max(limit, 1), 100));
        return mongoTemplate.find(query, ListingDocument.class).stream()
                .filter(
                        doc ->
                                doc.getLocationSnapshot() != null
                                        && doc.getLocationSnapshot().coordinates() != null)
                .map(
                        doc -> {
                            var snap = doc.getLocationSnapshot();
                            return new MapPinDto(
                                    doc.getId(),
                                    doc.getTitle(),
                                    doc.getListingType(),
                                    doc.getRentMinor(),
                                    doc.getCurrency(),
                                    snap.coordinates().getY(),
                                    snap.coordinates().getX(),
                                    snap.cityName(),
                                    snap.localityName());
                        })
                .toList();
    }

    public List<ListingSummaryDto> findSimilar(String listingId, int limit) {
        ListingDocument source = listingService.loadNonDeletedListing(listingId);
        int safeLimit = Math.min(Math.max(limit, 1), 12);

        Criteria criteria =
                Criteria.where("status")
                        .is(ListingStatus.ACTIVE)
                        .and("deletedAt")
                        .is(null)
                        .and("_id")
                        .ne(listingId)
                        .and("listingType")
                        .is(source.getListingType())
                        .and("currency")
                        .is(source.getCurrency());

        if (source.getLocationSnapshot() != null
                && source.getLocationSnapshot().cityName() != null) {
            criteria.and("locationSnapshot.cityName")
                    .regex("^" + Pattern.quote(source.getLocationSnapshot().cityName()) + "$", "i");
        }
        if (source.getRentMinor() != null && source.getRentMinor() > 0) {
            long minBand = Math.round(source.getRentMinor() * 0.65);
            long maxBand = Math.round(source.getRentMinor() * 1.35);
            criteria.and("rentMinor").gte(minBand).lte(maxBand);
        }

        Query query =
                Query.query(criteria)
                        .with(Sort.by(Sort.Direction.DESC, "publishedAt"))
                        .limit(safeLimit);

        return mongoTemplate.find(query, ListingDocument.class).stream()
                .map(listingService::toSummaryDto)
                .toList();
    }

    public CompareListingsDto compareListings(List<String> listingIds) {
        if (listingIds == null || listingIds.isEmpty() || listingIds.size() > 4) {
            throw new BadRequestException(
                    "INVALID_COMPARE_COUNT", "Select between 1 and 4 listings to compare.");
        }
        List<ListingDetailDto> details = new ArrayList<>();
        for (String id : listingIds) {
            ListingDocument doc = listingService.loadNonDeletedListing(id.trim());
            if (doc.getStatus() != ListingStatus.ACTIVE) {
                throw new BadRequestException(
                        "LISTING_UNAVAILABLE", "Listing " + id + " is not currently active.");
            }
            PropertyDocument prop = propertyRepository.findById(doc.getPropertyId()).orElseThrow();
            details.add(listingService.toDetailDto(doc, prop, false));
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("count", details.size());
        summary.put(
                "currencies",
                details.stream().map(ListingDetailDto::currency).distinct().toList());
        return new CompareListingsDto(details, summary);
    }

    public SearchFilter normalizeAndValidate(SearchFilter raw) {
        if (raw == null) {
            return new SearchFilter(
                    null, "IN", null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null,
                    SearchSort.RELEVANCE);
        }
        if ((raw.minRentMinor() != null || raw.maxRentMinor() != null)
                && (raw.currency() == null || raw.currency().isBlank())) {
            throw new BadRequestException(
                    "CURRENCY_REQUIRED",
                    "Explicit currency (e.g. INR) is required when filtering by rent amount.");
        }
        if (raw.minRentMinor() != null
                && raw.maxRentMinor() != null
                && raw.minRentMinor() > raw.maxRentMinor()) {
            throw new BadRequestException(
                    "INVALID_RENT_RANGE", "minRentMinor cannot exceed maxRentMinor.");
        }
        if ((raw.latitude() != null) != (raw.longitude() != null)) {
            throw new BadRequestException(
                    "INVALID_COORDINATES", "Both latitude and longitude must be provided together.");
        }

        String cc =
                raw.countryCode() != null && !raw.countryCode().isBlank()
                        ? raw.countryCode().trim().toUpperCase(Locale.ROOT)
                        : "IN";
        String currency =
                raw.currency() != null && !raw.currency().isBlank()
                        ? raw.currency().trim().toUpperCase(Locale.ROOT)
                        : null;
        String tenantPref = normalizeTenantPreference(raw.tenantPreference());

        return new SearchFilter(
                trimToNull(raw.q()),
                cc,
                trimToNull(raw.city()),
                cleanList(raw.localities()),
                trimToNull(raw.postalCode()),
                raw.latitude(),
                raw.longitude(),
                raw.radiusKm(),
                raw.swLat(),
                raw.swLng(),
                raw.neLat(),
                raw.neLng(),
                raw.listingTypes(),
                raw.propertyTypes(),
                currency,
                raw.minRentMinor(),
                raw.maxRentMinor(),
                raw.billingPeriod(),
                raw.availableFrom(),
                raw.furnishing(),
                raw.occupancy(),
                cleanList(raw.amenities()),
                raw.brokerageType(),
                raw.sourceType(),
                tenantPref,
                raw.sort() != null ? raw.sort() : SearchSort.RELEVANCE);
    }

    public Criteria buildHardCriteria(SearchFilter f) {
        List<Criteria> all = new ArrayList<>();
        all.add(Criteria.where("status").is(ListingStatus.ACTIVE));
        all.add(Criteria.where("deletedAt").is(null));
        all.add(freshWithinTwoMonthsCriteria());

        if (f.countryCode() != null) {
            all.add(Criteria.where("locationSnapshot.countryCode").is(f.countryCode()));
        }
        if (f.city() != null) {
            all.add(
                    Criteria.where("locationSnapshot.cityName")
                            .regex(Pattern.quote(f.city()), "i"));
        }

        boolean hasGeoCircle = f.latitude() != null && f.longitude() != null;
        boolean hasLocalities = f.localities() != null && !f.localities().isEmpty();
        if (hasGeoCircle && hasLocalities) {
            double radius = f.radiusKm() != null && f.radiusKm() > 0 ? Math.min(f.radiusKm(), 100.0) : 10.0;
            Circle circle =
                    new Circle(
                            new Point(f.longitude(), f.latitude()),
                            new Distance(radius / EARTH_RADIUS_KM, Metrics.NEUTRAL));
            Criteria geoCrit = Criteria.where("locationSnapshot.coordinates").withinSphere(circle);
            List<Criteria> locOrs =
                    f.localities().stream()
                            .map(this::buildLocalityOrSocietyCriteria)
                            .toList();
            all.add(new Criteria().orOperator(geoCrit, new Criteria().orOperator(locOrs)));
        } else if (hasGeoCircle) {
            double radius = f.radiusKm() != null && f.radiusKm() > 0 ? Math.min(f.radiusKm(), 100.0) : 10.0;
            Circle circle =
                    new Circle(
                            new Point(f.longitude(), f.latitude()),
                            new Distance(radius / EARTH_RADIUS_KM, Metrics.NEUTRAL));
            all.add(Criteria.where("locationSnapshot.coordinates").withinSphere(circle));
        } else if (hasLocalities) {
            List<Criteria> locOrs =
                    f.localities().stream()
                            .map(this::buildLocalityOrSocietyCriteria)
                            .toList();
            all.add(new Criteria().orOperator(locOrs));
        }

        if (f.postalCode() != null) {
            all.add(Criteria.where("locationSnapshot.postalCode").is(f.postalCode()));
        }
        if (f.q() != null) {
            all.add(buildFreeTextCriteria(f.q()));
        }
        if (f.swLat() != null
                && f.swLng() != null
                && f.neLat() != null
                && f.neLng() != null) {
            Box box =
                    new Box(
                            new Point(f.swLng(), f.swLat()),
                            new Point(f.neLng(), f.neLat()));
            all.add(Criteria.where("locationSnapshot.coordinates").within(box));
        }
        if (f.listingTypes() != null && !f.listingTypes().isEmpty()) {
            all.add(Criteria.where("listingType").in(f.listingTypes()));
        }
        if (f.currency() != null) {
            all.add(Criteria.where("currency").is(f.currency()));
        }
        if (f.minRentMinor() != null || f.maxRentMinor() != null) {
            Criteria rentCrit = Criteria.where("rentMinor");
            if (f.minRentMinor() != null) rentCrit.gte(f.minRentMinor());
            if (f.maxRentMinor() != null) rentCrit.lte(f.maxRentMinor());
            all.add(rentCrit);
        }
        if (f.billingPeriod() != null) {
            all.add(Criteria.where("billingPeriod").is(f.billingPeriod()));
        }
        if (f.availableFrom() != null) {
            all.add(
                    new Criteria()
                            .orOperator(
                                    Criteria.where("availableFrom").is(null),
                                    Criteria.where("availableFrom").lte(f.availableFrom())));
        }
        if (f.furnishing() != null && !f.furnishing().isEmpty()) {
            all.add(Criteria.where("furnishing").in(f.furnishing()));
        }
        if (f.occupancy() != null && !f.occupancy().isEmpty()) {
            all.add(Criteria.where("occupancyType").in(f.occupancy()));
        }
        if (f.amenities() != null && !f.amenities().isEmpty()) {
            all.add(Criteria.where("amenities").all(f.amenities()));
        }
        if (f.brokerageType() != null) {
            all.add(Criteria.where("brokerageType").is(f.brokerageType()));
        }
        if (f.sourceType() != null) {
            all.add(Criteria.where("sourceType").is(f.sourceType()));
        }
        if (f.tenantPreference() != null) {
            all.add(buildTenantPreferenceCriteria(f.tenantPreference()));
        }

        return new Criteria().andOperator(all);
    }

    private Sort resolveSort(SearchSort sort) {
        return switch (sort) {
            case PRICE_ASC -> Sort.by(Sort.Order.asc("rentMinor"), Sort.Order.desc("publishedAt"));
            case PRICE_DESC -> Sort.by(Sort.Order.desc("rentMinor"), Sort.Order.desc("publishedAt"));
            case RECENTLY_CONFIRMED ->
                    Sort.by(Sort.Order.desc("lastConfirmedAt"), Sort.Order.desc("publishedAt"));
            case NEWEST, RELEVANCE, NEAREST ->
                    Sort.by(Sort.Order.desc("publishedAt"), Sort.Order.desc("lastConfirmedAt"));
        };
    }

    private String normalizeTenantPreference(String rawPref) {
        if (rawPref == null || rawPref.isBlank()) {
            return null;
        }
        String norm = rawPref.trim().toUpperCase(Locale.ROOT);
        if ("ANY".equals(norm)) {
            return null;
        }
        return norm;
    }

    private Criteria buildTenantPreferenceCriteria(String pref) {
        List<String> allowedPrefs =
                switch (pref) {
                    case "MALE" -> List.of("MALE", "ANY", "BACHELORS");
                    case "FEMALE" -> List.of("FEMALE", "ANY");
                    case "BACHELORS" -> List.of("BACHELORS", "MALE", "FEMALE", "ANY");
                    case "FAMILY" -> List.of("FAMILY", "ANY");
                    default -> List.of(pref, "ANY");
                };

        Criteria structuredMatch =
                new Criteria()
                        .orOperator(
                                Criteria.where("regionalAttributes.tenantPreference").in(allowedPrefs),
                                Criteria.where("regionalAttributes.genderPreference")
                                        .in(
                                                "MALE".equals(pref)
                                                        ? List.of("MALE", "ANY", "COED")
                                                        : "FEMALE".equals(pref)
                                                                ? List.of("FEMALE", "ANY", "COED")
                                                                : allowedPrefs));

        List<Criteria> untaggedGuards = new ArrayList<>();
        untaggedGuards.add(Criteria.where("regionalAttributes.tenantPreference").is(null));
        untaggedGuards.add(Criteria.where("regionalAttributes.genderPreference").is(null));
        if ("MALE".equals(pref)) {
            String femaleOnlyRegex =
                    "\\b(?:female|girls?|ladies|women)\\s+(?:only|flatmate|roommate|replacement|occupancy|preferred|required|pg)\\b"
                            + "|\\b(?:only|for|need|looking\\s+for)\\s+(?:a\\s+)?(?:female|girls?|ladies|women)\\b";
            untaggedGuards.add(Criteria.where("title").not().regex(femaleOnlyRegex, "i"));
            untaggedGuards.add(Criteria.where("description").not().regex(femaleOnlyRegex, "i"));
        } else if ("FEMALE".equals(pref)) {
            String maleOnlyRegex =
                    "\\b(?:male|boys?|men)\\s+(?:only|flatmate|roommate|replacement|occupancy|preferred|required)\\b"
                            + "|\\b(?:only|for|need|looking\\s+for)\\s+(?:a\\s+)?(?:male|boys?)\\b";
            untaggedGuards.add(Criteria.where("title").not().regex(maleOnlyRegex, "i"));
            untaggedGuards.add(Criteria.where("description").not().regex(maleOnlyRegex, "i"));
        }
        Criteria untaggedFallback = new Criteria().andOperator(untaggedGuards);
        return new Criteria().orOperator(structuredMatch, untaggedFallback);
    }

    private List<ListingDocument> sortByPreferenceAndDistance(
            List<ListingDocument> docs, SearchFilter filter) {
        if (docs.size() <= 1) {
            return docs;
        }
        String wantedPref = filter.tenantPreference();
        boolean hasGeo = filter.latitude() != null && filter.longitude() != null;
        return docs.stream()
                .sorted(
                        (a, b) -> {
                            if (wantedPref != null) {
                                int pa = preferenceMatchRank(a, wantedPref);
                                int pb = preferenceMatchRank(b, wantedPref);
                                if (pa != pb) {
                                    return Integer.compare(pa, pb);
                                }
                            }
                            if (hasGeo) {
                                double da = distanceKm(a, filter.latitude(), filter.longitude());
                                double db = distanceKm(b, filter.latitude(), filter.longitude());
                                int cmp = Double.compare(da, db);
                                if (cmp != 0) {
                                    return cmp;
                                }
                            }
                            Instant ia = a.getPublishedAt() != null ? a.getPublishedAt() : Instant.EPOCH;
                            Instant ib = b.getPublishedAt() != null ? b.getPublishedAt() : Instant.EPOCH;
                            return ib.compareTo(ia);
                        })
                .toList();
    }

    private int preferenceMatchRank(ListingDocument doc, String wantedPref) {
        Map<String, Object> reg = doc.getRegionalAttributes();
        if (reg != null) {
            Object tp = reg.get("tenantPreference");
            Object gp = reg.get("genderPreference");
            if (wantedPref.equalsIgnoreCase(String.valueOf(tp))
                    || wantedPref.equalsIgnoreCase(String.valueOf(gp))) {
                return 0;
            }
        }
        String text =
                ((doc.getTitle() != null ? doc.getTitle() : "")
                                + " "
                                + (doc.getDescription() != null ? doc.getDescription() : ""))
                        .toLowerCase(Locale.ROOT);
        if (("MALE".equals(wantedPref) && text.matches(".*\\b(male|boys?)\\b.*"))
                || ("FEMALE".equals(wantedPref) && text.matches(".*\\b(female|girls?)\\b.*"))
                || ("BACHELORS".equals(wantedPref) && text.contains("bachelor"))
                || ("FAMILY".equals(wantedPref) && text.contains("family"))) {
            return 1;
        }
        return 2;
    }

    private double distanceKm(ListingDocument doc, double targetLat, double targetLng) {
        if (doc.getLocationSnapshot() == null || doc.getLocationSnapshot().coordinates() == null) {
            return Double.MAX_VALUE;
        }
        double lat = doc.getLocationSnapshot().coordinates().getY();
        double lng = doc.getLocationSnapshot().coordinates().getX();
        double dLat = Math.toRadians(lat - targetLat);
        double dLng = Math.toRadians(lng - targetLng);
        double sinLat = Math.sin(dLat / 2);
        double sinLng = Math.sin(dLng / 2);
        double a =
                sinLat * sinLat
                        + Math.cos(Math.toRadians(targetLat))
                                * Math.cos(Math.toRadians(lat))
                                * sinLng
                                * sinLng;
        return 2 * EARTH_RADIUS_KM * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private List<FacetBucket> extractBuckets(List<Document> docs) {
        if (docs == null) {
            return List.of();
        }
        List<FacetBucket> out = new ArrayList<>();
        for (Document doc : docs) {
            Object id = doc.get("_id");
            if (id != null) {
                Number count = doc.get("count", Number.class);
                out.add(new FacetBucket(id.toString(), count != null ? count.longValue() : 0L));
            }
        }
        return out;
    }

    private int decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return 0;
        }
        try {
            String decoded =
                    new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int offset = Integer.parseInt(decoded);
            return Math.max(0, offset);
        } catch (Exception ex) {
            throw new BadRequestException("INVALID_CURSOR", "Pagination cursor is invalid.");
        }
    }

    private String encodeCursor(int offset) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(String.valueOf(offset).getBytes(StandardCharsets.UTF_8));
    }

    private List<String> cleanList(List<String> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        List<String> cleaned =
                list.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        return cleaned.isEmpty() ? null : cleaned;
    }

    public static Criteria freshWithinTwoMonthsCriteria() {
        Instant twoMonthsAgo = ZonedDateTime.now(ZoneOffset.UTC).minusMonths(2).toInstant();
        LocalDate twoMonthsAgoDate = LocalDate.now(ZoneOffset.UTC).minusMonths(2);
        Criteria recentPostTimestamp =
                new Criteria()
                        .orOperator(
                                Criteria.where("lastConfirmedAt").gte(twoMonthsAgo),
                                Criteria.where("lastSeenAt").gte(twoMonthsAgo),
                                Criteria.where("publishedAt").gte(twoMonthsAgo),
                                new Criteria()
                                        .andOperator(
                                                Criteria.where("lastConfirmedAt").is(null),
                                                Criteria.where("lastSeenAt").is(null),
                                                Criteria.where("publishedAt").is(null),
                                                Criteria.where("createdAt").gte(twoMonthsAgo)));
        Criteria recentAvailabilityDate =
                new Criteria()
                        .orOperator(
                                Criteria.where("availableFrom").is(null),
                                Criteria.where("availableFrom").gte(twoMonthsAgoDate));
        return new Criteria().andOperator(recentPostTimestamp, recentAvailabilityDate);
    }

    private Criteria buildLocalityOrSocietyCriteria(String rawLocality) {
        List<String> tokens = extractSearchTokens(rawLocality);
        if (tokens.isEmpty()) {
            return matchLocationFields(rawLocality, false);
        }
        if (tokens.size() == 1) {
            return matchLocationFields(tokens.get(0), false);
        }
        List<Criteria> perToken = tokens.stream().map(t -> matchLocationFields(t, false)).toList();
        return new Criteria().andOperator(perToken);
    }

    private Criteria buildFreeTextCriteria(String rawQuery) {
        List<String> tokens = extractSearchTokens(rawQuery);
        if (tokens.isEmpty()) {
            return matchLocationFields(rawQuery, true);
        }
        if (tokens.size() == 1) {
            return matchLocationFields(tokens.get(0), true);
        }
        List<Criteria> perToken = tokens.stream().map(t -> matchLocationFields(t, true)).toList();
        return new Criteria().andOperator(perToken);
    }

    private Criteria matchLocationFields(String term, boolean includeCity) {
        String quoted = Pattern.quote(term);
        List<Criteria> ors = new ArrayList<>();
        ors.add(Criteria.where("locationSnapshot.localityName").regex(quoted, "i"));
        ors.add(Criteria.where("locationSnapshot.publicAddress").regex(quoted, "i"));
        ors.add(Criteria.where("locationSnapshot.postalCode").regex(quoted, "i"));
        ors.add(Criteria.where("buildingName").regex(quoted, "i"));
        ors.add(Criteria.where("title").regex(quoted, "i"));
        ors.add(Criteria.where("description").regex(quoted, "i"));
        ors.add(Criteria.where("regionalAttributes.customAttributes.value").regex(quoted, "i"));
        if (includeCity) {
            ors.add(Criteria.where("locationSnapshot.cityName").regex(quoted, "i"));
            if ("replacement".equalsIgnoreCase(term)) {
                ors.add(Criteria.where("listingType").is(ListingType.REPLACEMENT));
            } else if ("flatmate".equalsIgnoreCase(term) || "roommate".equalsIgnoreCase(term)) {
                ors.add(Criteria.where("listingType").is(ListingType.ROOMMATE_WANTED));
            }
        }
        return new Criteria().orOperator(ors);
    }

    private List<String> extractSearchTokens(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String part : raw.trim().split("[\\s,;]+")) {
            String clean = part.replaceAll("[^a-zA-Z0-9\\-]", "");
            if (clean.length() < 2) {
                continue;
            }
            if (!LOCATION_NOISE_WORDS.contains(clean.toLowerCase(Locale.ROOT))) {
                tokens.add(clean);
            }
        }
        return tokens;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record SearchPageResult(SearchResultsDto results, String nextCursor) {}
}
