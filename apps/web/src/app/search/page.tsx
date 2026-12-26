"use client";

import Link from "next/link";
import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { ClientOnly } from "@/components/ClientOnly";
import { ListingCard, ListingCardSkeleton } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, aiRequest, apiRequest, getStoredUser } from "@/lib/api";
import { useFavorites } from "@/lib/useFavorites";
import type {
  BrokerageType,
  FurnishingStatus,
  ListingSummary,
  ListingType,
  LocationSuggestion,
  NearbyPlaceSuggestion,
  OccupancyType,
  SearchFacets,
  SearchResults,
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

function SearchPageContent() {
  const params = useSearchParams();
  const [locationText, setLocationText] = useState(params.get("q") ?? params.get("city") ?? "");
  const [city, setCity] = useState(params.get("city") ?? "");
  const [localities, setLocalities] = useState(params.get("localities") ?? "");
  const [latitude, setLatitude] = useState<number | null>(null);
  const [longitude, setLongitude] = useState<number | null>(null);
  const [radiusKm, setRadiusKm] = useState("EXACT");

  const [listingType, setListingType] = useState<ListingType | "">(
    (params.get("listingType") as ListingType) ?? ""
  );
  const [maxRentMajor, setMaxRentMajor] = useState(params.get("maxRentMajor") ?? "");
  const [furnishing, setFurnishing] = useState<FurnishingStatus | "">(
    (params.get("furnishing") as FurnishingStatus) ?? ""
  );
  const [occupancy, setOccupancy] = useState<OccupancyType | "">("");
  const [brokerage, setBrokerage] = useState<BrokerageType | "">(
    (params.get("brokerageType") as BrokerageType) ?? ""
  );
  const [sort, setSort] = useState("RELEVANCE");

  const [items, setItems] = useState<ListingSummary[]>([]);
  const [totalMatching, setTotalMatching] = useState(0);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [facets, setFacets] = useState<SearchFacets | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [nearbyNote, setNearbyNote] = useState<string | null>(null);

  const [compareIds, setCompareIds] = useState<string[]>([]);
  const { savedIds, toggleFavorite, feedback: favFeedback, clearFeedback } = useFavorites();
  const [savedBanner, setSavedBanner] = useState<string | null>(null);

  function buildQueryParams(
    cursor?: string | null,
    overrides?: Partial<{
      city: string;
      localities: string;
      locationText: string;
      latitude: number | null;
      longitude: number | null;
      radiusKm: string;
      listingType: ListingType | "";
      maxRentMajor: string;
      furnishing: FurnishingStatus | "";
      occupancy: OccupancyType | "";
      brokerage: BrokerageType | "";
      sort: string;
    }>
  ) {
    const curCity = overrides?.city !== undefined ? overrides.city : city;
    const curLocText = overrides?.locationText !== undefined ? overrides.locationText : locationText;
    const curLocalities = overrides?.localities !== undefined ? overrides.localities : localities;
    const curLat = overrides?.latitude !== undefined ? overrides.latitude : latitude;
    const curLng = overrides?.longitude !== undefined ? overrides.longitude : longitude;
    const curRadius = overrides?.radiusKm !== undefined ? overrides.radiusKm : radiusKm;
    const curType = overrides?.listingType !== undefined ? overrides.listingType : listingType;
    const curRent = overrides?.maxRentMajor !== undefined ? overrides.maxRentMajor : maxRentMajor;
    const curFurn = overrides?.furnishing !== undefined ? overrides.furnishing : furnishing;
    const curOcc = overrides?.occupancy !== undefined ? overrides.occupancy : occupancy;
    const curBrok = overrides?.brokerage !== undefined ? overrides.brokerage : brokerage;
    const curSort = overrides?.sort !== undefined ? overrides.sort : sort;

    const useGeoRadius = curLat != null && curLng != null && curRadius !== "EXACT";
    const qs = new URLSearchParams();
    qs.set("country", "IN");
    if (curCity) {
      qs.set("city", curCity);
    } else if (!useGeoRadius && curLocText.trim()) {
      qs.set("q", curLocText.trim());
    }
    if (!useGeoRadius && curLocalities.trim()) {
      qs.set("localities", curLocalities.trim());
    }
    if (useGeoRadius) {
      qs.set("latitude", String(curLat));
      qs.set("longitude", String(curLng));
      qs.set("radiusKm", curRadius);
    }
    if (curType) qs.set("listingType", curType);
    if (curRent) {
      qs.set("currency", "INR");
      qs.set("maxRentMinor", String(Math.round(Number(curRent) * 100)));
    }
    if (curFurn) qs.set("furnishing", curFurn);
    if (curOcc) qs.set("occupancy", curOcc);
    if (curBrok) qs.set("brokerageType", curBrok);
    qs.set("sort", curSort);
    qs.set("limit", "12");
    if (cursor) qs.set("cursor", cursor);
    return qs;
  }

  async function fetchSearchPage(qs: URLSearchParams) {
    const res = await fetch(
      `${process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080"}/api/v1/search/listings?${qs.toString()}`
    );
    const json = await res.json();
    if (!res.ok) {
      throw new Error(json?.error?.message ?? "Search failed.");
    }
    return {
      data: json.data as SearchResults,
      nextCursor: (json.meta?.nextCursor as string | null | undefined) ?? null,
    };
  }

  async function resolvePlaceForNearby(queryText: string): Promise<NearbyPlaceSuggestion | null> {
    const trimmed = queryText.trim();
    if (trimmed.length < 2) return null;

    // 1. Try backend suggestions first (powered by Google Places API v1 + Atlas/fuzzy location index)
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

    // 2. Fallback: AI landmark resolver (for informal names or multi-locality areas)
    try {
      const resolved = await aiRequest<NearbyPlaceSuggestion>("/api/v1/ai/locations/resolve-nearby", {
        auth: false,
        method: "POST",
        body: JSON.stringify({ query: trimmed }),
      });
      if (resolved && (resolved.latitude != null || resolved.nearbyLocalities.length > 0 || resolved.city)) {
        return resolved;
      }
    } catch {
      // ignore
    }
    return null;
  }

  async function runSearch(
    append = false,
    cursor?: string | null,
    overrides?: Parameters<typeof buildQueryParams>[1]
  ) {
    setLoading(true);
    setError(null);
    if (!append) {
      setNearbyNote(null);
    }
    try {
      const curLocText = (
        overrides?.locationText !== undefined ? overrides.locationText : locationText
      ).trim();
      const curCity = overrides?.city !== undefined ? overrides.city : city;
      const curLat = overrides?.latitude !== undefined ? overrides.latitude : latitude;
      const curLng = overrides?.longitude !== undefined ? overrides.longitude : longitude;
      const curRadius = overrides?.radiusKm !== undefined ? overrides.radiusKm : radiusKm;
      const isProximityPhrase = /\b(near|nearby|around|close\s+to|next\s+to|opposite|opp\.?|beside|mall|metro|tech\s+park|hospital|signal|circle|campus|station)\b/i.test(
        curLocText
      );

      // If user typed a landmark or "near ..." phrase without picking from autocomplete, resolve it first
      let effectiveOverrides = overrides ? { ...overrides } : undefined;
      let resolvedLandmark: NearbyPlaceSuggestion | null = null;
      if (!append && !cursor && curLocText && curLat == null && (isProximityPhrase || curRadius !== "EXACT")) {
        resolvedLandmark = await resolvePlaceForNearby(curLocText);
        if (resolvedLandmark?.latitude != null && resolvedLandmark?.longitude != null) {
          const nextRad =
            curRadius !== "EXACT" ? curRadius : String(Math.round(resolvedLandmark.suggestedRadiusKm || 5));
          setCity(resolvedLandmark.city ?? "");
          setLatitude(resolvedLandmark.latitude);
          setLongitude(resolvedLandmark.longitude);
          setRadiusKm(nextRad);
          effectiveOverrides = {
            ...(effectiveOverrides ?? {}),
            city: resolvedLandmark.city ?? "",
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
          effectiveOverrides = {
            ...(effectiveOverrides ?? {}),
            city: resolvedLandmark.city,
            localities: locs,
          };
          setNearbyNote(
            `Showing listings in nearby areas of ${resolvedLandmark.landmarkLabel} (${locs})`
          );
        }
      }

      let qs = buildQueryParams(cursor, effectiveOverrides);
      let result = await fetchSearchPage(qs);

      // Automatic nearby fallback when exact query or tight radius returns 0 matches
      if (!append && !cursor && result.data.totalMatching === 0 && (curLocText || curCity)) {
        const place = resolvedLandmark ?? (curLocText ? await resolvePlaceForNearby(curLocText) : null);
        if (place?.latitude != null && place?.longitude != null) {
          const fallbackRadius =
            curRadius === "5" || effectiveOverrides?.radiusKm === "5" ? "10" : "25";
          const geoOverrides: Parameters<typeof buildQueryParams>[1] = {
            ...(effectiveOverrides ?? {}),
            city: place.city ?? curCity,
            latitude: place.latitude,
            longitude: place.longitude,
            radiusKm: fallbackRadius,
          };
          const geoQs = buildQueryParams(null, geoOverrides);
          const geoResult = await fetchSearchPage(geoQs);
          if (geoResult.data.totalMatching > 0) {
            qs = geoQs;
            result = geoResult;
            setCity(place.city ?? "");
            setLatitude(place.latitude);
            setLongitude(place.longitude);
            setRadiusKm(fallbackRadius);
            setNearbyNote(
              `No exact matches for "${curLocText || curCity}"; showing listings within ${fallbackRadius} km of ${place.landmarkLabel}`
            );
          } else if (place.city && place.nearbyLocalities.length > 0) {
            const areaOverrides: Parameters<typeof buildQueryParams>[1] = {
              ...(effectiveOverrides ?? {}),
              city: place.city,
              localities: place.nearbyLocalities.join(", "),
              latitude: null,
              longitude: null,
              radiusKm: "EXACT",
            };
            const areaQs = buildQueryParams(null, areaOverrides);
            const areaResult = await fetchSearchPage(areaQs);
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
        (effectiveOverrides?.latitude ?? curLat) != null &&
        (effectiveOverrides?.radiusKm ?? curRadius) !== "EXACT" &&
        !resolvedLandmark &&
        curLocText
      ) {
        const activeRad = effectiveOverrides?.radiusKm ?? curRadius;
        setNearbyNote(`Showing listings within ${activeRad} km of ${curLocText}`);
      }

      setItems((prev) => (append ? [...prev, ...result.data.items] : result.data.items));
      setTotalMatching(result.data.totalMatching);
      setNextCursor(result.nextCursor);

      if (!append) {
        apiRequest<SearchFacets>(`/api/v1/search/facets?${qs.toString()}`, { auth: false })
          .then(setFacets)
          .catch(() => setFacets(null));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Search failed.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    runSearch(false, null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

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
    setLatitude(nextLat);
    setLongitude(nextLng);
    setRadiusKm(nextRadius);
    runSearch(false, null, {
      city: nextCity,
      localities: nextLocalities,
      locationText: s.label,
      latitude: nextLat,
      longitude: nextLng,
      radiusKm: nextRadius,
    });
  }

  function resetAllFilters() {
    setLocationText("");
    setCity("");
    setLocalities("");
    setLatitude(null);
    setLongitude(null);
    setRadiusKm("EXACT");
    setNearbyNote(null);
    setListingType("");
    setMaxRentMajor("");
    setFurnishing("");
    setOccupancy("");
    setBrokerage("");
    setSort("RELEVANCE");
    runSearch(false, null, {
      city: "",
      localities: "",
      locationText: "",
      latitude: null,
      longitude: null,
      radiusKm: "EXACT",
      listingType: "",
      maxRentMajor: "",
      furnishing: "",
      occupancy: "",
      brokerage: "",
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
          notificationEnabled: true,
          filters: {
            countryCode: "IN",
            city: city || null,
            localities: localities ? [localities] : null,
            listingTypes: listingType ? [listingType] : null,
            currency: maxRentMajor ? "INR" : null,
            maxRentMinor: maxRentMajor ? Math.round(Number(maxRentMajor) * 100) : null,
            furnishing: furnishing ? [furnishing] : null,
            occupancy: occupancy ? [occupancy] : null,
            brokerageType: brokerage || null,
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
    city || locationText || listingType || maxRentMajor || furnishing || occupancy || brokerage
  );

  return (
    <main className="mx-auto max-w-6xl px-6 py-8">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">Explore Rentals Across India</h1>
          <p className="text-xs text-slate-500">
            Filter interactively by locality, category, budget, furnishing, and zero brokerage.
          </p>
        </div>
        <Link
          href="/ai"
          className="rounded-xl border border-indigo-200 bg-indigo-50 px-3.5 py-2 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
        >
          ✨ Prefer conversational search? Ask AI
        </Link>
      </div>

      <ClientOnly>
        <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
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

          <div className="mt-4 flex flex-wrap items-center gap-2">
            {CATEGORY_PILLS.map((pill) => {
              const active = listingType === pill.value;
              return (
                <button
                  key={pill.label}
                  type="button"
                  onClick={() => {
                    setListingType(pill.value);
                    runSearch(false, null, { listingType: pill.value });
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
                    runSearch(false, null, { maxRentMajor: next });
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
                runSearch(false, null, { brokerage: next });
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

          <div className="mt-3 flex flex-wrap items-center gap-3 border-t border-slate-100 pt-3 text-xs">
            <select
              value={furnishing}
              onChange={(e) => {
                const next = e.target.value as FurnishingStatus | "";
                setFurnishing(next);
                runSearch(false, null, { furnishing: next });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="">Any Furnishing</option>
              <option value="FURNISHED">Furnished</option>
              <option value="SEMI_FURNISHED">Semi-Furnished</option>
              <option value="UNFURNISHED">Unfurnished</option>
            </select>
            <select
              value={occupancy}
              onChange={(e) => {
                const next = e.target.value as OccupancyType | "";
                setOccupancy(next);
                runSearch(false, null, { occupancy: next });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="">Any Occupancy</option>
              <option value="SINGLE">Single</option>
              <option value="DOUBLE">Double</option>
              <option value="TRIPLE">Triple</option>
            </select>
            <select
              value={sort}
              onChange={(e) => {
                setSort(e.target.value);
                runSearch(false, null, { sort: e.target.value });
              }}
              className="rounded-lg border border-slate-300 px-2.5 py-1.5"
            >
              <option value="RELEVANCE">Sort: Relevance</option>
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
        {facets && facets.cities.length > 0 && (
          <div className="flex flex-wrap gap-2 text-xs">
            {facets.cities.slice(0, 5).map((c) => (
              <button
                key={c.key}
                type="button"
                onClick={() => {
                  setCity(c.key);
                  setLocationText(c.key);
                  runSearch(false, null, { city: c.key, locationText: c.key });
                }}
                className="rounded-full bg-white px-3 py-1 text-slate-700 shadow-xs ring-1 ring-slate-200 hover:bg-indigo-50 hover:text-indigo-700"
              >
                {c.key} ({c.count})
              </button>
            ))}
          </div>
        )}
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
            Try clearing one filter or describe what you want in natural language to RentMate AI.
          </p>
          <div className="mt-4 flex flex-wrap justify-center gap-3">
            {latitude != null && longitude != null && radiusKm === "EXACT" && (
              <button
                type="button"
                onClick={() => {
                  setRadiusKm("15");
                  runSearch(false, null, { radiusKm: "15" });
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
                  runSearch(false, null, { localities: "" });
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
              Try AI Search ✨
            </Link>
          </div>
        </div>
      ) : (
        <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {items.map((item) => (
            <ListingCard
              key={item.id}
              listing={item}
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
              onClick={() => runSearch(true, nextCursor)}
              className="rounded-xl border border-slate-300 bg-white px-6 py-2.5 text-sm font-semibold text-slate-700 shadow-xs hover:bg-slate-50"
            >
              Load More Listings
            </button>
          </div>
        </ClientOnly>
      )}

      {compareIds.length >= 2 && (
        <div className="fixed bottom-6 right-6 z-40 flex items-center gap-3 rounded-2xl bg-slate-900 px-5 py-3 text-sm text-white shadow-xl">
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
