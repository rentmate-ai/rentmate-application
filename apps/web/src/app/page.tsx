"use client";

import Link from "next/link";
import { FormEvent, useEffect, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { ListingCard, ListingCardSkeleton } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import { VoiceSearchButton } from "@/components/VoiceSearchButton";
import { apiRequest, getStoredUser } from "@/lib/api";
import {
  buildExplorePageHref,
  buildSearchQueryParams,
  EMPTY_SEARCH_FILTERS,
  fetchListingsSearch,
  hasLandmarkPhrase,
  parsePromptToSearchFilters,
  resolvePlaceForNearby,
  type SearchFilterState,
} from "@/lib/aiSearchFilters";
import { useFavorites } from "@/lib/useFavorites";
import messages from "@/messages/en.json";
import type {
  BrokerageType,
  FurnishingStatus,
  ListingSummary,
  ListingType,
  LocationSuggestion,
  OccupancyType,
  RecommendedListing,
} from "@/lib/types";

const POPULAR_CITIES = [
  "Bengaluru",
  "Hyderabad",
  "Pune",
  "Mumbai",
  "New Delhi",
  "Gurugram",
  "Chennai",
];

const QUICK_INTENTS: Array<{ label: string; patch: Partial<SearchFilterState> }> = [
  { label: "Zero Brokerage", patch: { brokerage: "NO_BROKERAGE" } },
  { label: "Private Rooms", patch: { listingType: "PRIVATE_ROOM" } },
  { label: "Replacements", patch: { listingType: "REPLACEMENT" } },
  { label: "Under ₹15,000", patch: { maxRentMajor: "15000" } },
  { label: "Furnished Flats", patch: { furnishing: "FURNISHED" } },
];

const AI_HOME_EXAMPLES = [
  "Furnished private room near AMB Mall under 25k",
  "2BHK flat in Hyderabad under 30k zero brokerage",
  "Male flatmate replacement in Financial District",
];

type HeroMode = "SEARCH" | "FLATMATES" | "AI";

export default function HomePage() {
  const [heroMode, setHeroMode] = useState<HeroMode>("SEARCH");
  const [filters, setFilters] = useState<SearchFilterState>({ ...EMPTY_SEARCH_FILTERS });
  const [aiQuery, setAiQuery] = useState("");
  const [aiSearching, setAiSearching] = useState(false);
  const [aiSummaryTags, setAiSummaryTags] = useState<string[]>([]);
  const [nearbyNote, setNearbyNote] = useState<string | null>(null);
  const [searchError, setSearchError] = useState<string | null>(null);
  const [hasSearched, setHasSearched] = useState(false);
  const [totalMatching, setTotalMatching] = useState(0);

  const [listings, setListings] = useState<ListingSummary[]>([]);
  const [loadingListings, setLoadingListings] = useState(true);
  const [recommendations, setRecommendations] = useState<RecommendedListing[]>([]);
  const { savedIds, toggleFavorite: handleToggleSave, feedback: toast, clearFeedback } =
    useFavorites();

  useEffect(() => {
    setLoadingListings(true);
    apiRequest<ListingSummary[]>("/api/v1/listings?limit=6", { auth: false })
      .then((data) => {
        setListings(data);
        setTotalMatching(data.length);
      })
      .catch(() => setListings([]))
      .finally(() => setLoadingListings(false));

    if (getStoredUser()) {
      apiRequest<RecommendedListing[]>("/api/v1/recommendations?limit=3")
        .then(setRecommendations)
        .catch(() => setRecommendations([]));
    }
  }, []);

  async function runInlineSearch(nextState: SearchFilterState) {
    setLoadingListings(true);
    setSearchError(null);
    setNearbyNote(null);
    setHasSearched(true);

    try {
      let effective: SearchFilterState = { ...nextState };
      const locText = effective.locationText.trim();
      if (
        locText &&
        effective.latitude == null &&
        (hasLandmarkPhrase(locText) || effective.radiusKm !== "EXACT")
      ) {
        const place = await resolvePlaceForNearby(locText);
        if (place?.latitude != null && place.longitude != null) {
          const rad =
            effective.radiusKm !== "EXACT"
              ? effective.radiusKm
              : String(Math.round(place.suggestedRadiusKm || 5));
          effective = {
            ...effective,
            city: place.city ?? effective.city,
            localities:
              !effective.localities && place.nearbyLocalities.length > 0
                ? place.nearbyLocalities.join(", ")
                : effective.localities,
            latitude: place.latitude,
            longitude: place.longitude,
            radiusKm: rad,
          };
          setFilters(effective);
          setNearbyNote(`Showing properties within ${rad} km of ${place.landmarkLabel}`);
        } else if (place?.city && place.nearbyLocalities.length > 0) {
          const locs = place.nearbyLocalities.join(", ");
          effective = { ...effective, city: place.city, localities: locs };
          setFilters(effective);
          setNearbyNote(`Showing properties near ${place.landmarkLabel} (${locs})`);
        }
      }

      const qs = buildSearchQueryParams(effective, 9, null);
      let result = await fetchListingsSearch(qs);

      if (result.data.totalMatching === 0 && (locText || effective.city)) {
        const place = locText ? await resolvePlaceForNearby(locText) : null;
        if (place?.latitude != null && place.longitude != null) {
          const geoState: SearchFilterState = {
            ...effective,
            city: place.city ?? effective.city,
            latitude: place.latitude,
            longitude: place.longitude,
            radiusKm: "15",
          };
          const geoResult = await fetchListingsSearch(buildSearchQueryParams(geoState, 9, null));
          if (geoResult.data.totalMatching > 0) {
            result = geoResult;
            setFilters(geoState);
            setNearbyNote(
              `No exact matches; showing properties within 15 km of ${place.landmarkLabel}`
            );
          }
        }
      }

      setListings(result.data.items);
      setTotalMatching(result.data.totalMatching);
    } catch (err) {
      setSearchError(err instanceof Error ? err.message : "Could not search properties.");
    } finally {
      setLoadingListings(false);
    }
  }

  async function handleAiSearch(customPrompt?: string) {
    const prompt = (customPrompt ?? aiQuery).trim();
    if (prompt.length < 2) return;
    if (customPrompt !== undefined) {
      setAiQuery(customPrompt);
    }
    setAiSearching(true);
    setSearchError(null);
    try {
      const parsed = await parsePromptToSearchFilters(prompt, {
        ...(filters.listingType ? { listingType: filters.listingType } : {}),
        ...(filters.maxRentMajor ? { maxRentMajor: filters.maxRentMajor } : {}),
        ...(filters.furnishing ? { furnishing: filters.furnishing } : {}),
        ...(filters.brokerage ? { brokerage: filters.brokerage } : {}),
        ...(filters.tenantPreference ? { tenantPreference: filters.tenantPreference } : {}),
      });
      setFilters(parsed.filters);
      setAiSummaryTags(parsed.summaryTags);
      await runInlineSearch(parsed.filters);
      if (parsed.nearbyNote) {
        setNearbyNote(parsed.nearbyNote);
      }
    } finally {
      setAiSearching(false);
    }
  }

  function handleSearchSubmit(e: FormEvent) {
    e.preventDefault();
    if (heroMode === "AI") {
      void handleAiSearch();
      return;
    }
    const nextState: SearchFilterState = {
      ...filters,
      listingType:
        heroMode === "FLATMATES" && !filters.listingType ? "REPLACEMENT" : filters.listingType,
    };
    setFilters(nextState);
    setAiSummaryTags([]);
    void runInlineSearch(nextState);
  }

  function handleSelectLocation(s: LocationSuggestion) {
    const nextRadius =
      s.type === "GEOCODED_PLACE" && s.latitude != null && s.longitude != null ? "5" : filters.radiusKm;
    const nextState: SearchFilterState = {
      ...filters,
      locationText: s.label,
      city: s.cityName ?? s.name,
      localities: s.type === "LOCALITY" ? s.name : "",
      q: "",
      latitude: s.latitude ?? null,
      longitude: s.longitude ?? null,
      radiusKm: nextRadius,
      listingType:
        heroMode === "FLATMATES" && !filters.listingType ? "REPLACEMENT" : filters.listingType,
    };
    setFilters(nextState);
    setAiSummaryTags([]);
    void runInlineSearch(nextState);
  }

  function updateAndSearch(patch: Partial<SearchFilterState>) {
    const nextState: SearchFilterState = { ...filters, ...patch };
    setFilters(nextState);
    void runInlineSearch(nextState);
  }

  function clearAllSearch() {
    setFilters({ ...EMPTY_SEARCH_FILTERS });
    setAiQuery("");
    setAiSummaryTags([]);
    setNearbyNote(null);
    setSearchError(null);
    setHasSearched(false);
    setLoadingListings(true);
    apiRequest<ListingSummary[]>("/api/v1/listings?limit=6", { auth: false })
      .then((data) => {
        setListings(data);
        setTotalMatching(data.length);
      })
      .catch(() => setListings([]))
      .finally(() => setLoadingListings(false));
  }

  const exploreHref = buildExplorePageHref(
    filters,
    heroMode === "AI" && aiQuery.trim() ? aiQuery : undefined
  );

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />

      <section className="border-b border-slate-200/80 bg-gradient-to-br from-indigo-50 via-white to-emerald-50/50">
        <div className="mx-auto max-w-6xl px-4 py-8 sm:px-6 sm:py-14">
          <header className="max-w-3xl">
            <span className="inline-flex items-center gap-1.5 rounded-full border border-indigo-200 bg-white px-3 py-1 text-xs font-semibold text-indigo-700 shadow-xs">
              🇮🇳 India Launch • All Cities • Zero-Spam Verified Listings
            </span>
            <h1 className="mt-4 text-3xl font-extrabold tracking-tight text-slate-900 sm:text-5xl">
              {messages.brand}
            </h1>
            <p className="mt-3 text-lg text-slate-600">{messages.tagline}</p>
          </header>

          <div className="mt-7 rounded-2xl border border-slate-200 bg-white p-4 shadow-md sm:p-6">
            <ClientOnly>
              <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap gap-2">
                  {(
                    [
                      { id: "SEARCH", label: "🏠 Find Rentals" },
                      { id: "FLATMATES", label: "🤝 Flatmates & Replacements" },
                      { id: "AI", label: "✨ Search with AI" },
                    ] as { id: HeroMode; label: string }[]
                  ).map((tab) => (
                    <button
                      key={tab.id}
                      type="button"
                      onClick={() => setHeroMode(tab.id)}
                      className={`rounded-xl px-3.5 py-1.5 text-xs font-semibold transition ${
                        heroMode === tab.id
                          ? "bg-indigo-600 text-white shadow-xs"
                          : "bg-slate-100 text-slate-600 hover:bg-slate-200"
                      }`}
                    >
                      {tab.label}
                    </button>
                  ))}
                </div>
                <Link
                  href="/ai"
                  className="text-xs font-semibold text-indigo-600 hover:underline"
                >
                  Open full AI Chat →
                </Link>
              </div>

              <form onSubmit={handleSearchSubmit} className="flex flex-col gap-3 sm:flex-row">
                {heroMode === "AI" ? (
                  <div className="flex flex-1 items-center gap-2">
                    <input
                      type="text"
                      value={aiQuery}
                      onChange={(e) => setAiQuery(e.target.value)}
                      aria-label="Search properties with AI"
                      placeholder="Ask in English or Hinglish — e.g. Koramangala me private room under 18k no brokerage..."
                      className="min-w-0 flex-1 rounded-xl border border-indigo-300 px-4 py-3 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200"
                    />
                    <VoiceSearchButton
                      disabled={aiSearching}
                      onTranscript={(spoken) => {
                        setAiQuery(spoken);
                        void handleAiSearch(spoken);
                      }}
                    />
                  </div>
                ) : (
                  <LocationAutocomplete
                    value={filters.locationText}
                    onChange={(val) =>
                      setFilters((prev) => ({
                        ...prev,
                        locationText: val,
                        city: "",
                        localities: "",
                        q: "",
                        latitude: null,
                        longitude: null,
                      }))
                    }
                    onSelect={handleSelectLocation}
                    placeholder={messages.searchPlaceholder}
                  />
                )}
                <button
                  type="submit"
                  disabled={aiSearching || (heroMode === "AI" && aiQuery.trim().length < 2)}
                  className="rounded-xl bg-indigo-600 px-6 py-3 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700 disabled:opacity-50"
                >
                  {heroMode === "AI"
                    ? aiSearching
                      ? "Searching with AI..."
                      : "Search with AI ✨"
                    : heroMode === "FLATMATES"
                      ? "Find Matches"
                      : messages.searchButton}
                </button>
                <Link
                  href="/post"
                  className="rounded-xl border border-emerald-200 bg-emerald-50 px-5 py-3 text-center text-sm font-semibold text-emerald-700 transition hover:bg-emerald-100"
                >
                  + Post in 30s with AI
                </Link>
              </form>

              {heroMode === "AI" && (
                <div className="mt-3 flex flex-wrap items-center gap-1.5 text-[11px]">
                  <span className="font-semibold text-slate-500">Try AI Search:</span>
                  {AI_HOME_EXAMPLES.map((sample) => (
                    <button
                      key={sample}
                      type="button"
                      onClick={() => void handleAiSearch(sample)}
                      className="rounded-full border border-indigo-200 bg-indigo-50/70 px-2.5 py-0.5 font-medium text-indigo-700 hover:bg-indigo-100"
                    >
                      {sample}
                    </button>
                  ))}
                </div>
              )}

              {/* Interactive Inline Filter Bar */}
              <div className="mt-4 grid grid-cols-2 gap-2 border-t border-slate-100 pt-3.5 text-xs sm:flex sm:flex-wrap sm:items-center sm:gap-2.5">
                <select
                  aria-label="Home listing type filter"
                  value={filters.listingType}
                  onChange={(e) =>
                    updateAndSearch({ listingType: e.target.value as ListingType | "" })
                  }
                  className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 font-medium text-slate-700 sm:w-auto sm:py-1.5"
                >
                  <option value="">All Property Types</option>
                  <option value="PRIVATE_ROOM">Private Room</option>
                  <option value="ENTIRE_PROPERTY">Entire Place</option>
                  <option value="REPLACEMENT">Replacement</option>
                  <option value="ROOMMATE_WANTED">Flatmate Wanted</option>
                  <option value="SHARED_ROOM">Shared Room</option>
                </select>

                <input
                  type="number"
                  min={0}
                  aria-label="Home max rent INR"
                  placeholder="Max rent (INR)"
                  value={filters.maxRentMajor}
                  onChange={(e) =>
                    setFilters((prev) => ({ ...prev, maxRentMajor: e.target.value }))
                  }
                  onBlur={() => {
                    if (hasSearched || filters.maxRentMajor) {
                      void runInlineSearch(filters);
                    }
                  }}
                  className="w-full rounded-lg border border-slate-300 px-2.5 py-2 text-slate-700 sm:w-32 sm:py-1.5"
                />

                <select
                  aria-label="Home furnishing filter"
                  value={filters.furnishing}
                  onChange={(e) =>
                    updateAndSearch({ furnishing: e.target.value as FurnishingStatus | "" })
                  }
                  className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-slate-700 sm:w-auto sm:py-1.5"
                >
                  <option value="">Any Furnishing</option>
                  <option value="FURNISHED">Furnished</option>
                  <option value="SEMI_FURNISHED">Semi-Furnished</option>
                  <option value="UNFURNISHED">Unfurnished</option>
                </select>

                <select
                  aria-label="Home occupancy filter"
                  value={filters.occupancy}
                  onChange={(e) =>
                    updateAndSearch({ occupancy: e.target.value as OccupancyType | "" })
                  }
                  className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-slate-700"
                >
                  <option value="">Any Occupancy</option>
                  <option value="SINGLE">Single</option>
                  <option value="DOUBLE">Double</option>
                  <option value="TRIPLE">Triple</option>
                </select>

                <select
                  aria-label="Home nearby radius"
                  value={filters.radiusKm}
                  onChange={(e) => updateAndSearch({ radiusKm: e.target.value })}
                  className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-slate-700"
                >
                  <option value="EXACT">Exact area</option>
                  <option value="5">Within 5 km</option>
                  <option value="10">Within 10 km</option>
                  <option value="25">Within 25 km</option>
                </select>

                <button
                  type="button"
                  onClick={() =>
                    updateAndSearch({
                      brokerage:
                        filters.brokerage === "NO_BROKERAGE" ? "" : ("NO_BROKERAGE" as BrokerageType),
                    })
                  }
                  className={`rounded-full border px-3 py-1.5 font-semibold transition ${
                    filters.brokerage === "NO_BROKERAGE"
                      ? "border-emerald-500 bg-emerald-50 text-emerald-700"
                      : "border-slate-300 bg-white text-slate-600 hover:bg-slate-50"
                  }`}
                >
                  ✓ Zero Brokerage
                </button>

                <button
                  type="button"
                  onClick={() => void runInlineSearch(filters)}
                  className="rounded-lg bg-slate-900 px-3 py-1.5 font-semibold text-white hover:bg-slate-800"
                >
                  Apply Filters
                </button>

                {hasSearched && (
                  <button
                    type="button"
                    onClick={clearAllSearch}
                    className="rounded-lg px-2.5 py-1.5 font-semibold text-slate-500 hover:bg-slate-100 hover:text-slate-800"
                  >
                    Reset
                  </button>
                )}
              </div>

              {aiSummaryTags.length > 0 && (
                <div className="mt-3 flex flex-wrap items-center gap-1.5 text-[11px]">
                  <span className="font-semibold text-indigo-700">✨ AI applied filters:</span>
                  {aiSummaryTags.map((tag) => (
                    <span
                      key={tag}
                      className="rounded-full bg-indigo-50 px-2.5 py-0.5 font-medium text-indigo-700 ring-1 ring-indigo-200"
                    >
                      {tag}
                    </span>
                  ))}
                </div>
              )}
            </ClientOnly>

            <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-slate-100 pt-4 text-xs">
              <span className="font-semibold text-slate-500">Popular cities:</span>
              {POPULAR_CITIES.map((city) => (
                <button
                  key={city}
                  type="button"
                  onClick={() =>
                    updateAndSearch({
                      city,
                      locationText: city,
                      localities: "",
                      latitude: null,
                      longitude: null,
                    })
                  }
                  className={`rounded-full px-3 py-1 font-medium transition ${
                    filters.city === city
                      ? "bg-indigo-600 text-white"
                      : "bg-slate-100 text-slate-700 hover:bg-indigo-50 hover:text-indigo-700"
                  }`}
                >
                  {city}
                </button>
              ))}
            </div>

            <div className="mt-2.5 flex flex-wrap items-center gap-2 text-xs">
              <span className="font-semibold text-slate-500">Quick filters:</span>
              {QUICK_INTENTS.map((intent) => (
                <button
                  key={intent.label}
                  type="button"
                  onClick={() => updateAndSearch(intent.patch)}
                  className="rounded-full border border-slate-200 bg-white px-3 py-1 font-medium text-slate-600 transition hover:border-indigo-300 hover:text-indigo-700"
                >
                  {intent.label}
                </button>
              ))}
            </div>
          </div>
        </div>
      </section>

      <main className="mx-auto max-w-6xl px-4 py-8 sm:px-6 sm:py-10">
        {toast && (
          <div className="mb-6 flex items-center justify-between gap-3 rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-2.5 text-sm text-indigo-800">
            <div className="flex flex-wrap items-center gap-2">
              <span>{toast}</span>
              <Link href="/saved" className="font-semibold underline">
                View Saved Posts →
              </Link>
            </div>
            <button type="button" onClick={clearFeedback} className="text-xs font-semibold underline">
              Dismiss
            </button>
          </div>
        )}

        {(nearbyNote || searchError) && (
          <div
            className={`mb-6 rounded-xl px-4 py-2.5 text-sm ${
              searchError
                ? "border border-red-200 bg-red-50 text-red-700"
                : "border border-indigo-200 bg-indigo-50 text-indigo-800"
            }`}
          >
            {searchError ?? `📍 ${nearbyNote}`}
          </div>
        )}

        <section className="mb-12">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="text-xl font-bold text-slate-900">
                {hasSearched
                  ? `Matching Properties (${totalMatching})`
                  : "Latest Active Listings"}
              </h2>
              <p className="text-xs text-slate-500">
                {hasSearched
                  ? `Showing filtered results${filters.city ? ` in ${filters.city}` : ""}`
                  : "Freshly verified rentals & flatmate openings"}
              </p>
            </div>
            <div className="flex items-center gap-3">
              <Link href={exploreHref} className="text-sm font-semibold text-indigo-600 hover:underline">
                {hasSearched ? "Open in Explore →" : "Browse all listings →"}
              </Link>
            </div>
          </div>

          {loadingListings ? (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {[1, 2, 3].map((n) => (
                <ListingCardSkeleton key={n} />
              ))}
            </div>
          ) : listings.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center text-sm text-slate-500">
              {hasSearched ? (
                <>
                  No active properties match all selected filters.{" "}
                  <button
                    type="button"
                    onClick={clearAllSearch}
                    className="font-semibold text-indigo-600 underline"
                  >
                    Reset filters
                  </button>{" "}
                  or{" "}
                  <Link href="/ai" className="font-semibold text-indigo-600 underline">
                    try conversational AI Copilot
                  </Link>
                  .
                </>
              ) : (
                <>
                  No active listings yet. Be the first to{" "}
                  <Link href="/post" className="font-semibold text-indigo-600 underline">
                    post a listing with AI
                  </Link>
                  .
                </>
              )}
            </div>
          ) : (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {listings.map((item) => (
                <ListingCard
                  key={item.id}
                  listing={item}
                  saved={Boolean(savedIds[item.id])}
                  onToggleSave={handleToggleSave}
                />
              ))}
            </div>
          )}
        </section>

        {recommendations.length > 0 && (
          <section className="mb-12">
            <div className="mb-4 flex items-center justify-between">
              <h2 className="text-xl font-bold text-slate-900">Recommended for You</h2>
              <Link href="/search" className="text-sm font-semibold text-indigo-600 hover:underline">
                Explore all →
              </Link>
            </div>
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {recommendations.map(({ listing, matchReasons }) => (
                <ListingCard
                  key={listing.id}
                  listing={listing}
                  saved={Boolean(savedIds[listing.id])}
                  onToggleSave={handleToggleSave}
                  matchReasons={matchReasons}
                />
              ))}
            </div>
          </section>
        )}

        <section className="rounded-2xl border border-indigo-200 bg-gradient-to-r from-indigo-600 to-violet-600 p-6 text-white shadow-md sm:flex sm:items-center sm:justify-between">
          <div className="max-w-xl">
            <span className="inline-block rounded-full bg-white/20 px-2.5 py-0.5 text-[11px] font-bold uppercase tracking-wide">
              ✨ AI Quick-Post
            </span>
            <h2 className="mt-2 text-xl font-bold sm:text-2xl">
              Have a room or flat to rent? Post it in one sentence.
            </h2>
            <p className="mt-1 text-sm text-indigo-100">
              Type rent, locality, and amenities casually in English or Hinglish — RentMate AI writes your headline, sets filters, and prepares your listing card.
            </p>
          </div>
          <Link
            href="/post"
            className="mt-4 inline-block shrink-0 rounded-xl bg-white px-5 py-3 text-sm font-bold text-indigo-700 shadow-xs transition hover:bg-indigo-50 sm:mt-0"
          >
            Try AI Post Now →
          </Link>
        </section>
      </main>
    </div>
  );
}
