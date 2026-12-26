"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ListingCardSkeleton } from "@/components/ListingCard";
import { Navbar } from "@/components/Navbar";
import {
  AUTH_SESSION_EVENT,
  ApiClientError,
  apiRequest,
  formatMoneyMinor,
  getStoredAccessToken,
} from "@/lib/api";
import type { FavoriteItem } from "@/lib/types";

type SavedFilter = "ALL" | "AVAILABLE" | "UNAVAILABLE";

interface SavedErrorState {
  message: string;
  requiresAuth: boolean;
}

export default function SavedFavoritesPage() {
  const [items, setItems] = useState<FavoriteItem[]>([]);
  const [filter, setFilter] = useState<SavedFilter>("ALL");
  const [compareIds, setCompareIds] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<SavedErrorState | null>(null);

  async function load() {
    setLoading(true);
    setError(null);
    const hasAccessToken = Boolean(getStoredAccessToken());
    const hasRefreshToken =
      typeof window !== "undefined" && Boolean(window.localStorage.getItem("rentmate_refresh_token"));
    if (!hasAccessToken && !hasRefreshToken) {
      setItems([]);
      setError({ message: "Sign in to view your saved posts.", requiresAuth: true });
      setLoading(false);
      return;
    }

    try {
      const data = await apiRequest<FavoriteItem[]>("/api/v1/favorites");
      setItems(data);
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.status === 401) {
          setError({
            message: "Your session expired. Sign in again to view your saved posts.",
            requiresAuth: true,
          });
        } else {
          setError({
            message: err.message || "Could not load your saved posts.",
            requiresAuth: false,
          });
        }
      } else {
        setError({
          message: "Could not connect to the RentMate API to load saved posts. Please retry.",
          requiresAuth: false,
        });
      }
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load();
    const handleAuthChange = () => {
      void load();
    };
    window.addEventListener(AUTH_SESSION_EVENT, handleAuthChange);
    window.addEventListener("storage", handleAuthChange);
    return () => {
      window.removeEventListener(AUTH_SESSION_EVENT, handleAuthChange);
      window.removeEventListener("storage", handleAuthChange);
    };
  }, []);

  async function remove(listingId: string) {
    await apiRequest(`/api/v1/favorites/${listingId}`, { method: "DELETE" });
    setCompareIds((prev) => prev.filter((id) => id !== listingId));
    await load();
  }

  function toggleCompare(id: string) {
    setCompareIds((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : prev.length < 4 ? [...prev, id] : prev
    );
  }

  const filtered = items.filter((fav) => {
    if (filter === "AVAILABLE") return fav.available;
    if (filter === "UNAVAILABLE") return !fav.available;
    return true;
  });

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-10">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <span className="inline-block rounded-full bg-rose-50 px-3 py-1 text-xs font-semibold text-rose-700">
              Your Shortlist
            </span>
            <h1 className="mt-2 text-3xl font-bold text-slate-900">Saved Posts</h1>
            <p className="mt-1 text-sm text-slate-600">
              Access your saved rentals and flatmate posts anytime, check availability, or compare side-by-side.
            </p>
          </div>
          <div className="flex flex-wrap gap-2 text-xs font-semibold">
            <Link
              href="/my-listings"
              className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-slate-700 hover:bg-slate-50"
            >
              My Posts &amp; Drafts
            </Link>
            <Link
              href="/search"
              className="rounded-xl bg-indigo-600 px-4 py-2 text-white hover:bg-indigo-700"
            >
              Explore Rentals →
            </Link>
          </div>
        </div>

        {!error && !loading && items.length > 0 && (
          <div className="mt-6 flex flex-wrap items-center gap-2 text-xs font-semibold">
            {(
              [
                { id: "ALL", label: `All (${items.length})` },
                { id: "AVAILABLE", label: `Available (${items.filter((i) => i.available).length})` },
                {
                  id: "UNAVAILABLE",
                  label: `Unavailable / Occupied (${items.filter((i) => !i.available).length})`,
                },
              ] as { id: SavedFilter; label: string }[]
            ).map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => setFilter(tab.id)}
                className={`rounded-full px-3.5 py-1.5 transition ${
                  filter === tab.id
                    ? "bg-indigo-600 text-white shadow-xs"
                    : "border border-slate-200 bg-white text-slate-600 hover:bg-slate-50"
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        )}

        {loading && (
          <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {[1, 2, 3].map((n) => (
              <ListingCardSkeleton key={n} />
            ))}
          </div>
        )}

        {error && (
          <div className="mt-6 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm text-amber-900">
            <div>
              {error.message}{" "}
              {error.requiresAuth && (
                <Link href="/auth/login" className="font-semibold underline">
                  Sign in
                </Link>
              )}
            </div>
            {!error.requiresAuth && (
              <button
                type="button"
                onClick={() => void load()}
                className="rounded-xl border border-amber-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-amber-900 hover:bg-amber-100"
              >
                Retry
              </button>
            )}
          </div>
        )}

        {!loading && !error && filtered.length === 0 && (
          <div className="mt-8 rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center">
            <h2 className="text-base font-bold text-slate-900">
              {items.length === 0 ? "No saved posts yet" : "No saved posts in this filter"}
            </h2>
            <p className="mt-1 text-sm text-slate-500">
              Click <strong>♡ Save</strong> on any listing in Explore, Flatmates, or AI Copilot to keep it here.
            </p>
            <div className="mt-4 flex justify-center gap-3">
              <Link
                href="/search"
                className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700"
              >
                Browse Rentals
              </Link>
              <Link
                href="/ai"
                className="rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-2 text-sm font-semibold text-indigo-700 hover:bg-indigo-100"
              >
                Ask AI Copilot ✨
              </Link>
            </div>
          </div>
        )}

        {!loading && !error && filtered.length > 0 && (
          <div className="mt-6 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
            {filtered.map((fav) => (
              <div
                key={fav.favoriteId}
                className="flex flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs transition hover:shadow-md"
              >
                <div className="relative">
                  <Link href={`/listings/${fav.listingId}`} className="block">
                    {fav.listing?.primaryImageUrl ? (
                      <img
                        src={fav.listing.primaryImageUrl}
                        alt={fav.listing.title}
                        className="h-44 w-full object-cover"
                      />
                    ) : (
                      <div className="flex h-44 flex-col items-center justify-center bg-gradient-to-br from-indigo-50 via-slate-50 to-rose-50 px-4 text-center">
                        <span className="rounded-full bg-white px-3 py-1 text-xs font-semibold text-slate-700 shadow-xs">
                          {fav.listing ? fav.listing.listingType.replace("_", " ") : "Saved Post"}
                        </span>
                      </div>
                    )}
                  </Link>
                  <span
                    className={`absolute left-3 top-3 rounded-full px-2.5 py-0.5 text-[11px] font-semibold shadow-xs ${
                      fav.available
                        ? "bg-emerald-600 text-white"
                        : "bg-red-600 text-white"
                    }`}
                  >
                    {fav.available ? "Available" : "Occupied / Removed"}
                  </span>
                  <button
                    type="button"
                    onClick={() => remove(fav.listingId)}
                    className="absolute right-3 top-3 rounded-full bg-white/90 px-2.5 py-1 text-xs font-semibold text-rose-600 shadow-xs hover:bg-white"
                  >
                    ♥ Remove
                  </button>
                </div>

                <div className="flex flex-1 flex-col p-4">
                  {fav.listing ? (
                    <>
                      <p className="text-lg font-bold text-slate-900">
                        {formatMoneyMinor(fav.listing.rentMinor, fav.listing.currency)}
                        <span className="text-xs font-normal text-slate-500">
                          {" "}
                          / {fav.listing.billingPeriod.toLowerCase()}
                        </span>
                      </p>
                      <Link
                        href={`/listings/${fav.listingId}`}
                        className="mt-1 line-clamp-1 text-base font-semibold text-slate-900 hover:text-indigo-600"
                      >
                        {fav.listing.title}
                      </Link>
                      <p className="mt-1 text-xs text-slate-500">
                        {[fav.listing.localityName, fav.listing.cityName].filter(Boolean).join(", ") || "India"}
                      </p>
                      <div className="mt-auto flex items-center justify-between border-t border-slate-100 pt-3 mt-4 text-xs">
                        {fav.available ? (
                          <label className="flex cursor-pointer items-center gap-1.5 text-slate-600">
                            <input
                              type="checkbox"
                              checked={compareIds.includes(fav.listingId)}
                              onChange={() => toggleCompare(fav.listingId)}
                            />
                            Compare
                          </label>
                        ) : (
                          <span className="text-slate-400">Saved {new Date(fav.savedAt).toLocaleDateString("en-IN")}</span>
                        )}
                        <div className="flex items-center gap-3">
                          {fav.listing.sourceAttribution?.sourceUrl && (
                            <a
                              href={fav.listing.sourceAttribution.sourceUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="font-medium text-slate-500 hover:text-indigo-600"
                            >
                              Original Post ↗
                            </a>
                          )}
                          <Link
                            href={`/listings/${fav.listingId}`}
                            className="font-semibold text-indigo-600 hover:underline"
                          >
                            Open Post →
                          </Link>
                        </div>
                      </div>
                    </>
                  ) : (
                    <div className="space-y-2">
                      <p className="text-sm font-medium text-slate-600">
                        This post is no longer available or was removed.
                      </p>
                      <p className="text-xs text-slate-400">
                        Saved on {new Date(fav.savedAt).toLocaleDateString("en-IN")}
                      </p>
                    </div>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}

        {compareIds.length >= 2 && (
          <div className="fixed bottom-6 right-6 z-40 flex items-center gap-3 rounded-2xl bg-slate-900 px-5 py-3 text-sm text-white shadow-xl">
            <span>{compareIds.length} saved posts selected</span>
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
    </div>
  );
}
