"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, formatMoneyMinor } from "@/lib/api";
import type { ListingSummary } from "@/lib/types";

export default function MyListingsPage() {
  const [listings, setListings] = useState<ListingSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const data = await apiRequest<ListingSummary[]>("/api/v1/users/me/listings");
      setListings(data);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Sign in to manage listings.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function runAction(id: string, action: "publish" | "pause" | "mark-occupied" | "confirm-availability") {
    try {
      await apiRequest(`/api/v1/listings/${id}/${action}`, { method: "POST" });
      await load();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Action failed.");
    }
  }

  async function handleDelete(id: string) {
    try {
      await apiRequest(`/api/v1/listings/${id}`, { method: "DELETE" });
      await load();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Delete failed.");
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-6 sm:py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">My Listings</h1>
          <Link
            href="/post"
            className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700"
          >
            + New Listing
          </Link>
        </div>

        {loading && <p className="mt-6 text-sm text-slate-600">Loading your listings...</p>}
        {error && (
          <div className="mt-4 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}

        {!loading && listings.length === 0 && !error && (
          <div className="mt-8 rounded-2xl border border-slate-200 bg-white p-8 text-center">
            <p className="text-sm text-slate-600">You have not posted any listings yet.</p>
            <Link
              href="/post"
              className="mt-4 inline-block rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white"
            >
              Create your first listing
            </Link>
          </div>
        )}

        <div className="mt-6 space-y-4">
          {listings.map((item) => (
            <div
              key={item.id}
              className="flex flex-col justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:flex-row sm:items-center"
            >
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <span
                    className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                      item.status === "ACTIVE"
                        ? "bg-emerald-100 text-emerald-700"
                        : item.status === "RENTED"
                          ? "bg-amber-100 text-amber-800"
                          : "bg-slate-100 text-slate-700"
                    }`}
                  >
                    {item.status === "RENTED" ? "OCCUPIED" : item.status}
                  </span>
                  <span className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-medium text-indigo-700">
                    {item.listingType.replace("_", " ")}
                  </span>
                </div>
                <Link
                  href={`/listings/${item.id}`}
                  className="mt-2 block text-lg font-semibold text-slate-900 hover:text-indigo-600"
                >
                  {item.title}
                </Link>
                <p className="text-sm text-slate-600">
                  {formatMoneyMinor(item.rentMinor, item.currency)} /{" "}
                  {item.billingPeriod.toLowerCase()} •{" "}
                  {[item.localityName, item.cityName].filter(Boolean).join(", ")}
                </p>
              </div>
              <div className="flex flex-wrap gap-2 text-xs font-medium">
                <Link
                  href={`/post/${item.id}/edit`}
                  className="rounded-lg border border-slate-300 px-3 py-1.5 hover:bg-slate-50"
                >
                  Edit
                </Link>
                {(item.status === "DRAFT" || item.status === "PAUSED" || item.status === "RENTED") && (
                  <button
                    type="button"
                    onClick={() => runAction(item.id, "publish")}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-white hover:bg-emerald-700"
                  >
                    {item.status === "RENTED" ? "Mark Available" : "Publish"}
                  </button>
                )}
                {item.status === "ACTIVE" && (
                  <>
                    <button
                      type="button"
                      onClick={() => runAction(item.id, "confirm-availability")}
                      className="rounded-lg border border-emerald-600 px-3 py-1.5 text-emerald-700 hover:bg-emerald-50"
                    >
                      Confirm Fresh
                    </button>
                    <button
                      type="button"
                      onClick={() => runAction(item.id, "pause")}
                      className="rounded-lg border border-amber-500 px-3 py-1.5 text-amber-700 hover:bg-amber-50"
                    >
                      Pause
                    </button>
                    <button
                      type="button"
                      onClick={() => runAction(item.id, "mark-occupied")}
                      className="rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-amber-800 hover:bg-amber-100"
                    >
                      Mark Occupied
                    </button>
                  </>
                )}
                {confirmDeleteId !== item.id ? (
                  <button
                    type="button"
                    onClick={() => setConfirmDeleteId(item.id)}
                    className="rounded-lg border border-red-200 px-3 py-1.5 text-red-600 hover:bg-red-50"
                  >
                    Delete
                  </button>
                ) : (
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => {
                        setConfirmDeleteId(null);
                        handleDelete(item.id);
                      }}
                      className="rounded-lg bg-red-600 px-3 py-1.5 text-white hover:bg-red-700"
                    >
                      Confirm Delete
                    </button>
                    <button
                      type="button"
                      onClick={() => setConfirmDeleteId(null)}
                      className="rounded-lg border border-slate-300 px-2 py-1.5 text-slate-600 hover:bg-slate-50"
                    >
                      Cancel
                    </button>
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
