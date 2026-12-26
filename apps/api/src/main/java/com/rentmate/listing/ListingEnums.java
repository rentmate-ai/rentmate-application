package com.rentmate.listing;

public final class ListingEnums {

    private ListingEnums() {}

    public enum ListingType {
        ENTIRE_PROPERTY,
        PRIVATE_ROOM,
        SHARED_ROOM,
        REPLACEMENT,
        ROOMMATE_WANTED
    }

    public enum ListingStatus {
        DRAFT,
        PENDING_REVIEW,
        ACTIVE,
        PAUSED,
        RENTED,
        EXPIRED,
        REJECTED,
        REMOVED
    }

    public enum SourceType {
        USER_POSTED,
        PARTNER_FEED,
        PUBLIC_FEED,
        USER_SUBMITTED_LINK
    }

    public enum BillingPeriod {
        MONTHLY,
        WEEKLY,
        NIGHTLY,
        OTHER
    }

    public enum BrokerageType {
        NO_BROKERAGE,
        FIXED,
        PERCENTAGE,
        DAYS_OF_RENT
    }

    public enum FurnishingStatus {
        FURNISHED,
        SEMI_FURNISHED,
        UNFURNISHED
    }

    public enum OccupancyType {
        SINGLE,
        DOUBLE,
        TRIPLE,
        ANY
    }

    public enum ContactVisibility {
        INQUIRY_ONLY,
        AUTHENTICATED_USERS,
        MASKED
    }

    public enum ModerationStatus {
        PENDING,
        APPROVED,
        FLAGGED,
        REJECTED
    }
}
