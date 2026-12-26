package com.rentmate.location;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationDtos.LocationType;
import java.util.List;
import org.junit.jupiter.api.Test;

class HttpGeocodingProviderTest {

    @Test
    void parsesGooglePlacesV1LandmarkResponseWithCityNeighborhoodAndCoordinates() {
        String googlePlacesJson =
                """
                {
                  "places": [
                    {
                      "id": "ChIJzWP1mY2TyzsRYEKpnj8dcR0",
                      "formattedAddress": "Sarath City Capital Mall, Kondapur, Whitefields, Gachibowli, Kothaguda, Hyderabad, Telangana 500084",
                      "addressComponents": [
                        { "longText": "Kondapur", "types": ["neighborhood", "political"] },
                        { "longText": "Gachibowli", "types": ["sublocality_level_1", "sublocality", "political"] },
                        { "longText": "Kothaguda", "types": ["locality", "political"] },
                        { "longText": "Telangana", "types": ["administrative_area_level_1", "political"] },
                        { "longText": "500084", "types": ["postal_code"] }
                      ],
                      "location": { "latitude": 17.4577538, "longitude": 78.3632536 },
                      "displayName": { "text": "AMB Cinemas" }
                    }
                  ]
                }
                """;

        List<LocationSuggestionDto> results =
                HttpGeocodingProvider.parseGooglePlacesV1Response(
                        new ObjectMapper(), googlePlacesJson, "amb mall", "IN", 3);

        assertThat(results).hasSize(1);
        LocationSuggestionDto top = results.get(0);
        assertThat(top.type()).isEqualTo(LocationType.GEOCODED_PLACE);
        assertThat(top.name()).isEqualTo("AMB Cinemas");
        assertThat(top.cityName()).isEqualTo("Hyderabad");
        assertThat(top.stateName()).isEqualTo("Telangana");
        assertThat(top.postalCode()).isEqualTo("500084");
        assertThat(top.latitude()).isEqualTo(17.4577538);
        assertThat(top.longitude()).isEqualTo(78.3632536);
        assertThat(top.source()).isEqualTo("GOOGLE_PLACES");
    }
}
