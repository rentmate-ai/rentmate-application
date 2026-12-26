package com.rentmate.location;

import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import java.util.List;

public interface GeocodingProvider {
    List<LocationSuggestionDto> suggest(String query, String countryCode, int limit);
}
