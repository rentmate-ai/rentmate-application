from typing import Any, Literal, Optional
from pydantic import BaseModel, Field

ListingType = Literal[
    "ENTIRE_PROPERTY",
    "PRIVATE_ROOM",
    "SHARED_ROOM",
    "REPLACEMENT",
    "ROOMMATE_WANTED",
]
PropertyType = Literal["APARTMENT", "HOUSE", "STUDIO", "OTHER"]
BillingPeriodType = Literal["MONTHLY", "WEEKLY", "NIGHTLY"]
FurnishingType = Literal["FURNISHED", "SEMI_FURNISHED", "UNFURNISHED"]
GenderPreferenceType = Literal["ANY", "MALE", "FEMALE", "COED"]
TenantPreferenceType = Literal["ANY", "MALE", "FEMALE", "BACHELORS", "FAMILY"]
DietPreferenceType = Literal["ANY", "VEG_ONLY", "NON_VEG_OK", "EGGETARIAN"]
OccupancyType = Literal["SINGLE", "DOUBLE", "TRIPLE", "ANY"]
BrokerageType = Literal["NO_BROKERAGE", "FIXED", "PERCENTAGE", "DAYS_OF_RENT"]
SortType = Literal[
    "RELEVANCE",
    "NEWEST",
    "PRICE_ASC",
    "PRICE_DESC",
    "RECENTLY_CONFIRMED",
    "NEAREST",
]


class SearchFilters(BaseModel):
    countryCode: str = "IN"
    q: Optional[str] = None
    city: Optional[str] = None
    localities: list[str] = Field(default_factory=list)
    postalCode: Optional[str] = None
    latitude: Optional[float] = None
    longitude: Optional[float] = None
    radiusKm: Optional[float] = None
    listingTypes: list[ListingType] = Field(default_factory=list)
    currency: Optional[str] = None
    minRentMinor: Optional[int] = Field(default=None, ge=0)
    maxRentMinor: Optional[int] = Field(default=None, ge=0)
    furnishing: list[FurnishingType] = Field(default_factory=list)
    occupancy: list[OccupancyType] = Field(default_factory=list)
    amenities: list[str] = Field(default_factory=list)
    brokerageType: Optional[BrokerageType] = None
    tenantPreference: Optional[TenantPreferenceType] = None
    availableFrom: Optional[str] = None
    sort: SortType = "RELEVANCE"


class FilterExtractionResult(BaseModel):
    filters: SearchFilters
    resetFilters: bool = False
    clarificationQuestion: Optional[str] = None
    locationQuery: Optional[str] = None


class ChatTurnResponse(BaseModel):
    conversationId: str
    message: str
    appliedFilters: SearchFilters
    clarificationRequired: Optional[str] = None
    listings: list[dict[str, Any]] = Field(default_factory=list)
    totalMatching: int = 0
    toolUsed: str = "search_listings"
    fallbackUsed: bool = False
    promptVersion: str = "v1.0.0"
    modelUsed: str = "deterministic-fallback"


class CustomAttributeItem(BaseModel):
    label: str = Field(min_length=1, max_length=60)
    value: str = Field(min_length=1, max_length=120)


class ListingDraftSuggestion(BaseModel):
    listingType: ListingType = "PRIVATE_ROOM"
    propertyType: PropertyType = "APARTMENT"
    title: str = ""
    description: str = ""
    cityName: Optional[str] = None
    localityName: Optional[str] = None
    stateName: Optional[str] = None
    postalCode: Optional[str] = None
    publicAddress: Optional[str] = None
    buildingName: Optional[str] = None
    locationUrl: Optional[str] = None
    rentMajor: Optional[int] = Field(default=None, ge=0)
    depositMajor: Optional[int] = Field(default=None, ge=0)
    billingPeriod: BillingPeriodType = "MONTHLY"
    brokerageType: BrokerageType = "NO_BROKERAGE"
    availableFrom: Optional[str] = None
    furnishing: FurnishingType = "FURNISHED"
    occupancyType: OccupancyType = "SINGLE"
    bhk: Optional[str] = None
    amenities: list[str] = Field(default_factory=list)
    setupCostMajor: Optional[int] = Field(default=None, ge=0)
    maintenanceMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    maidAvailable: Optional[bool] = None
    maidCostMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    cookAvailable: Optional[bool] = None
    cookCostMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    otherMonthlyCostsNote: Optional[str] = None
    tenantPreference: Optional[TenantPreferenceType] = None
    genderPreference: Optional[GenderPreferenceType] = None
    dietPreference: Optional[DietPreferenceType] = None
    houseRules: list[str] = Field(default_factory=list)
    customAttributes: list[CustomAttributeItem] = Field(default_factory=list)
    missingFields: list[str] = Field(default_factory=list)
    highlights: list[str] = Field(default_factory=list)
    fallbackUsed: bool = False
    modelUsed: str = "deterministic-fallback"


class AlertDraftSuggestion(BaseModel):
    name: str = "My Search Alert"
    filters: SearchFilters
    summaryTags: list[str] = Field(default_factory=list)
    customPrompt: Optional[str] = None
    notificationEnabled: bool = True
    fallbackUsed: bool = False
    modelUsed: str = "deterministic-fallback"


class NearbyPlaceSuggestion(BaseModel):
    landmarkLabel: str
    city: Optional[str] = None
    primaryLocality: Optional[str] = None
    nearbyLocalities: list[str] = Field(default_factory=list)
    geocoderQuery: Optional[str] = None
    latitude: Optional[float] = None
    longitude: Optional[float] = None
    suggestedRadiusKm: float = 5.0
    fallbackUsed: bool = False
    modelUsed: str = "deterministic-fallback"


class ExtractedExternalPost(BaseModel):
    title: str
    description: str
    listingType: ListingType = "PRIVATE_ROOM"
    propertyType: PropertyType = "APARTMENT"
    cityName: Optional[str] = None
    localityName: Optional[str] = None
    stateName: Optional[str] = None
    rentMajor: Optional[int] = Field(default=None, ge=0)
    depositMajor: Optional[int] = Field(default=None, ge=0)
    setupCostMajor: Optional[int] = Field(default=None, ge=0)
    maintenanceMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    maidAvailable: Optional[bool] = None
    maidCostMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    cookAvailable: Optional[bool] = None
    cookCostMonthlyMajor: Optional[int] = Field(default=None, ge=0)
    bhk: Optional[str] = None
    furnishing: FurnishingType = "SEMI_FURNISHED"
    occupancyType: OccupancyType = "ANY"
    tenantPreference: Optional[TenantPreferenceType] = None
    amenities: list[str] = Field(default_factory=list)
    houseRules: list[str] = Field(default_factory=list)
    availableFrom: Optional[str] = None
    externalPostUrl: Optional[str] = None
    contactPhone: Optional[str] = None
    contactWhatsapp: Optional[str] = None
    contactEmail: Optional[str] = None
    contactName: Optional[str] = None
    contactHandle: Optional[str] = None
    otherContactInfo: Optional[str] = None
    confidence: float = Field(default=0.75, ge=0.0, le=1.0)


class ExternalPostsExtractionResult(BaseModel):
    posts: list[ExtractedExternalPost] = Field(default_factory=list)
    fallbackUsed: bool = False
    modelUsed: str = "deterministic-fallback"
