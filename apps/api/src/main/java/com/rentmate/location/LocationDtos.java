package com.rentmate.location;

public final class LocationDtos {

    private LocationDtos() {}

    public enum LocationType {
        CITY,
        LOCALITY,
        PIN_CODE,
        GEOCODED_PLACE
    }

    public record LocationSuggestionDto(
            String id,
            LocationType type,
            String label,
            String name,
            String cityName,
            String stateName,
            String countryCode,
            String postalCode,
            Double latitude,
            Double longitude,
            double score,
            String source) {}
}
