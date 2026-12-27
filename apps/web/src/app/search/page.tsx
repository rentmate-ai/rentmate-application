"use client";

import Link from "next/link";
import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { ClientOnly } from "@/components/ClientOnly";
import { ListingCard, ListingCardSkeleton } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import { OpenStreetMapPanel } from "@/components/OpenStreetMapPanel";
import { VoiceSearchButton } from "@/components/VoiceSearchButton";
import { ApiClientError, apiRequest, getStoredUser } from "@/lib/api";
import {
  buildSearchQueryParams,
  fetchListingsSearch,
  hasLandmarkPhrase,
  parsePromptToSearchFilters,
  resolvePlaceForNearby,
  type SearchFilterState,
} from "@/lib/aiSearchFilters";
import { useFavorites } from "@/lib/useFavorites";
import type {
  BrokerageType,
  FurnishingStatus,
  ListingSummary,
  ListingType,
  LocationSuggestion,
  MapPinItem,
  NearbyPlaceSuggestion,
  OccupancyType,
  SearchFacets,
  TenantPreference,
} from "@/lib/types";

const CATEGORY_PILLS: { value: ListingType | ""; label: string }[] = [
  { value: "", label: "All Types" },
  { value: "PRIVATE_ROOM", label: "Private Room" },
  { value: "ENTIRE_PROPERTY", label: "Entire Place" },
  { value: "REPLACEMENT", label: "Replacement" },
  { value: "ROOMMATE_WANTED", label: "Flatmate" },
  { value: "SHARED_ROOM", label: "Shared Room" },
];

const BUDGET_PRESETS = [
  { value: "10000", label: "Under ₹10k" },
  { value: "15000", label: "Under ₹15k" },
  { value: "25000", label: "Under ₹25k" },
  { value: "40000", label: "Under ₹40k" },
];

const AI_EXPLORE_EXAMPLES = [
  "Private room near AMB Mall under 25k",
  "Furnished 2BHK in Hyderabad no brokerage",
  "Flatmate replacement in Bengaluru under 18k",
];

function SearchPageContent() {
  const params = useSearchParams();
  const initialLat = params.get("latitude");
  const initialLng = params.get("longitude");
  const initialAmenities = params.get("amenities");

  const initialCity = params.get("city") ?? "";
  const initialLocalities = params.get("localities") ?? "";
  const initialLocationLabel =
    initialLocalities && initialCity
      ? `${initialLocalities}, ${initialCity}`
      : initialLocalities || initialCity;

  const [locationText, setLocationText] = useState(initialLocationLabel);
  const [city, setCity] = useState(initialCity);
  const [localities, setLocalities] = useState(initialLocalities);
  const [qText, setQText] = useState(params.get("q") ?? "");
  const [latitude, setLatitude] = useState<number | null>(initialLat ? Number(initialLat) : null);
  const [longitude, setLongitude] = useState<number | null>(initialLng ? Number(initialLng) : null);
  const [radiusKm, setRadiusKm] = useState(params.get("radiusKm") ?? "EXACT");

  const [listingType, setListingType] = useState<ListingType | "">(
    (params.get("listingType") as ListingType) ?? ""
  );
  const [maxRentMajor, setMaxRentMajor] = useState(params.get("maxRentMajor") ?? "");
  const [furnishing, setFurnishing] = useState<FurnishingStatus | "">(
    (params.get("furnishing") as FurnishingStatus) ?? ""
  );
  const [occupancy, setOccupancy] = useState<OccupancyType | "">(
    (params.get("occupancy") as OccupancyType) ?? ""
  );
  const [brokerage, setBrokerage] = useState<BrokerageType | "">(
    (params.get("brokerageType") as BrokerageType) ?? ""
  );
  const [tenantPreference, setTenantPreference] = useState<TenantPreference | "">(
    (params.get("tenantPreference") as TenantPreference) ?? ""
  );
  const [amenities, setAmenities] = useState<string[]>(
    initialAmenities ? initialAmenities.split(",").filter(Boolean) : []
  );
  const [sort, setSort] = useState("RELEVANCE");

  const [aiPrompt, setAiPrompt] = useState(params.get("aiPrompt") ?? "");
  const [aiSearching, setAiSearching] = useState(false);
  const [aiAppliedTags, setAiAppliedTags] = useState<string[]>([]);
  const [aiAppliedModel, setAiAppliedModel] = useState<string | null>(null);

  const [items, setItems] = useState<ListingSummary[]>([]);
  const [totalMatching, setTotalMatching] = useState(0);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [facets, setFacets] = useState<SearchFacets | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [nearbyNote, setNearbyNote] = useState<string | null>(null);

  const [compareIds, setCompareIds] = useState<string[]>([]);
  const [viewMode, setViewMode] = useState<"LIST" | "SPLIT">("LIST");
  const [showAllInCost, setShowAllInCost] = useState(false);
  const [mapPins, setMapPins] = useState<MapPinItem[]>([]);
  const [lastQueryString, setLastQueryString] = useState("");
  const { savedIds, toggleFavorite, feedback: favFeedback, clearFeedback } = useFavorites();
  const [savedBanner, setSavedBanner] = useState<string | null>(null);

  function buildFilterState(overrides?: Partial<SearchFilterState>): SearchFilterState {
    return {
      locationText: overrides?.locationText !== undefined ? overrides.locationText : locationText,
      city: overrides?.city !== undefined ? overrides.city : city,
      localities: overrides?.localities !== undefined ? overrides.localities : localities,
      q: overrides?.q !== undefined ? overrides.q : qText,
      latitude: overrides?.latitude !== undefined ? overrides.latitude : latitude,
      longitude: overrides?.longitude !== undefined ? overrides.longitude : longitude,
      radiusKm: overrides?.radiusKm !== undefined ? overrides.radiusKm : radiusKm,
      listingType: overrides?.listingType !== undefined ? overrides.listingType : listingType,
      maxRentMajor: overrides?.maxRentMajor !== undefined ? overrides.maxRentMajor : maxRentMajor,
      furnishing: overrides?.furnishing !== undefined ? overrides.furnishing : furnishing,
      occupancy: overrides?.occupancy !== undefined ? overrides.occupancy : occupancy,
      brokerage: overrides?.brokerage !== undefined ? overrides.brokerage : brokerage,
      tenantPreference:
        overrides?.tenantPreference !== undefined ? overrides.tenantPreference : tenantPreference,
      amenities: overrides?.amenities !== undefined ? overrides.amenities : amenities,
      sort: overrides?.sort !== undefined ? overrides.sort : sort,
    };
  }

  async function runSearch(
    append = false,
    cursor?: string | null,
    overrides?: Partial<SearchFilterState>
  ) {
    setLoading(true);
    setError(null);
    if (!append) {
      setNearbyNote(null);
    }
    try {
      const state = buildFilterState(overrides);
      const curLocText = state.locationText.trim();
      const isProximityPhrase = hasLandmarkPhrase(curLocText);

      let effectiveState: SearchFilterState = { ...state };
      let resolvedLandmark: NearbyPlaceSuggestion | null = null;

      if (
        !append &&
        !cursor &&
        curLocText &&
        state.latitude == null &&
        (isProximityPhrase || state.radiusKm !== "EXACT")
      ) {
        resolvedLandmark = await resolvePlaceForNearby(curLocText);
        if (resolvedLandmark?.latitude != null && resolvedLandmark?.longitude != null) {
          const nextRad =
            state.radiusKm !== "EXACT"
              ? state.radiusKm
              : String(Math.round(resolvedLandmark.suggestedRadiusKm || 5));
          const nearbyLocs =
            resolvedLandmark.nearbyLocalities.length > 0
              ? resolvedLandmark.nearbyLocalities.join(", ")
              : effectiveState.localities;
          setCity(resolvedLandmark.city ?? "");
          if (nearbyLocs) setLocalities(nearbyLocs);
          setLatitude(resolvedLandmark.latitude);
          setLongitude(resolvedLandmark.longitude);
          setRadiusKm(nextRad);
          effectiveState = {
            ...effectiveState,
            city: resolvedLandmark.city ?? "",
            localities: nearbyLocs,
            latitude: resolvedLandmark.latitude,
            longitude: resolvedLandmark.longitude,
            radiusKm: nextRad,
          };
          setNearbyNote(
            `Showing listings within ${nextRad} km of ${resolvedLandmark.landmarkLabel}`
          );
        } else if (resolvedLandmark?.city && resolvedLandmark.nearbyLocalities.length > 0) {
          const locs = resolvedLandmark.nearbyLocalities.join(", ");
          setCity(resolvedLandmark.city);
          setLocalities(locs);
          effectiveState = {
            ...effectiveState,
            city: resolvedLandmark.city,
            localities: locs,
          };
          setNearbyNote(
            `Showing listings in nearby areas of ${resolvedLandmark.landmarkLabel} (${locs})`
          );
        }
      }

      let qs = buildSearchQueryParams(effectiveState, 12, cursor);
      let result = await fetchListingsSearch(qs);

      if (
        !append &&
        !cursor &&
        result.data.totalMatching === 0 &&
        (curLocText || effectiveState.city)
      ) {
        const place =
          resolvedLandmark ?? (curLocText ? await resolvePlaceForNearby(curLocText) : null);
        if (place?.latitude != null && place?.longitude != null) {
          const fallbackRadius = effectiveState.radiusKm === "5" ? "10" : "25";
          const geoState: SearchFilterState = {
            ...effectiveState,
            city: place.city ?? effectiveState.city,
            latitude: place.latitude,
            longitude: place.longitude,
            radiusKm: fallbackRadius,
          };
          const geoQs = buildSearchQueryParams(geoState, 12, null);
          const geoResult = await fetchListingsSearch(geoQs);
          if (geoResult.data.totalMatching > 0) {
            qs = geoQs;
            result = geoResult;
            setCity(place.city ?? "");
            setLatitude(place.latitude);
            setLongitude(place.longitude);
            setRadiusKm(fallbackRadius);
            setNearbyNote(
              `No exact matches for "${curLocText || effectiveState.city}"; showing listings within ${fallbackRadius} km of ${place.landmarkLabel}`
            );
          } else if (place.city && place.nearbyLocalities.length > 0) {
            const areaState: SearchFilterState = {
              ...effectiveState,
              city: place.city,
              localities: place.nearbyLocalities.join(", "),
              latitude: null,
              longitude: null,
              radiusKm: "EXACT",
            };
            const areaQs = buildSearchQueryParams(areaState, 12, null);
            const areaResult = await fetchListingsSearch(areaQs);
            if (areaResult.data.totalMatching > 0) {
              qs = areaQs;
              result = areaResult;
              setNearbyNote(
                `Showing listings in areas near ${place.landmarkLabel}: ${place.nearbyLocalities.join(", ")}`
              );
            }
          }
        }
      } else if (
        !append &&
        effectiveState.latitude != null &&
        effectiveState.radiusKm !== "EXACT" &&
        !resolvedLandmark &&
        curLocText
      ) {
        setNearbyNote(`Showing listings within ${effectiveState.radiusKm} km of ${curLocText}`);
      }

      setItems((prev) => (append ? [...prev, ...result.data.items] : result.data.items));
      setTotalMatching(result.data.totalMatching);
      setNextCursor(result.nextCursor);
      setLastQueryString(qs.toString());

      if (!append) {
        apiRequest<SearchFacets>(`/api/v1/search/facets?${qs.toString()}`, { auth: false })
          .then(setFacets)
          .catch(() => setFacets(null));
        if (viewMode === "SPLIT") {
          apiRequest<MapPinItem[]>(`/api/v1/search/map?${qs.toString()}`, { auth: false })
            .then(setMapPins)
            .catch(() => setMapPins([]));
        }
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Search failed.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    const initialAiPrompt = params.get("aiPrompt");
    const hasStructuredFromUrl = Boolean(
      params.get("city") ||
        params.get("localities") ||
        params.get("latitude") ||
        params.get("q") ||
        params.get("listingType") ||
        params.get("maxRentMajor") ||
        params.get("tenantPreference")
    );
    if (initialAiPrompt && initialAiPrompt.trim().length >= 3 && !hasStructuredFromUrl) {
      void handleAiSearch(undefined, initialAiPrompt);
    } else {
      void runSearch(false, null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleAiSearch(e?: React.FormEvent, overridePrompt?: string) {
    if (e) e.preventDefault();
    const promptToUse = (overridePrompt ?? aiPrompt).trim();
    if (promptToUse.length < 2) return;

    if (overridePrompt !== undefined) {
      setAiPrompt(overridePrompt);
    }
    setAiSearching(true);
    setError(null);
    setAiAppliedTags([]);
    try {
      const parsed = await parsePromptToSearchFilters(promptToUse);
      const f = parsed.filters;
      setLocationText(f.locationText);
      setCity(f.city);
      setLocalities(f.localities);
      setQText(f.q);
      setLatitude(f.latitude);
      setLongitude(f.longitude);
      setRadiusKm(f.radiusKm);
      setListingType(f.listingType);
      setMaxRentMajor(f.maxRentMajor);
      setFurnishing(f.furnishing);
      setOccupancy(f.occupancy);
      setBrokerage(f.brokerage);
      setTenantPreference(f.tenantPreference);
      setAmenities(f.amenities);
      setSort(f.sort);
      setAiAppliedTags(parsed.summaryTags);
      setAiAppliedModel(parsed.modelUsed);

      await runSearch(false, null, f);
      if (parsed.nearbyNote) {
        setNearbyNote(parsed.nearbyNote);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "AI search failed.");
    } finally {
      setAiSearching(false);
    }
  }

  function handleLocationSelect(s: LocationSuggestion) {
    const nextCity = s.cityName ?? s.name;
    const nextLocalities = s.type === "LOCALITY" ? s.name : "";
    const nextLat = s.latitude ?? null;
    const nextLng = s.longitude ?? null;
    const nextRadius =
      s.type === "GEOCODED_PLACE" && nextLat != null && nextLng != null ? "5" : "EXACT";
    setLocationText(s.label);
    setCity(nextCity);
    setLocalities(nextLocalities);
    setQText("");
    setLatitude(nextLat);
    setLongitude(nextLng);
    setRadiusKm(nextRadius);
    void runSearch(false, null, {
      city: nextCity,
      localities: nextLocalities,
      q: "",
      locationText: s.label,
      latitude: nextLat,
      longitude: nextLng,
      radiusKm: nextRadius,
    });
  }

  function resetAllFilters() {
    setAiPrompt("");
    setAiAppliedTags([]);
    setAiAppliedModel(null);
    setLocationText("");
    setCity("");
    setLocalities("");
    setQText("");
    setLatitude(null);
    setLongitude(null);
    setRadiusKm("EXACT");
    setNearbyNote(null);
    setListingType("");
    setMaxRentMajor("");
    setFurnishing("");
    setOccupancy("");
    setBrokerage("");
    setTenantPreference("");
    setAmenities([]);
    setSort("RELEVANCE");
    void runSearch(false, null, {
      city: "",
      localities: "",
      q: "",
      locationText: "",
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
    });
  }

  async function handleSaveSearch() {
    if (!getStoredUser()) {
      setSavedBanner("Please sign in to save searches.");
      return;
    }
    setSavedBanner(null);
    const name = `${city || locationText || "All India"} rentals`;
    try {
      await apiRequest("/api/v1/saved-searches", {
        method: "POST",
        body: JSON.stringify({
          name,
          customPrompt: aiPrompt.trim() || null,
          notificationEnabled: true,
          filters: {
            countryCode: "IN",
            city: city || null,
            localities: localities ? [localities] : null,
            q: qText || null,
            listingTypes: listingType ? [listingType] : null,
            currency: maxRentMajor ? "INR" : null,
            maxRentMinor: maxRentMajor ? Math.round(Number(maxRentMajor) * 100) : null,
            furnishing: furnishing ? [furnishing] : null,
            occupancy: occupancy ? [occupancy] : null,
            amenities,
            brokerageType: brokerage || null,
            tenantPreference: tenantPreference || null,
            sort,
          },
        }),
      });
      setSavedBanner("Saved search created with instant alerts enabled.");
    } catch (err) {
      setSavedBanner(err instanceof ApiClientError ? err.message : "Could not save search.");
    }
  }

  function toggleCompare(id: string) {
    setCompareIds((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : prev.length < 4 ? [...prev, id] : prev
    );
  }

  const hasActiveFilters = Boolean(
    city ||
      locationText ||
      qText ||
      listingType ||
      maxRentMajor ||
      furnishing ||
      occupancy ||
      brokerage ||
      tenantPreference ||
      amenities.length > 0
  );

  return (
    <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-8">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 sm:text-2xl">Explore Rentals Across India</h1>
          <p className="text-xs text-slate-500">
            Search in natural language with AI or filter interactively by locality, category, budget, furnishing, and zero brokerage.
          </p>
        </div>
        <Link
          href="/ai"
          className="rounded-xl border border-indigo-200 bg-indigo-50 px-3.5 py-2 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
        >
          💬 Full AI Copilot Chat
        </Link>
      </div>

      <ClientOnly>
        <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {/* Search with AI bar */}
          <form
            onSubmit={(e) => void handleAiSearch(e)}
            className="rounded-xl border border-indigo-100 bg-gradient-to-r from-indigo-50/80 via-white to-violet-50/70 p-3.5"
          >
            <div className="flex flex-col gap-2.5 sm:flex-row sm:items-center">
              <div className="flex-1">
                <label className="mb-1 block text-[11px] font-bold uppercase tracking-wide text-indigo-700">
                  ✨ Search with AI (Auto-applies filters &amp; shows properties below)
                </label>
                <input
                  type="text"
                  aria-label="Search properties with AI"
                  placeholder="e.g. Furnished private room near AMB Mall Hyderabad under 25k zero brokerage..."
                  value={aiPrompt}
                  onChange={(e) => setAiPrompt(e.target.value)}
                  className="w-full rounded-xl border border-indigo-200 bg-white px-3.5 py-2 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-100"
                />
              </div>
              <div className="flex items-center gap-2 sm:self-end">
                <VoiceSearchButton
                  disabled={aiSearching}
                  onTranscript={(spoken) => {
                    setAiPrompt(spoken);
                    void handleAiSearch(undefined, spoken);
                  }}
                />
                <button
                  type="submit"
                  disabled={aiSearching || aiPrompt.trim().length < 2}
                  className="flex-1 shrink-0 rounded-xl bg-gradient-to-r from-indigo-600 to-violet-600 px-5 py-2.5 text-sm font-semibold text-white shadow-xs transition hover:from-indigo-700 hover:to-violet-700 disabled:opacity-50 sm:flex-initial"
                >
                  {aiSearching ? "Applying AI filters..." : "Search with AI ✨"}
                </button>
              </div>
            </div>
            <div className="mt-2.5 flex flex-wrap items-center gap-1.5 text-[11px]">
              <span className="font-semibold text-slate-500">Try:</span>
              {AI_EXPLORE_EXAMPLES.map((sample) => (
                <button
                  key={sample}
                  type="button"
                  onClick={() => void handleAiSearch(undefined, sample)}
                  className="rounded-full border border-indigo-200 bg-white px-2.5 py-0.5 text-indigo-700 hover:bg-indigo-50"
                >
                  {sample}
                </button>
              ))}
            </div>
            {(aiAppliedTags.length > 0 || amenities.length > 0) && (
              <div className="mt-2.5 flex flex-wrap items-center gap-1.5 border-t border-indigo-100 pt-2 text-[11px]">
                <span className="font-semibold text-indigo-800">
                  AI applied ({aiAppliedModel ?? "ai"}):
                </span>
                {aiAppliedTags.map((tag) => (
                  <span
                    key={tag}
                    className="rounded-full bg-indigo-100 px-2.5 py-0.5 font-medium text-indigo-800"
                  >
                    {tag}
                  </span>
                ))}
                {amenities.map((a) => (
                  <button
                    key={a}
                    type="button"
                    onClick={() => {
                      const nextAmenities = amenities.filter((x) => x !== a);
                      setAmenities(nextAmenities);
                      void runSearch(false, null, { amenities: nextAmenities });
                    }}
                    className="rounded-full bg-emerald-100 px-2.5 py-0.5 font-medium text-emerald-800 hover:bg-emerald-200"
                  >
                    ✓ {a.replace(/_/g, " ")} ×
                  </button>
                ))}
              </div>
            )}
          </form>

          {/* Standard Location + Manual Filters */}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              void runSearch(false, null);
            }}
            className="flex flex-col gap-3 md:flex-row"
          >
            <LocationAutocomplete
              value={locationText}
              placeholder="City, locality, PIN code, or landmark (e.g. near AMB Mall, Koramangala)..."
              onChange={(val) => {
                setLocationText(val);
                setCity("");
                setLocalities("");
                setQText("");
                setLatitude(null);
                setLongitude(null);
                if (!val) {
                  setNearbyNote(null);
                }
              }}
              onSelect={handleLocationSelect}
            />
            <select
              aria-label="Nearby radius"
              value={radiusKm}
              onChange={(e) => {
                const next = e.target.value;
                setRadiusKm(next);
                void runSearch(false, null, { radiusKm: next });
              }}
              className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm md:w-44"
            >
              <option value="EXACT">Exact area / text</option>
              <option value="5">Nearby: Within 5 km</option>
              <option value="10">Nearby: Within 10 km</option>
              <option value="25">Nearby: Within 25 km</option>
            </select>
            <input
              type="number"
              min={0}
              placeholder="Max rent (INR)"
              value={maxRentMajor}
              onChange={(e) => setMaxRentMajor(e.target.value)}
              className="w-full rounded-xl border border-slate-300 px-3 py-2.5 text-sm md:w-36"
            />
            <button
              type="submit"
              className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700"
            >
              Search
            </button>
          </form>

          <div className="flex flex-wrap items-center gap-2">
            {CATEGORY_PILLS.map((pill) => {
              const active = listingType === pill.value;
              return (
                <button
                  key={pill.label}
                  type="button"
                  onClick={() => {
                    setListingType(pill.value);
                    void runSearch(false, null, { listingType: pill.value });
                  }}
                  className={`rounded-full px-3 py-1.5 text-xs font-semibold transition ${
                    active
                      ? "bg-indigo-600 text-white shadow-xs"
                      : "bg-slate-100 text-slate-700 hover:bg-slate-200"
                  }`}
                >
                  {pill.label}
                </button>
              );
            })}

            <span className="mx-1 hidden h-4 w-px bg-slate-200 sm:inline-block" />

            {BUDGET_PRESETS.map((b) => {
              const active = maxRentMajor === b.value;
              return (
                <button
                  key={b.value}
                  type="button"
                  onClick={() => {
                    const next = active ? "" : b.value;
                    setMaxRentMajor(next);
                    void runSearch(false, null, { maxRentMajor: next });
                  }}
                  className={`rounded-full border px-3 py-1 text-xs font-medium transition ${
                    active
                      ? "border-emerald-500 bg-emerald-50 text-emerald-700"
                      : "border-slate-200 bg-white text-slate-600 hover:border-slate-300"
                  }`}
                >
                  {b.label}
                </button>
              );
            })}

            <button
              type="button"
              onClick={() => {
                const next: BrokerageType | "" = brokerage === "NO_BROKERAGE" ? "" : "NO_BROKERAGE";
                setBrokerage(next);
                void runSearch(false, null, { brokerage: next });
              }}
              className={`rounded-full border px-3 py-1 text-xs font-medium transition ${
                brokerage === "NO_BROKERAGE"
                  ? "border-emerald-500 bg-emerald-50 text-emerald-700"
                  : "border-slate-200 bg-white text-slate-600 hover:border-slate-300"
              }`}
            >
              ✓ Zero Brokerage
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-3 border-t border-slate-100 pt-3 text-xs">
            <select
              aria-label="Furnishing filter"
              value={furnishing}
              onChange={(e) => {
                const next = e.target.value as FurnishingStatus | "";
                setFurnishing(next);
                void runSearch(false, null, { furnishing: next });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="">Any Furnishing</option>
              <option value="FURNISHED">Furnished</option>
              <option value="SEMI_FURNISHED">Semi-Furnished</option>
              <option value="UNFURNISHED">Unfurnished</option>
            </select>
            <select
              aria-label="Occupancy filter"
              value={occupancy}
              onChange={(e) => {
                const next = e.target.value as OccupancyType | "";
                setOccupancy(next);
                void runSearch(false, null, { occupancy: next });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="">Any Occupancy</option>
              <option value="SINGLE">Single</option>
              <option value="DOUBLE">Double</option>
              <option value="TRIPLE">Triple</option>
            </select>
            <select
              aria-label="Tenant preference filter"
              value={tenantPreference}
              onChange={(e) => {
                const next = e.target.value as TenantPreference | "";
                setTenantPreference(next);
                void runSearch(false, null, { tenantPreference: next });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="">Any Flatmate / Tenant</option>
              <option value="MALE">Male</option>
              <option value="FEMALE">Female</option>
              <option value="BACHELORS">Bachelors</option>
              <option value="FAMILY">Family</option>
            </select>
            <select
              aria-label="Sort listings"
              value={sort}
              onChange={(e) => {
                setSort(e.target.value);
                void runSearch(false, null, { sort: e.target.value });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="RELEVANCE">Sort: Relevance</option>
              <option value="NEAREST">Sort: Nearest</option>
              <option value="NEWEST">Sort: Newest</option>
              <option value="PRICE_ASC">Price: Low to High</option>
              <option value="PRICE_DESC">Price: High to Low</option>
              <option value="RECENTLY_CONFIRMED">Recently Confirmed</option>
            </select>

            <div className="ml-auto flex items-center gap-2">
              {hasActiveFilters && (
                <button
                  type="button"
                  onClick={resetAllFilters}
                  className="rounded-lg px-2.5 py-1.5 font-medium text-slate-500 hover:bg-slate-100 hover:text-slate-800"
                >
                  Clear all
                </button>
              )}
              <button
                type="button"
                onClick={handleSaveSearch}
                className="rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-1.5 font-semibold text-indigo-700 hover:bg-indigo-100"
              >
                🔔 Save Search &amp; Alerts
              </button>
            </div>
          </div>
        </div>
      </ClientOnly>

      {(nearbyNote || savedBanner || favFeedback) && (
        <div className="mt-4 flex flex-wrap items-center justify-between gap-2 rounded-xl bg-indigo-50 px-4 py-2 text-sm text-indigo-800">
          <span>
            {nearbyNote && <strong className="mr-2">📍 {nearbyNote}</strong>}
            {savedBanner || favFeedback}{" "}
            {favFeedback && !savedBanner && (
              <Link href="/saved" className="font-semibold underline">
                View Saved Posts →
              </Link>
            )}
          </span>
          <button
            type="button"
            onClick={() => {
              setNearbyNote(null);
              setSavedBanner(null);
              clearFeedback();
            }}
            className="text-xs underline"
          >
            Dismiss
          </button>
        </div>
      )}
      {error && (
        <div className="mt-4 rounded-xl bg-red-50 px-4 py-2 text-sm text-red-700">{error}</div>
      )}

      <div className="mt-6 flex flex-wrap items-center justify-between gap-2 text-sm text-slate-600">
        <span className="font-medium">
          {loading ? "Searching active listings..." : `${totalMatching} active listing(s) found`}
        </span>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setShowAllInCost((prev) => !prev)}
            className={`rounded-lg border px-2.5 py-1 text-xs font-semibold transition ${
              showAllInCost
                ? "border-indigo-300 bg-indigo-50 text-indigo-700"
                : "border-slate-200 bg-white text-slate-600 hover:bg-slate-50"
            }`}
          >
            {showAllInCost ? "✓ All-in Monthly Cost" : "Show All-in Cost"}
          </button>
          <div className="inline-flex rounded-lg border border-slate-200 bg-white p-0.5 text-xs">
            <button
              type="button"
              onClick={() => setViewMode("LIST")}
              className={`rounded-md px-2.5 py-1 font-semibold ${
                viewMode === "LIST" ? "bg-slate-900 text-white" : "text-slate-600 hover:text-slate-900"
              }`}
            >
              📋 List
            </button>
            <button
              type="button"
              onClick={() => {
                setViewMode("SPLIT");
                const qStr = lastQueryString || buildSearchQueryParams(buildFilterState(), 12, null).toString();
                apiRequest<MapPinItem[]>(`/api/v1/search/map?${qStr}`, { auth: false })
                  .then(setMapPins)
                  .catch(() => setMapPins([]));
              }}
              className={`rounded-md px-2.5 py-1 font-semibold ${
                viewMode === "SPLIT" ? "bg-indigo-600 text-white" : "text-slate-600 hover:text-slate-900"
              }`}
            >
              🗺️ Split Map
            </button>
          </div>
          {facets && facets.cities.length > 0 && (
            <div className="flex flex-wrap gap-1.5 text-xs">
              {facets.cities.slice(0, 4).map((c) => (
                <button
                  key={c.key}
                  type="button"
                  onClick={() => {
                    setCity(c.key);
                    setLocationText(c.key);
                    void runSearch(false, null, { city: c.key, locationText: c.key });
                  }}
                  className="rounded-full bg-white px-3 py-1 text-slate-700 shadow-xs ring-1 ring-slate-200 hover:bg-indigo-50 hover:text-indigo-700"
                >
                  {c.key} ({c.count})
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {loading && items.length === 0 ? (
        <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {[1, 2, 3, 4, 5, 6].map((n) => (
            <ListingCardSkeleton key={n} />
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="mt-8 rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center">
          <h2 className="text-base font-bold text-slate-900">No rentals match all selected filters</h2>
          <p className="mt-1 text-sm text-slate-500">
            Try clearing one filter or describe what you want in natural language above.
          </p>
          <div className="mt-4 flex flex-wrap justify-center gap-3">
            {latitude != null && longitude != null && radiusKm === "EXACT" && (
              <button
                type="button"
                onClick={() => {
                  setRadiusKm("15");
                  void runSearch(false, null, { radiusKm: "15" });
                }}
                className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-2 text-sm font-semibold text-indigo-700 hover:bg-indigo-100"
              >
                📍 Search Nearby (15 km)
              </button>
            )}
            {city && localities && (
              <button
                type="button"
                onClick={() => {
                  setLocalities("");
                  void runSearch(false, null, { localities: "" });
                }}
                className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
              >
                Expand to all of {city}
              </button>
            )}
            <button
              type="button"
              onClick={resetAllFilters}
              className="rounded-xl border border-slate-300 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
            >
              Reset Filters
            </button>
            <Link
              href="/ai"
              className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700"
            >
              Open AI Chat ✨
            </Link>
          </div>
        </div>
      ) : viewMode === "SPLIT" ? (
        <div className="mt-6 grid gap-5 lg:grid-cols-12">
          <div className="space-y-4 lg:col-span-6 lg:max-h-[600px] lg:overflow-y-auto lg:pr-1">
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-1">
              {items.map((item) => (
                <ListingCard
                  key={item.id}
                  listing={item}
                  showAllInCost={showAllInCost}
                  saved={Boolean(savedIds[item.id])}
                  onToggleSave={toggleFavorite}
                  compareChecked={compareIds.includes(item.id)}
                  onToggleCompare={toggleCompare}
                />
              ))}
            </div>
          </div>
          <div className="lg:sticky lg:top-20 lg:col-span-6 lg:self-start">
            <OpenStreetMapPanel
              pins={mapPins}
              centerLat={latitude}
              centerLng={longitude}
              radiusKm={radiusKm !== "EXACT" ? Number(radiusKm) : null}
            />
          </div>
        </div>
      ) : (
        <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((item) => (
            <ListingCard
              key={item.id}
              listing={item}
              showAllInCost={showAllInCost}
              saved={Boolean(savedIds[item.id])}
              onToggleSave={toggleFavorite}
              compareChecked={compareIds.includes(item.id)}
              onToggleCompare={toggleCompare}
            />
          ))}
        </div>
      )}

      {nextCursor && (
        <ClientOnly>
          <div className="mt-8 text-center">
            <button
              type="button"
              onClick={() => void runSearch(true, nextCursor)}
              className="rounded-xl border border-slate-300 bg-white px-6 py-2.5 text-sm font-semibold text-slate-700 shadow-xs hover:bg-slate-50"
            >
              Load More Listings
            </button>
          </div>
        </ClientOnly>
      )}

      {compareIds.length >= 2 && (
        <div className="fixed bottom-4 left-4 right-4 z-40 flex items-center justify-between gap-3 rounded-2xl bg-slate-900 px-4 py-3 text-sm text-white shadow-xl sm:bottom-6 sm:left-auto sm:right-6 sm:px-5">
          <span>{compareIds.length} listings selected</span>
          <button
            type="button"
            onClick={() => setCompareIds([])}
            className="text-xs text-slate-300 hover:text-white"
          >
            Clear
          </button>
          <Link
            href={`/compare?ids=${compareIds.join(",")}`}
            className="rounded-lg bg-indigo-500 px-3 py-1.5 font-semibold hover:bg-indigo-400"
          >
            Compare Now
          </Link>
        </div>
      )}
    </main>
  );
}

export default function SearchPage() {
  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <Suspense fallback={<div className="p-8 text-sm text-slate-600">Loading search...</div>}>
        <SearchPageContent />
      </Suspense>
    </div>
  );
}
