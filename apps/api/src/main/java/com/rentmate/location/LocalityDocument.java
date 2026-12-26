package com.rentmate.location;

import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "localities")
public class LocalityDocument {

    @Id private String id;
    private String countryCode;
    private String cityId;
    private String cityName;
    private String stateName;
    private String name;
    private String normalizedName;
    private List<String> aliases;
    private List<String> postalCodes;
    private GeoJsonPoint center;
    private String providerPlaceId;

    public LocalityDocument() {}

    public LocalityDocument(
            String id,
            String countryCode,
            String cityId,
            String cityName,
            String stateName,
            String name,
            String normalizedName,
            List<String> aliases,
            List<String> postalCodes,
            GeoJsonPoint center,
            String providerPlaceId) {
        this.id = id;
        this.countryCode = countryCode;
        this.cityId = cityId;
        this.cityName = cityName;
        this.stateName = stateName;
        this.name = name;
        this.normalizedName = normalizedName;
        this.aliases = aliases;
        this.postalCodes = postalCodes;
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

    public String getCityId() {
        return cityId;
    }

    public void setCityId(String cityId) {
        this.cityId = cityId;
    }

    public String getCityName() {
        return cityName;
    }

    public void setCityName(String cityName) {
        this.cityName = cityName;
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

    public List<String> getPostalCodes() {
        return postalCodes;
    }

    public void setPostalCodes(List<String> postalCodes) {
        this.postalCodes = postalCodes;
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
