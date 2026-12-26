package com.rentmate.location;

import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "cities")
public class CityDocument {

    @Id private String id;
    private String countryCode;
    private String stateName;
    private String name;
    private String normalizedName;
    private List<String> aliases;
    private GeoJsonPoint center;
    private String providerPlaceId;

    public CityDocument() {}

    public CityDocument(
            String id,
            String countryCode,
            String stateName,
            String name,
            String normalizedName,
            List<String> aliases,
            GeoJsonPoint center,
            String providerPlaceId) {
        this.id = id;
        this.countryCode = countryCode;
        this.stateName = stateName;
        this.name = name;
        this.normalizedName = normalizedName;
        this.aliases = aliases;
        this.center = center;
        this.providerPlaceId = providerPlaceId;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public String getStateName() {
        return stateName;
    }

    public void setStateName(String stateName) {
        this.stateName = stateName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public void setNormalizedName(String normalizedName) {
        this.normalizedName = normalizedName;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public void setAliases(List<String> aliases) {
        this.aliases = aliases;
    }

    public GeoJsonPoint getCenter() {
        return center;
    }

    public void setCenter(GeoJsonPoint center) {
        this.center = center;
    }

    public String getProviderPlaceId() {
        return providerPlaceId;
    }

    public void setProviderPlaceId(String providerPlaceId) {
        this.providerPlaceId = providerPlaceId;
    }
}
