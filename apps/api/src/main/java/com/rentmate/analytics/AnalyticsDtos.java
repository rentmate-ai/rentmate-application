package com.rentmate.analytics;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class AnalyticsDtos {

    private AnalyticsDtos() {}

    public record TrackVisitRequest(
            @NotBlank @Size(max = 120) String visitorId,
            @Size(max = 120) String sessionId,
            @NotBlank @Size(max = 300) String path,
            @Size(max = 300) String referrer,
            @Size(max = 32) String deviceType,
            @Size(max = 8) String countryCode) {}

    public record DailyTrafficPoint(String date, long pageViews, long uniqueVisitors) {}

    public record LabelCount(String label, long count) {}

    public record QuickVisitorSummary(long todayUniqueVisitors, long totalPageViews) {}

    public record AdminAnalyticsDto(
            long totalPageViews,
            long uniqueVisitors,
            long todayPageViews,
            long todayUniqueVisitors,
            long last7DaysPageViews,
            long last7DaysUniqueVisitors,
            long last30DaysUniqueVisitors,
            long signedInVisitors7d,
            long anonymousVisitors7d,
            long newUsersLast7Days,
            long newListingsLast7Days,
            long totalInquiries,
            long totalChatMessages,
            long activeChatThreads,
            long totalSavedFavorites,
            long totalSavedSearches,
            Double averageAppRating,
            long totalAppFeedback,
            List<DailyTrafficPoint> dailyTraffic,
            List<LabelCount> topPages,
            List<LabelCount> deviceBreakdown,
            List<LabelCount> listingsByCity,
            List<LabelCount> listingsByCategory,
            List<LabelCount> listingsBySource) {}
}
