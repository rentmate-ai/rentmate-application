import { aiRequest, apiRequest } from "@/lib/api";
import type {
  AlertDraftSuggestion,
  BrokerageType,
  FurnishingStatus,
  ListingType,
  LocationSuggestion,
  NearbyPlaceSuggestion,
  OccupancyType,
  SearchResults,
  TenantPreference,
} from "@/lib/types";

export interface SearchFilterState {
  locationText: string;
  city: string;
  localities: string;
  q: string;
  latitude: number | null;
  longitude: number | null;
  radiusKm: string;
  listingType: ListingType | "";
  maxRentMajor: string;
  furnishing: FurnishingStatus | "";
  occupancy: OccupancyType | "";
  brokerage: BrokerageType | "";
  tenantPreference: TenantPreference | "";
  amenities: string[];
  sort: string;
}

export const EMPTY_SEARCH_FILTERS: SearchFilterState = {
  locationText: "",
  city: "",
  localities: "",
  q: "",
  latitude: null,
  longitude: null,
  radiusKm: "EXACT",
  listingType: "",
  maxRentMajor: "",
  furnishing: "",
  occupancy: "",
  brokerage: "",
  tenantPreference: "",
  amenities: [],
  sort: "RELEVANCE",
};

const LANDMARK_REGEX =
  /\b(near|nearby|around|close\s+to|next\s+to|opposite|opp\.?|beside|mall|metro|tech\s+park|hospital|signal|circle|campus|station)\b/i;

export function hasLandmarkPhrase(text: string): boolean {
  return LANDMARK_REGEX.test(text);
}

export function buildSearchQueryParams(
  state: SearchFilterState,
  limit = 12,
  cursor?: string | null
): URLSearchParams {
  const useGeoRadius =
    state.latitude != null && state.longitude != null && state.radiusKm !== "EXACT";
  const qs = new URLSearchParams();
  qs.set("country", "IN");

  if (state.city) {
    qs.set("city", state.city);
  } else if (!useGeoRadius && (state.q.trim() || state.locationText.trim())) {
    qs.set("q", (state.q.trim() || state.locationText.trim()));
  }

  if (state.localities.trim()) {
    qs.set("localities", state.localities.trim());
  }
  if (useGeoRadius && state.latitude != null && state.longitude != null) {
    qs.set("latitude", String(state.latitude));
    qs.set("longitude", String(state.longitude));
    qs.set("radiusKm", state.radiusKm);
  }
  if (state.listingType) qs.set("listingType", state.listingType);
  if (state.maxRentMajor) {
    qs.set("currency", "INR");
    qs.set("maxRentMinor", String(Math.round(Number(state.maxRentMajor) * 100)));
  }
  if (state.furnishing) qs.set("furnishing", state.furnishing);
  if (state.occupancy) qs.set("occupancy", state.occupancy);
  if (state.brokerage) qs.set("brokerageType", state.brokerage);
  if (state.tenantPreference && state.tenantPreference !== "ANY") {
    qs.set("tenantPreference", state.tenantPreference);
  }
  if (state.amenities.length > 0) {
    qs.set("amenities", state.amenities.join(","));
  }
  qs.set("sort", state.sort || "RELEVANCE");
  qs.set("limit", String(limit));
  if (cursor) qs.set("cursor", cursor);
  return qs;
}

export function buildExplorePageHref(
  state: SearchFilterState,
  aiPromptText?: string
): string {
  const qs = new URLSearchParams();
  if (state.city) qs.set("city", state.city);
  if (state.localities) qs.set("localities", state.localities);
  if (state.q) qs.set("q", state.q);
  else if (!state.city && !state.localities && state.locationText.trim()) {
    qs.set("q", state.locationText.trim());
  }
  if (aiPromptText && aiPromptText.trim()) {
    qs.set("aiPrompt", aiPromptText.trim());
  }
  if (state.listingType) qs.set("listingType", state.listingType);
  if (state.maxRentMajor) qs.set("maxRentMajor", state.maxRentMajor);
  if (state.furnishing) qs.set("furnishing", state.furnishing);
  if (state.occupancy) qs.set("occupancy", state.occupancy);
  if (state.brokerage) qs.set("brokerageType", state.brokerage);
  if (state.tenantPreference && state.tenantPreference !== "ANY") {
    qs.set("tenantPreference", state.tenantPreference);
  }
  if (state.amenities.length > 0) qs.set("amenities", state.amenities.join(","));
  if (state.latitude != null && state.longitude != null && state.radiusKm !== "EXACT") {
    qs.set("latitude", String(state.latitude));
    qs.set("longitude", String(state.longitude));
    qs.set("radiusKm", state.radiusKm);
  }
  const str = qs.toString();
  return str ? `/search?${str}` : "/search";
}

export async function fetchListingsSearch(qs: URLSearchParams): Promise<{
  data: SearchResults;
  nextCursor: string | null;
}> {
  const baseUrl = process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080";
  const res = await fetch(`${baseUrl}/api/v1/search/listings?${qs.toString()}`);
  const json = await res.json();
  if (!res.ok) {
    throw new Error(json?.error?.message ?? "Search failed.");
  }
  return {
    data: json.data as SearchResults,
    nextCursor: (json.meta?.nextCursor as string | null | undefined) ?? null,
  };
}

export async function resolvePlaceForNearby(
  queryText: string
): Promise<NearbyPlaceSuggestion | null> {
  const trimmed = queryText.trim();
  if (trimmed.length < 2) return null;

  try {
    const suggestions = await apiRequest<LocationSuggestion[]>(
      `/api/v1/search/suggestions?q=${encodeURIComponent(trimmed)}&country=IN&limit=3`,
      { auth: false }
    );
    const geoHit = suggestions.find((s) => s.latitude != null && s.longitude != null);
    if (geoHit) {
      return {
        landmarkLabel: geoHit.label,
        city: geoHit.cityName ?? geoHit.name,
        primaryLocality: geoHit.type === "LOCALITY" ? geoHit.name : null,
        nearbyLocalities: geoHit.type === "LOCALITY" ? [geoHit.name] : [],
        latitude: geoHit.latitude ?? null,
        longitude: geoHit.longitude ?? null,
        suggestedRadiusKm: 5,
        fallbackUsed: false,
        modelUsed: geoHit.source ?? "google-places",
      };
    }
  } catch {
    // fall through to AI landmark resolver
  }

  try {
    const resolved = await aiRequest<NearbyPlaceSuggestion>("/api/v1/ai/locations/resolve-nearby", {
      auth: false,
      method: "POST",
      body: JSON.stringify({ query: trimmed }),
    });
    if (
      resolved &&
      (resolved.latitude != null ||
        resolved.nearbyLocalities.length > 0 ||
        Boolean(resolved.city))
    ) {
      return resolved;
    }
  } catch {
    // ignore
  }
  return null;
}

export async function parsePromptToSearchFilters(
  prompt: string,
  base?: Partial<SearchFilterState>
): Promise<{
  filters: SearchFilterState;
  summaryTags: string[];
  modelUsed: string;
  nearbyNote: string | null;
}> {
  const trimmed = prompt.trim();
  const next: SearchFilterState = {
    ...EMPTY_SEARCH_FILTERS,
    ...(base ?? {}),
    amenities: [...(base?.amenities ?? [])],
  };

  let summaryTags: string[] = [];
  let modelUsed = "ai";
  let nearbyNote: string | null = null;

  try {
    const draft = await aiRequest<AlertDraftSuggestion>("/api/v1/ai/alerts/draft-from-text", {
      method: "POST",
      auth: false,
      body: JSON.stringify({ prompt: trimmed }),
    });
    const f = draft.filters ?? {};
    summaryTags = draft.summaryTags ?? [];
    modelUsed = draft.modelUsed ?? "ai";

    if (typeof f.city === "string" && f.city) next.city = f.city;
    if (Array.isArray(f.localities) && f.localities.length > 0) {
      next.localities = (f.localities as string[]).join(", ");
    }
    if (typeof f.q === "string" && f.q) next.q = f.q;
    if (typeof f.latitude === "number" && typeof f.longitude === "number") {
      next.latitude = f.latitude;
      next.longitude = f.longitude;
      next.radiusKm =
        typeof f.radiusKm === "number" && f.radiusKm > 0
          ? String(Math.round(f.radiusKm))
          : "5";
    }
    if (Array.isArray(f.listingTypes) && f.listingTypes.length > 0) {
      next.listingType = String(f.listingTypes[0]) as ListingType;
    }
    if (typeof f.maxRentMinor === "number" && f.maxRentMinor > 0) {
      next.maxRentMajor = String(Math.round(f.maxRentMinor / 100));
    }
    if (Array.isArray(f.furnishing) && f.furnishing.length > 0) {
      next.furnishing = String(f.furnishing[0]) as FurnishingStatus;
    }
    if (Array.isArray(f.occupancy) && f.occupancy.length > 0) {
      next.occupancy = String(f.occupancy[0]) as OccupancyType;
    }
    if (typeof f.brokerageType === "string" && f.brokerageType) {
      next.brokerage = f.brokerageType as BrokerageType;
    }
    if (typeof f.tenantPreference === "string" && f.tenantPreference) {
      next.tenantPreference = f.tenantPreference as TenantPreference;
    }
    if (Array.isArray(f.amenities) && f.amenities.length > 0) {
      next.amenities = f.amenities.map((a) => String(a));
    }
  } catch {
    // Keep basic fallback query if draft-from-text fails
    next.q = trimmed;
  }

  if (!next.listingType) {
    if (/\b(replacement|replace\s+me|takeover)\b/i.test(trimmed)) next.listingType = "REPLACEMENT";
    else if (/\b(flatmate|roommate)\b/i.test(trimmed)) next.listingType = "ROOMMATE_WANTED";
    else if (/\b(private\s+room|single\s+room)\b/i.test(trimmed)) next.listingType = "PRIVATE_ROOM";
    else if (/\b(shared\s+room|sharing|pg)\b/i.test(trimmed)) next.listingType = "SHARED_ROOM";
  }

  if (!next.tenantPreference) {
    if (/\b(female|girls?|ladies|women)\b/i.test(trimmed)) next.tenantPreference = "FEMALE";
    else if (/\b(male|boys?|gents|men)\b/i.test(trimmed)) next.tenantPreference = "MALE";
    else if (/\bbachelors?\b/i.test(trimmed)) next.tenantPreference = "BACHELORS";
    else if (/\bfamil(?:y|ies)\b/i.test(trimmed)) next.tenantPreference = "FAMILY";
  }

  const hasStructuredFilter = Boolean(
    next.listingType ||
      next.furnishing ||
      next.occupancy ||
      next.brokerage ||
      next.tenantPreference ||
      next.maxRentMajor ||
      next.amenities.length > 0
  );

  const stripCategoryWords = (val: string) =>
    val
      .replace(
        /\b(find|search|show|get|need|want|looking|for|a|an|the|replacement|flatmate|roommate|flat|flats|room|rooms|private|shared|entire|furnished|unfurnished|semi-furnished|occupancy|male|female|bachelors?|family|boys?|girls?|no|zero|brokerage)\b/gi,
        ""
      )
      .replace(/\s+/g, " ")
      .trim();

  if (next.q && hasStructuredFilter) {
    next.q = stripCategoryWords(next.q);
  }

  const nonCategoryRemainder = stripCategoryWords(trimmed);

  // If landmark/nearby phrase present (or unparsed place words exist), try nearby resolver
  if (
    next.latitude == null &&
    (hasLandmarkPhrase(trimmed) || (!next.city && !next.localities && nonCategoryRemainder.length >= 2))
  ) {
    const place = await resolvePlaceForNearby(trimmed);
    if (place?.latitude != null && place.longitude != null) {
      const rad = String(Math.round(place.suggestedRadiusKm || 5));
      next.city = place.city ?? next.city;
      if (!next.localities && place.nearbyLocalities.length > 0) {
        next.localities = place.nearbyLocalities.join(", ");
      }
      next.latitude = place.latitude;
      next.longitude = place.longitude;
      next.radiusKm = rad;
      next.locationText = place.landmarkLabel;
      next.q = "";
      nearbyNote = `Searching within ${rad} km of ${place.landmarkLabel}`;
    } else if (place?.city && place.nearbyLocalities.length > 0) {
      next.city = place.city;
      next.localities = place.nearbyLocalities.join(", ");
      next.locationText = `${place.nearbyLocalities[0]}, ${place.city}`;
      next.q = "";
      nearbyNote = `Searching nearby areas: ${next.localities}`;
    }
  }

  if (next.latitude != null && next.longitude != null && next.q) {
    next.q = "";
  }

  if (!next.locationText) {
    if (next.localities && next.city) {
      const firstLoc = next.localities.split(",")[0]?.trim();
      next.locationText = firstLoc ? `${firstLoc}, ${next.city}` : next.city;
    } else if (next.city) {
      next.locationText = next.city;
    } else if (next.localities) {
      next.locationText = next.localities;
    }
  }

  if (!next.city && !next.localities && next.latitude == null && !next.q && !hasStructuredFilter) {
    next.q = trimmed;
  }

  return { filters: next, summaryTags, modelUsed, nearbyNote };
}
