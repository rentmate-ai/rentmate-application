package com.rentmate.analytics;

import com.rentmate.analytics.AnalyticsDtos.AdminAnalyticsDto;
import com.rentmate.analytics.AnalyticsDtos.DailyTrafficPoint;
import com.rentmate.analytics.AnalyticsDtos.LabelCount;
import com.rentmate.analytics.AnalyticsDtos.QuickVisitorSummary;
import com.rentmate.analytics.AnalyticsDtos.TrackVisitRequest;
import com.rentmate.listing.ListingDocument;
import com.rentmate.listing.ListingEnums.ListingStatus;
import com.rentmate.listing.ListingRepository;
import com.rentmate.user.UserDocument;
import com.rentmate.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

@Service
public class AnalyticsService {

    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");

    private final VisitorEventRepository visitorEventRepository;
    private final UserRepository userRepository;
    private final ListingRepository listingRepository;
    private final MongoTemplate mongoTemplate;

    public AnalyticsService(
            VisitorEventRepository visitorEventRepository,
            UserRepository userRepository,
            ListingRepository listingRepository,
            MongoTemplate mongoTemplate) {
        this.visitorEventRepository = visitorEventRepository;
        this.userRepository = userRepository;
        this.listingRepository = listingRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public void recordVisit(TrackVisitRequest req, String userId) {
        if (req == null || req.visitorId() == null || req.visitorId().isBlank()) {
            return;
        }
        String path = normalizePath(req.path());
        if (path == null || path.startsWith("/admin") || path.startsWith("/_next")) {
            return;
        }
        Instant now = Instant.now();
        VisitorEventDocument doc = new VisitorEventDocument();
        doc.setId(UUID.randomUUID().toString());
        doc.setVisitorId(req.visitorId().trim());
        doc.setSessionId(trimToNull(req.sessionId()));
        doc.setUserId(trimToNull(userId));
        doc.setPath(path);
        doc.setReferrer(trimToNull(req.referrer()));
        doc.setDeviceType(normalizeDevice(req.deviceType()));
        doc.setCountryCode(normalizeCountry(req.countryCode()));
        doc.setDayKey(LocalDate.now(INDIA_ZONE).toString());
        doc.setCreatedAt(now);
        visitorEventRepository.save(doc);
    }

    public QuickVisitorSummary getQuickVisitorSummary() {
        List<VisitorEventDocument> all = visitorEventRepository.findAll();
        String todayKey = LocalDate.now(INDIA_ZONE).toString();
        Set<String> todayUnique = new HashSet<>();
        for (VisitorEventDocument ev : all) {
            if (todayKey.equals(ev.getDayKey()) && ev.getVisitorId() != null) {
                todayUnique.add(ev.getVisitorId());
            }
        }
        return new QuickVisitorSummary(todayUnique.size(), all.size());
    }

    public AdminAnalyticsDto getAdminAnalytics() {
        Instant now = Instant.now();
        Instant sevenDaysAgo = now.minus(7, ChronoUnit.DAYS);
        Instant thirtyDaysAgo = now.minus(30, ChronoUnit.DAYS);
        LocalDate today = LocalDate.now(INDIA_ZONE);
        String todayKey = today.toString();

        List<VisitorEventDocument> allEvents = visitorEventRepository.findAll();
        long totalPageViews = allEvents.size();
        Set<String> allUnique = new HashSet<>();
        long todayPageViews = 0L;
        Set<String> todayUnique = new HashSet<>();
        long last7PageViews = 0L;
        Set<String> last7Unique = new HashSet<>();
        Set<String> last30Unique = new HashSet<>();
        Set<String> signedIn7d = new HashSet<>();
        Set<String> anon7d = new HashSet<>();

        Map<String, List<VisitorEventDocument>> byDay = new HashMap<>();
        Map<String, Long> pathCounts = new HashMap<>();
        Map<String, Long> deviceCounts = new HashMap<>();

        for (VisitorEventDocument ev : allEvents) {
            String vid = ev.getVisitorId();
            if (vid != null && !vid.isBlank()) {
                allUnique.add(vid);
            }
            if (todayKey.equals(ev.getDayKey())) {
                todayPageViews++;
                if (vid != null) {
                    todayUnique.add(vid);
                }
            }
            Instant ts = ev.getCreatedAt();
            if (ts != null && !ts.isBefore(sevenDaysAgo)) {
                last7PageViews++;
                if (vid != null) {
                    last7Unique.add(vid);
                    if (ev.getUserId() != null && !ev.getUserId().isBlank()) {
                        signedIn7d.add(vid);
                    } else {
                        anon7d.add(vid);
                    }
                }
            }
            if (ts != null && !ts.isBefore(thirtyDaysAgo) && vid != null) {
                last30Unique.add(vid);
            }
            if (ev.getDayKey() != null) {
                byDay.computeIfAbsent(ev.getDayKey(), k -> new ArrayList<>()).add(ev);
            }
            String p = ev.getPath() != null ? ev.getPath() : "/";
            pathCounts.merge(p, 1L, Long::sum);
            String dev = normalizeDevice(ev.getDeviceType());
            deviceCounts.merge(dev, 1L, Long::sum);
        }

        // Remove any visitor who signed in during 7d from anonymous count so buckets are mutually exclusive
        anon7d.removeAll(signedIn7d);

        List<DailyTrafficPoint> dailyTraffic = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String dKey = today.minusDays(i).toString();
            List<VisitorEventDocument> dayEvents = byDay.getOrDefault(dKey, List.of());
            long views = dayEvents.size();
            long uniq =
                    dayEvents.stream()
                            .map(VisitorEventDocument::getVisitorId)
                            .filter(v -> v != null && !v.isBlank())
                            .distinct()
                            .count();
            dailyTraffic.add(new DailyTrafficPoint(dKey, views, uniq));
        }

        List<LabelCount> topPages = toSortedLabelCounts(pathCounts, 8);
        List<LabelCount> deviceBreakdown = toSortedLabelCounts(deviceCounts, 5);

        // User & listing growth + breakdown metrics
        List<UserDocument> users = userRepository.findAll();
        long newUsers7d =
                users.stream()
                        .filter(u -> u.getCreatedAt() != null && !u.getCreatedAt().isBefore(sevenDaysAgo))
                        .count();

        List<ListingDocument> listings = listingRepository.findAll();
        long newListings7d =
                listings.stream()
                        .filter(
                                l ->
                                        l.getDeletedAt() == null
                                                && l.getCreatedAt() != null
                                                && !l.getCreatedAt().isBefore(sevenDaysAgo))
                        .count();

        Map<String, Long> cityCounts = new HashMap<>();
        Map<String, Long> categoryCounts = new HashMap<>();
        Map<String, Long> sourceCounts = new HashMap<>();
        for (ListingDocument l : listings) {
            if (l.getDeletedAt() != null || l.getStatus() != ListingStatus.ACTIVE) {
                continue;
            }
            String city =
                    l.getLocationSnapshot() != null && l.getLocationSnapshot().cityName() != null
                            ? l.getLocationSnapshot().cityName()
                            : "Other";
            cityCounts.merge(city, 1L, Long::sum);
            String cat =
                    l.getListingType() != null
                            ? l.getListingType().name().replace('_', ' ')
                            : "OTHER";
            categoryCounts.merge(cat, 1L, Long::sum);
            String src =
                    l.getSourceType() != null
                            ? l.getSourceType().name().replace('_', ' ')
                            : "UNKNOWN";
            sourceCounts.merge(src, 1L, Long::sum);
        }

        long totalInquiries = safeCollectionCount("inquiries");
        long totalChatMessages = safeCollectionCount("listing_chat_messages");
        long activeChatThreads = safeDistinctCount("listing_chat_messages", "threadId");
        long totalSavedFavorites = safeCollectionCount("favorites");
        long totalSavedSearches = safeCollectionCount("saved_searches");

        Double avgRating = null;
        long totalFeedback = 0L;
        try {
            var feedbackCol = mongoTemplate.getCollection("app_feedback");
            List<Document> docs = feedbackCol.find().into(new ArrayList<>());
            totalFeedback = docs.size();
            long ratedCount = 0L;
            double sum = 0.0;
            for (Document d : docs) {
                Object r = d.get("rating");
                if (r instanceof Number num && num.intValue() > 0) {
                    sum += num.doubleValue();
                    ratedCount++;
                }
            }
            if (ratedCount > 0) {
                avgRating = Math.round((sum / ratedCount) * 10.0) / 10.0;
            }
        } catch (Exception ignored) {
        }

        return new AdminAnalyticsDto(
                totalPageViews,
                allUnique.size(),
                todayPageViews,
                todayUnique.size(),
                last7PageViews,
                last7Unique.size(),
                last30Unique.size(),
                signedIn7d.size(),
                anon7d.size(),
                newUsers7d,
                newListings7d,
                totalInquiries,
                totalChatMessages,
                activeChatThreads,
                totalSavedFavorites,
                totalSavedSearches,
                avgRating,
                totalFeedback,
                dailyTraffic,
                topPages,
                deviceBreakdown,
                toSortedLabelCounts(cityCounts, 8),
                toSortedLabelCounts(categoryCounts, 6),
                toSortedLabelCounts(sourceCounts, 6));
    }

    private long safeCollectionCount(String collectionName) {
        try {
            return mongoTemplate.getCollection(collectionName).countDocuments();
        } catch (Exception ex) {
            return 0L;
        }
    }

    private long safeDistinctCount(String collectionName, String field) {
        try {
            List<String> values =
                    mongoTemplate
                            .getCollection(collectionName)
                            .distinct(field, String.class)
                            .into(new ArrayList<>());
            return values.size();
        } catch (Exception ex) {
            return 0L;
        }
    }

    private List<LabelCount> toSortedLabelCounts(Map<String, Long> map, int limit) {
        return map.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .map(e -> new LabelCount(e.getKey(), e.getValue()))
                .toList();
    }

    private String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String p = rawPath.trim();
        int qIdx = p.indexOf('?');
        if (qIdx >= 0) {
            p = p.substring(0, qIdx);
        }
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        if (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        // Collapse dynamic detail UUID segments for cleaner top-pages aggregation
        if (p.startsWith("/listings/") && p.length() > "/listings/".length()) {
            return "/listings/[id]";
        }
        if (p.startsWith("/ai/") && p.length() > "/ai/".length()) {
            return "/ai/[conversation]";
        }
        return p;
    }

    private String normalizeDevice(String raw) {
        if (raw == null || raw.isBlank()) {
            return "DESKTOP";
        }
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if ("MOBILE".equals(up) || "TABLET".equals(up)) {
            return up;
        }
        return "DESKTOP";
    }

    private String normalizeCountry(String raw) {
        if (raw == null || raw.isBlank()) {
            return "IN";
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String val) {
        return val == null || val.isBlank() ? null : val.trim();
    }
}
