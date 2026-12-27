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
  brokerageType?: BrokerageType | null;
  tenantPreference?: TenantPreference | null;
  bhk?: string | null;
  allInMonthlyMinor?: number | null;
  moveInTotalMinor?: number | null;
  distanceKm?: number | null;
}

export interface MapPinItem {
  id: string;
  title: string;
  listingType: ListingType;
  rentMinor: number;
  currency: string;
  latitude: number;
  longitude: number;
  cityName?: string | null;
  localityName?: string | null;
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

export interface ReviewItem {
  id: string;
  listingId: string;
  authorUserId: string;
  authorDisplayName: string;
  rating?: number | null;
  comment: string;
  createdAt: string;
}

export interface ListingReviewsResponse {
  averageRating?: number | null;
  totalReviews: number;
  totalComments: number;
  items: ReviewItem[];
}

export type UserStatus = "PENDING_VERIFICATION" | "ACTIVE" | "SUSPENDED" | "DELETED";
export type ModerationStatus = string;
export type SourceType = string;

export interface AdminOverview {
  totalUsers: number;
  activeUsers: number;
  blockedUsers: number;
  totalListings: number;
  activeListings: number;
  blockedListings: number;
  pendingReviewListings: number;
  openReports: number;
  totalReviews: number;
  registeredSources: number;
  todayUniqueVisitors?: number;
  totalPageViews?: number;
}

export interface DailyTrafficPoint {
  date: string;
  pageViews: number;
  uniqueVisitors: number;
}

export interface AnalyticsLabelCount {
  label: string;
  count: number;
}

export interface AdminAnalytics {
  totalPageViews: number;
  uniqueVisitors: number;
  todayPageViews: number;
  todayUniqueVisitors: number;
  last7DaysPageViews: number;
  last7DaysUniqueVisitors: number;
  last30DaysUniqueVisitors: number;
  signedInVisitors7d: number;
  anonymousVisitors7d: number;
  newUsersLast7Days: number;
  newListingsLast7Days: number;
  totalInquiries: number;
  totalChatMessages: number;
  activeChatThreads: number;
  totalSavedFavorites: number;
  totalSavedSearches: number;
  averageAppRating?: number | null;
  totalAppFeedback: number;
  dailyTraffic: DailyTrafficPoint[];
  topPages: AnalyticsLabelCount[];
  deviceBreakdown: AnalyticsLabelCount[];
  listingsByCity: AnalyticsLabelCount[];
  listingsByCategory: AnalyticsLabelCount[];
  listingsBySource: AnalyticsLabelCount[];
}

export interface AdminUserDetail {
  id: string;
  email: string;
  displayName: string;
  phoneE164?: string | null;
  status: UserStatus;
  roles: string[];
  countryCode: string;
  city?: string | null;
  emailVerified: boolean;
  lastLoginAt?: string | null;
  createdAt: string;
  blockedReason?: string | null;
  blockedAt?: string | null;
  blockedBy?: string | null;
  listingsCount: number;
  activeListingsCount: number;
  reportsAgainstCount: number;
}

export interface AdminListingDetail {
  id: string;
  title: string;
  listingType: ListingType;
  status: ListingStatus;
  moderationStatus: ModerationStatus;
  sourceType: SourceType;
  rentMinor: number;
  currency: string;
  cityName?: string | null;
  localityName?: string | null;
  ownerUserId?: string | null;
  ownerDisplayName: string;
  ownerEmail?: string | null;
  ownerStatus?: UserStatus | null;
  reportCount: number;
  reviewCount: number;
  publishedAt?: string | null;
  createdAt: string;
  updatedAt: string;
  primaryImageUrl?: string | null;
}

export interface AdminReviewDetail {
  id: string;
  listingId: string;
  listingTitle: string;
  authorUserId: string;
  authorDisplayName: string;
  rating?: number | null;
  comment: string;
  status: string;
  createdAt: string;
}

export interface AuditEventItem {
  id: string;
  actorUserId?: string | null;
  action: string;
  resourceType: string;
  resourceId?: string | null;
  metadata?: Record<string, unknown>;
  createdAt: string;
}

export type AppFeedbackCategory =
  | "GENERAL"
  | "FEATURE_REQUEST"
  | "BUG_REPORT"
  | "UI_UX"
  | "SEARCH_AI";

export interface AppFeedbackItem {
  id: string;
  authorUserId: string;
  authorDisplayName: string;
  rating?: number | null;
  category: AppFeedbackCategory | string;
  title?: string | null;
  comment: string;
  createdAt: string;
}

export interface AppFeedbackListResponse {
  averageRating?: number | null;
  totalRatings: number;
  totalFeedback: number;
  items: AppFeedbackItem[];
}

export interface AdminSourceView {
  provider: {
    id: string;
    providerCode: string;
    displayName: string;
    providerType: string;
    targetSourceType?: string;
    enabled: boolean;
    minimumIntervalSeconds: number;
    autoPublishConfidenceThreshold: number;
    feedUrl?: string | null;
    termsUrl?: string | null;
    ownerAdminUserId?: string | null;
    aiExtractionEnabled?: boolean;
    lastRunAt?: string | null;
    nextRunAt?: string | null;
  };
  connection?: {
    status: string;
    lastSuccessAt?: string | null;
    lastErrorCode?: string | null;
    consecutiveFailures?: number;
  } | null;
}

export interface AdminIngestionRun {
  id: string;
  providerId: string;
  providerCode: string;
  status: string;
  recordsFetched: number;
  recordsCreated: number;
  recordsUpdated: number;
  recordsSkipped: number;
  recordsFailed: number;
  startedAt: string;
  finishedAt?: string | null;
  errorSummary?: Record<string, unknown> | null;
}

export interface ListingChatMessage {
  id: string;
  threadId: string;
  listingId: string;
  senderUserId: string;
  senderDisplayName: string;
  body: string;
  createdAt: string;
}

export interface ListingChatThread {
  threadId: string;
  listingId: string;
  listingTitle: string;
  ownerUserId: string;
  ownerDisplayName: string;
  seekerUserId: string;
  seekerDisplayName: string;
  unreadCount: number;
  lastMessagePreview?: string | null;
  lastMessageAt?: string | null;
  messages: ListingChatMessage[];
}
