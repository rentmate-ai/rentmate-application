package com.rentmate.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rentmate.location.LocationDtos.LocationSuggestionDto;
import com.rentmate.location.LocationDtos.LocationType;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;

class LocationSearchServiceTest {

    private CityRepository cityRepository;
    private LocalityRepository localityRepository;
    private GeocodingProvider geocodingProvider;
    private LocationSearchService service;

    @BeforeEach
    void setUp() {
        cityRepository = mock(CityRepository.class);
        localityRepository = mock(LocalityRepository.class);
        geocodingProvider = mock(GeocodingProvider.class);
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);

        when(cityRepository.findByCountryCode("IN"))
                .thenReturn(
                        List.of(
                                new CityDocument(
                                        "in-bengaluru",
                                        "IN",
                                        "Karnataka",
                                        "Bengaluru",
                                        "bengaluru",
                                        List.of("Bangalore", "BLR"),
                                        new GeoJsonPoint(77.5946, 12.9716),
                                        null),
                                new CityDocument(
                                        "in-hyderabad",
                                        "IN",
                                        "Telangana",
                                        "Hyderabad",
                                        "hyderabad",
                                        List.of("Hyd"),
                                        new GeoJsonPoint(78.4867, 17.3850),
                                        null)));

        when(localityRepository.findByCountryCode("IN"))
                .thenReturn(
                        List.of(
                                new LocalityDocument(
                                        "in-hyd-gachibowli",
                                        "IN",
                                        "in-hyderabad",
                                        "Hyderabad",
                                        "Telangana",
                                        "Gachibowli",
                                        "gachibowli",
                                        List.of("Financial District"),
                                        List.of("500032"),
                                        new GeoJsonPoint(78.3489, 17.4401),
                                        null)));

        when(geocodingProvider.suggest(any(), any(), anyInt())).thenReturn(List.of());

        service =
                new LocationSearchService(
                        cityRepository, localityRepository, geocodingProvider, mongoTemplate, false);
    }

    @Test
    void matchesFuzzySpellingAliasAndPinCodeAcrossIndia() {
        // Typo on Bengaluru
        List<LocationSuggestionDto> typoRes = service.suggest("Bengalru", "IN", 5);
        assertThat(typoRes).isNotEmpty();
        assertThat(typoRes.get(0).cityName()).isEqualTo("Bengaluru");

        // Alias match: Bangalore -> Bengaluru
        List<LocationSuggestionDto> aliasRes = service.suggest("Bangalore", "IN", 5);
        assertThat(aliasRes).isNotEmpty();
        assertThat(aliasRes.get(0).cityName()).isEqualTo("Bengaluru");

        // Typo on Gachibowli
        List<LocationSuggestionDto> locTypo = service.suggest("Gachiboli", "IN", 5);
        assertThat(locTypo).isNotEmpty();
        assertThat(locTypo.get(0).name()).isEqualTo("Gachibowli");

        // PIN code match
        List<LocationSuggestionDto> pinRes = service.suggest("500032", "IN", 5);
        assertThat(pinRes).isNotEmpty();
        assertThat(pinRes.get(0).type()).isEqualTo(LocationType.PIN_CODE);
        assertThat(pinRes.get(0).name()).isEqualTo("Gachibowli");
    }

    @Test
    void fallsBackToGeocoderAndCachesUnseededIndianTowns() {
        when(geocodingProvider.suggest(eq("Udupi"), eq("IN"), anyInt()))
                .thenReturn(
                        List.of(
                                new LocationSuggestionDto(
                                        "osm-udupi",
                                        LocationType.CITY,
                                        "Udupi, Karnataka, India",
                                        "Udupi",
                                        "Udupi",
                                        "Karnataka",
                                        "IN",
                                        "576101",
                                        13.3409,
                                        74.7421,
                                        0.74,
                                        "NOMINATIM_GEOCODER")));

        List<LocationSuggestionDto> results = service.suggest("Udupi", "IN", 5);
        assertThat(results).hasSize(1);
        assertThat(results.get(0).cityName()).isEqualTo("Udupi");
        verify(cityRepository).save(any(CityDocument.class));

        List<LocationSuggestionDto> nearResults = service.suggest("near Gachibowli", "IN", 5);
        assertThat(nearResults).isNotEmpty();
        assertThat(nearResults.get(0).name()).isEqualTo("Gachibowli");

        List<LocationSuggestionDto> localityWithCity =
                service.suggest("Financial District, Hyderabad", "IN", 1);
        assertThat(localityWithCity).isNotEmpty();
        assertThat(localityWithCity.get(0).type()).isEqualTo(LocationType.LOCALITY);
        assertThat(localityWithCity.get(0).latitude()).isEqualTo(17.4401);
    }
}
