"use client";

import Link from "next/link";
import { FormEvent, useEffect, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { ListingCard, ListingCardSkeleton } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import { apiRequest } from "@/lib/api";
import { useFavorites } from "@/lib/useFavorites";
import type { ListingSummary, LocationSuggestion, OccupancyType } from "@/lib/types";

interface ReplacementMatch {
  listing: ListingSummary;
  matchScore: number;
  matchReasons: string[];
}

const QUICK_HUBS = ["Bengaluru", "Hyderabad", "Pune", "Mumbai", "Gurugram"];

export default function ReplacementsPage() {
  const [city, setCity] = useState("");
  const [locationText, setLocationText] = useState("");
  const [locality, setLocality] = useState("");
  const [maxRentMajor, setMaxRentMajor] = useState("");
  const [occupancy, setOccupancy] = useState<OccupancyType | "">("");
  const [moveInDate, setMoveInDate] = useState("");
  const [matches, setMatches] = useState<ReplacementMatch[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const { savedIds, toggleFavorite, feedback: saveToast, clearFeedback } = useFavorites();

  async function findMatches(overrides?: {
    city?: string;
    locality?: string;
    occupancy?: OccupancyType | "";
  }) {
    const curCity = overrides?.city !== undefined ? overrides.city : city;
    const curLocality = overrides?.locality !== undefined ? overrides.locality : locality;
    const curOccupancy = overrides?.occupancy !== undefined ? overrides.occupancy : occupancy;

    setLoading(true);
    setError(null);
    try {
      const qs = new URLSearchParams();
      qs.set("country", "IN");
      if (curCity) qs.set("city", curCity);
      if (curLocality) qs.set("locality", curLocality);
      if (maxRentMajor) {
        qs.set("currency", "INR");
        qs.set("maxRentMinor", String(Math.round(Number(maxRentMajor) * 100)));
      }
      if (curOccupancy) qs.set("occupancyType", curOccupancy);
      if (moveInDate) qs.set("moveInDate", moveInDate);
      const res = await apiRequest<ReplacementMatch[]>(
        `/api/v1/matches/replacements?${qs.toString()}`,
        { auth: false }
      );
      setMatches(res);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Could not load replacement matches."
      );
      setMatches([]);
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    findMatches();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function handleSubmit(e: FormEvent) {
    e.preventDefault();
    findMatches();
  }

  function handleSelect(s: LocationSuggestion) {
    const nextCity = s.cityName ?? s.name;
    const nextLocality = s.type === "LOCALITY" ? s.name : "";
    setLocationText(s.label);
    setCity(nextCity);
    setLocality(nextLocality);
    findMatches({ city: nextCity, locality: nextLocality });
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-10">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <span className="inline-block rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">
              Transparent Match Scoring
            </span>
            <h1 className="mt-2 text-2xl font-bold text-slate-900 sm:text-3xl">
              Replacement &amp; Flatmate Matching
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Matched cleanly on city, budget, move-in date, occupancy, and shared amenities.
            </p>
          </div>
          <Link
            href="/post"
            className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-2 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
          >
            Need a replacement? Post in 30s →
          </Link>
        </div>

        <ClientOnly>
          <form
            onSubmit={handleSubmit}
            className="mt-6 rounded-2xl border border-slate-200 bg-white p-4 shadow-sm sm:p-5"
          >
            <div className="grid gap-3 sm:grid-cols-2 md:grid-cols-6">
              <div className="sm:col-span-2">
                <LocationAutocomplete
                  value={locationText}
                  onChange={(v) => {
                    setLocationText(v);
                    if (!v) {
                      setCity("");
                      setLocality("");
                    }
                  }}
                  onSelect={handleSelect}
                  placeholder="City or locality in India..."
                />
              </div>
              <input
                type="number"
                min={0}
                placeholder="Max rent (INR)"
                value={maxRentMajor}
                onChange={(e) => setMaxRentMajor(e.target.value)}
                className="rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
              <select
                value={occupancy}
                onChange={(e) => {
                  const next = e.target.value as OccupancyType | "";
                  setOccupancy(next);
                  findMatches({ occupancy: next });
                }}
                className="rounded-xl border border-slate-300 px-3 py-2 text-sm"
              >
                <option value="">Any Occupancy</option>
                <option value="SINGLE">Single</option>
                <option value="DOUBLE">Double</option>
                <option value="TRIPLE">Triple</option>
              </select>
              <input
                type="date"
                aria-label="Target move-in date"
                value={moveInDate}
                onChange={(e) => setMoveInDate(e.target.value)}
                className="rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-600"
              />
              <button
                type="submit"
                className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white shadow-xs hover:bg-indigo-700"
              >
                Find Matches
              </button>
            </div>

            <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3 text-xs">
              <span className="font-medium text-slate-500">Top hubs:</span>
              {QUICK_HUBS.map((hub) => {
                const active = city === hub;
                return (
                  <button
                    key={hub}
                    type="button"
                    onClick={() => {
                      const next = active ? "" : hub;
                      setCity(next);
                      setLocality("");
                      setLocationText(next);
                      findMatches({ city: next, locality: "" });
                    }}
                    className={`rounded-full px-3 py-1 font-medium transition ${
                      active
                        ? "bg-indigo-600 text-white"
                        : "bg-slate-100 text-slate-700 hover:bg-slate-200"
                    }`}
                  >
                    {hub}
                  </button>
                );
              })}
            </div>
          </form>
        </ClientOnly>

        <div className="mt-8 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {saveToast && (
            <div className="col-span-full flex items-center justify-between rounded-xl bg-indigo-50 px-4 py-2.5 text-sm text-indigo-800">
              <span>
                {saveToast}{" "}
                <Link href="/saved" className="font-semibold underline">
                  View Saved Posts →
                </Link>
              </span>
              <button type="button" onClick={clearFeedback} className="text-xs underline">
                Dismiss
              </button>
            </div>
          )}
          {error && (
            <div className="col-span-full rounded-xl bg-red-50 p-4 text-sm text-red-700">
              {error}
            </div>
          )}
          {loading &&
            [1, 2, 3].map((n) => <ListingCardSkeleton key={n} />)}
          {!loading && !error && matches.length === 0 && (
            <div className="col-span-full rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center">
              <p className="text-sm font-medium text-slate-700">
                No replacement or flatmate listings match these criteria yet.
              </p>
              <button
                type="button"
                onClick={() => {
                  setCity("");
                  setLocality("");
                  setLocationText("");
                  setMaxRentMajor("");
                  setOccupancy("");
                  setMoveInDate("");
                  findMatches({ city: "", locality: "", occupancy: "" });
                }}
                className="mt-3 rounded-xl border border-slate-300 px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
              >
                Show All Replacements
              </button>
            </div>
          )}
          {!loading &&
            matches.map(({ listing, matchScore, matchReasons }) => (
              <ListingCard
                key={listing.id}
                listing={listing}
                saved={Boolean(savedIds[listing.id])}
                onToggleSave={toggleFavorite}
                matchScore={matchScore}
                matchReasons={matchReasons}
              />
            ))}
        </div>
      </main>
    </div>
  );
}
