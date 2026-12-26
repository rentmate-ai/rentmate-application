"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { FormEvent, useEffect, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { ListingCard, ListingCardSkeleton } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import { apiRequest, getStoredUser } from "@/lib/api";
import { useFavorites } from "@/lib/useFavorites";
import messages from "@/messages/en.json";
import type { ListingSummary, LocationSuggestion, RecommendedListing } from "@/lib/types";

const POPULAR_CITIES = [
  "Bengaluru",
  "Hyderabad",
  "Pune",
  "Mumbai",
  "New Delhi",
  "Gurugram",
  "Chennai",
];

const QUICK_INTENTS = [
  { label: "Zero Brokerage", href: "/search?brokerageType=NO_BROKERAGE" },
  { label: "Private Rooms", href: "/search?listingType=PRIVATE_ROOM" },
  { label: "Replacements", href: "/replacements" },
  { label: "Under ₹15,000", href: "/search?maxRentMajor=15000" },
  { label: "Furnished Flats", href: "/search?furnishing=FURNISHED" },
];

type HeroMode = "SEARCH" | "FLATMATES" | "AI";

export default function HomePage() {
  const router = useRouter();
  const [heroMode, setHeroMode] = useState<HeroMode>("SEARCH");
  const [query, setQuery] = useState("");
  const [selectedCity, setSelectedCity] = useState("");
  const [recentListings, setRecentListings] = useState<ListingSummary[]>([]);
  const [loadingListings, setLoadingListings] = useState(true);
  const [recommendations, setRecommendations] = useState<RecommendedListing[]>([]);
  const { savedIds, toggleFavorite: handleToggleSave, feedback: toast, clearFeedback } = useFavorites();

  useEffect(() => {
    setLoadingListings(true);
    apiRequest<ListingSummary[]>("/api/v1/listings?limit=6", { auth: false })
      .then(setRecentListings)
      .catch(() => setRecentListings([]))
      .finally(() => setLoadingListings(false));

    if (getStoredUser()) {
      apiRequest<RecommendedListing[]>("/api/v1/recommendations?limit=3")
        .then(setRecommendations)
        .catch(() => setRecommendations([]));
    }
  }, []);

  function handleSearchSubmit(e: FormEvent) {
    e.preventDefault();
    if (heroMode === "AI") {
      const q = query.trim();
      router.push(q ? `/ai?q=${encodeURIComponent(q)}` : "/ai");
      return;
    }
    const qs = new URLSearchParams();
    if (selectedCity) {
      qs.set("city", selectedCity);
    } else if (query.trim()) {
      qs.set("q", query.trim());
    }
    if (heroMode === "FLATMATES") {
      router.push(`/replacements?${qs.toString()}`);
      return;
    }
    router.push(`/search?${qs.toString()}`);
  }

  function handleSelect(s: LocationSuggestion) {
    setQuery(s.label);
    setSelectedCity(s.cityName ?? s.name);
    const qs = new URLSearchParams();
    if (s.cityName) qs.set("city", s.cityName);
    if (s.type === "LOCALITY") qs.set("localities", s.name);
    router.push(heroMode === "FLATMATES" ? `/replacements?${qs.toString()}` : `/search?${qs.toString()}`);
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />

      <section className="border-b border-slate-200/80 bg-gradient-to-br from-indigo-50 via-white to-emerald-50/50">
        <div className="mx-auto max-w-6xl px-6 py-12 sm:py-16">
          <header className="max-w-3xl">
            <span className="inline-flex items-center gap-1.5 rounded-full border border-indigo-200 bg-white px-3 py-1 text-xs font-semibold text-indigo-700 shadow-xs">
              🇮🇳 India Launch • All Cities • Zero-Spam Verified Listings
            </span>
            <h1 className="mt-4 text-4xl font-extrabold tracking-tight text-slate-900 sm:text-5xl">
              {messages.brand}
            </h1>
            <p className="mt-3 text-lg text-slate-600">{messages.tagline}</p>
          </header>

          <div className="mt-8 rounded-2xl border border-slate-200 bg-white p-4 shadow-md sm:p-6">
            <ClientOnly>
              <div className="mb-4 flex flex-wrap gap-2">
                {(
                  [
                    { id: "SEARCH", label: "🏠 Find Rentals" },
                    { id: "FLATMATES", label: "🤝 Flatmates & Replacements" },
                    { id: "AI", label: "✨ Ask AI Copilot" },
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

              <form onSubmit={handleSearchSubmit} className="flex flex-col gap-3 sm:flex-row">
                {heroMode === "AI" ? (
                  <input
                    type="text"
                    value={query}
                    onChange={(e) => setQuery(e.target.value)}
                    aria-label="Location search"
                    placeholder="Ask in English or Hinglish — e.g. Koramangala me private room under 18k no brokerage..."
                    className="flex-1 rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200"
                  />
                ) : (
                  <LocationAutocomplete
                    value={query}
                    onChange={(val) => {
                      setQuery(val);
                      setSelectedCity("");
                    }}
                    onSelect={handleSelect}
                    placeholder={messages.searchPlaceholder}
                  />
                )}
                <button
                  type="submit"
                  className="rounded-xl bg-indigo-600 px-6 py-3 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700"
                >
                  {heroMode === "AI"
                    ? "Ask AI ✨"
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
            </ClientOnly>

            <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-slate-100 pt-4 text-xs">
              <span className="font-semibold text-slate-500">Popular cities:</span>
              {POPULAR_CITIES.map((city) => (
                <Link
                  key={city}
                  href={`/search?city=${encodeURIComponent(city)}`}
                  className="rounded-full bg-slate-100 px-3 py-1 font-medium text-slate-700 transition hover:bg-indigo-50 hover:text-indigo-700"
                >
                  {city}
                </Link>
              ))}
            </div>

            <div className="mt-2.5 flex flex-wrap items-center gap-2 text-xs">
              <span className="font-semibold text-slate-500">Quick filters:</span>
              {QUICK_INTENTS.map((intent) => (
                <Link
                  key={intent.label}
                  href={intent.href}
                  className="rounded-full border border-slate-200 bg-white px-3 py-1 font-medium text-slate-600 transition hover:border-indigo-300 hover:text-indigo-700"
                >
                  {intent.label}
                </Link>
              ))}
            </div>
          </div>
        </div>
      </section>

      <main className="mx-auto max-w-6xl px-6 py-10">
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

        <section className="mb-12 rounded-2xl border border-indigo-200 bg-gradient-to-r from-indigo-600 to-violet-600 p-6 text-white shadow-md sm:flex sm:items-center sm:justify-between">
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

        <section>
          <div className="mb-4 flex items-center justify-between">
            <div>
              <h2 className="text-xl font-bold text-slate-900">Latest Active Listings</h2>
              <p className="text-xs text-slate-500">Freshly verified rentals &amp; flatmate openings</p>
            </div>
            <Link href="/search" className="text-sm font-semibold text-indigo-600 hover:underline">
              Browse all listings →
            </Link>
          </div>

          {loadingListings ? (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {[1, 2, 3].map((n) => (
                <ListingCardSkeleton key={n} />
              ))}
            </div>
          ) : recentListings.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center text-sm text-slate-500">
              No active listings yet. Be the first to{" "}
              <Link href="/post" className="font-semibold text-indigo-600 underline">
                post a listing with AI
              </Link>
              .
            </div>
          ) : (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {recentListings.map((item) => (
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
      </main>
    </div>
  );
}
