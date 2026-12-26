export interface ApiMeta {
  requestId: string;
  nextCursor?: string | null;
}

export interface ApiResponse<T> {
  data: T;
  meta: ApiMeta;
}

export interface ApiErrorBody {
  code: string;
  message: string;
  fieldErrors?: Record<string, string>;
  requestId: string;
}

export type UserRole = "SEEKER" | "OWNER" | "TENANT" | "BROKER" | "ADMIN" | "DATA_OPS";

export interface AuthUserSummary {
  id: string;
  email: string;
  displayName: string;
  status: string;
  roles: UserRole[];
  emailVerified: boolean;
  countryCode: string;
  city?: string | null;
}

export interface AuthTokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: AuthUserSummary;
}

export interface UserProfile {
  id: string;
  email: string;
  displayName: string;
  avatarObjectKey?: string | null;
  status: string;
  roles: UserRole[];
  preferredLocale: string;
  countryCode: string;
  city?: string | null;
  timezone: string;
  contactPreference: string;
  emailVerified: boolean;
  phoneVerified: boolean;
  createdAt: string;
}

export type ListingType =
  | "ENTIRE_PROPERTY"
  | "PRIVATE_ROOM"
  | "SHARED_ROOM"
  | "REPLACEMENT"
  | "ROOMMATE_WANTED";

export type PropertyType = "APARTMENT" | "HOUSE" | "STUDIO" | "OTHER";
export type ListingStatus =
  | "DRAFT"
  | "PENDING_REVIEW"
  | "ACTIVE"
  | "PAUSED"
  | "RENTED"
  | "EXPIRED"
  | "REJECTED"
  | "REMOVED";

export type BillingPeriod = "MONTHLY" | "WEEKLY" | "NIGHTLY" | "OTHER";
export type BrokerageType = "NO_BROKERAGE" | "FIXED" | "PERCENTAGE" | "DAYS_OF_RENT";
export type FurnishingStatus = "FURNISHED" | "SEMI_FURNISHED" | "UNFURNISHED";
export type OccupancyType = "SINGLE" | "DOUBLE" | "TRIPLE" | "ANY";
export type ContactVisibility = "INQUIRY_ONLY" | "AUTHENTICATED_USERS" | "MASKED";

export interface ListingImage {
  id: string;
  objectKey: string;
  url: string;
  contentType: string;
  width?: number | null;
  height?: number | null;
  position: number;
  moderationStatus: string;
}

export interface ListingSummary {
  id: string;
  listingType: ListingType;
  title: string;
  status: ListingStatus;
  sourceType: string;
  rentMinor: number;
  currency: string;
  billingPeriod: BillingPeriod;
  countryCode?: string | null;
  cityName?: string | null;
  localityName?: string | null;
  furnishing?: FurnishingStatus | null;
  occupancyType?: OccupancyType | null;
  availableFrom?: string | null;
  primaryImageUrl?: string | null;
  lastConfirmedAt?: string | null;
  lastSeenAt?: string | null;
  sourceAttribution?: {
    providerCode?: string;
    providerName?: string;
    sourceUrl?: string;
  } | null;
  publishedAt?: string | null;
}

export interface ListingDetail {
  id: string;
  propertyId: string;
  ownerUserId: string;
  ownerDisplayName?: string | null;
  listingType: ListingType;
  propertyType: PropertyType;
  title: string;
  description?: string | null;
  status: ListingStatus;
  sourceType: string;
  moderationStatus: string;
  rentMinor: number;
  currency: string;
  billingPeriod: BillingPeriod;
  depositMinor?: number | null;
  depositCurrency?: string | null;
  brokerageType?: BrokerageType | null;
  brokerageAmountMinor?: number | null;
  availableFrom?: string | null;
  leaseMinMonths?: number | null;
  leaseMaxMonths?: number | null;
  occupancyType?: OccupancyType | null;
  availableBeds?: number | null;
  roomCount?: number | null;
  bedroomCount?: number | null;
  bathroomCount?: number | null;
  areaValue?: number | null;
  areaUnit?: string | null;
  furnishing?: FurnishingStatus | null;
  petPolicy?: string | null;
  houseRules: string[];
  amenities: string[];
  regionalAttributes: Record<string, unknown>;
  contactVisibility: ContactVisibility;
  location: {
    countryCode: string;
    stateName?: string | null;
    cityName: string;
    localityName?: string | null;
    postalCode?: string | null;
    latitude?: number | null;
    longitude?: number | null;
    publicAddress?: string | null;
  };
  privateAddress?: string | null;
  buildingName?: string | null;
  images: ListingImage[];
  publishedAt?: string | null;
  expiresAt?: string | null;
  lastConfirmedAt?: string | null;
  lastSeenAt?: string | null;
  sourceAttribution?: {
    providerCode?: string;
    providerName?: string;
    sourceUrl?: string;
    termsUrl?: string;
  } | null;
  createdAt: string;
  updatedAt: string;
}

export interface PresignImageResponse {
  imageId: string;
  objectKey: string;
  uploadUrl: string;
  publicUrl: string;
  expiresInSeconds: number;
}

export interface LocationSuggestion {
  id: string;
  type: "CITY" | "LOCALITY" | "PIN_CODE" | "GEOCODED_PLACE";
  label: string;
  name: string;
  cityName?: string | null;
  stateName?: string | null;
  countryCode: string;
  postalCode?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  score: number;
  source: string;
}

export interface SearchResults {
  items: ListingSummary[];
  totalMatching: number;
}

export interface FacetBucket {
  key: string;
  count: number;
}

export interface SearchFacets {
  totalActive: number;
  listingTypes: FacetBucket[];
  furnishing: FacetBucket[];
  cities: FacetBucket[];
  brokerageTypes: FacetBucket[];
}

export interface FavoriteItem {
  favoriteId: string;
  listingId: string;
  available: boolean;
  savedAt: string;
  listing?: ListingSummary | null;
}

export interface SavedSearch {
  id: string;
  name: string;
  customPrompt?: string | null;
  filters: Record<string, unknown>;
  notificationEnabled: boolean;
  lastMatchedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AlertDraftSuggestion {
  name: string;
  filters: Record<string, unknown>;
  summaryTags: string[];
  customPrompt?: string | null;
  notificationEnabled: boolean;
  fallbackUsed: boolean;
  modelUsed: string;
}

export interface NearbyPlaceSuggestion {
  landmarkLabel: string;
  city?: string | null;
  primaryLocality?: string | null;
  nearbyLocalities: string[];
  geocoderQuery?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  suggestedRadiusKm: number;
  fallbackUsed: boolean;
  modelUsed: string;
}

export interface RecommendedListing {
  listing: ListingSummary;
  matchReasons: string[];
  exploration: boolean;
}

export interface CompareListingsResponse {
  listings: ListingDetail[];
  summary: Record<string, unknown>;
}

export interface CustomAttributeItem {
  label: string;
  value: string;
}

export type GenderPreference = "ANY" | "MALE" | "FEMALE" | "COED";
export type TenantPreference = "ANY" | "MALE" | "FEMALE" | "BACHELORS" | "FAMILY";
export type DietPreference = "ANY" | "VEG_ONLY" | "NON_VEG_OK" | "EGGETARIAN";

export interface ListingDraftSuggestion {
  listingType: ListingType;
  propertyType: PropertyType;
  title: string;
  description: string;
  cityName?: string | null;
  localityName?: string | null;
  stateName?: string | null;
  postalCode?: string | null;
  publicAddress?: string | null;
  buildingName?: string | null;
  locationUrl?: string | null;
  rentMajor?: number | null;
  depositMajor?: number | null;
  billingPeriod: BillingPeriod;
  brokerageType: BrokerageType;
  availableFrom?: string | null;
  furnishing: FurnishingStatus;
  occupancyType: OccupancyType;
  bhk?: string | null;
  amenities: string[];
  setupCostMajor?: number | null;
  maintenanceMonthlyMajor?: number | null;
  maidAvailable?: boolean | null;
  maidCostMonthlyMajor?: number | null;
  cookAvailable?: boolean | null;
  cookCostMonthlyMajor?: number | null;
  otherMonthlyCostsNote?: string | null;
  tenantPreference?: TenantPreference | null;
  genderPreference?: GenderPreference | null;
  dietPreference?: DietPreference | null;
  houseRules?: string[];
  customAttributes?: CustomAttributeItem[];
  missingFields: string[];
  highlights: string[];
  fallbackUsed: boolean;
  modelUsed: string;
}
