"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, formatMoneyMinor } from "@/lib/api";
import type { AdminListingDetail, ListingSummary } from "@/lib/types";

export default function AdminListingsPage() {
  const [queue, setQueue] = useState<ListingSummary[]>([]);
  const [allPosts, setAllPosts] = useState<AdminListingDetail[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [actionMsg, setActionMsg] = useState<string | null>(null);

  async function load() {
    try {
      const [queueData, allData] = await Promise.all([
        apiRequest<ListingSummary[]>("/api/v1/admin/listings/review-queue"),
        apiRequest<AdminListingDetail[]>("/api/v1/admin/listings"),
      ]);
      setQueue(queueData);
      setAllPosts(allData);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Admin access required.");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function decide(id: string, action: "approve" | "reject") {
    setActionMsg(null);
    await apiRequest(`/api/v1/admin/listings/${id}/${action}`, {
      method: "POST",
      body: JSON.stringify({ note: `${action}d via admin console` }),
    });
    setActionMsg(`Listing ${action}d.`);
    await load();
  }

  async function toggleBlock(item: AdminListingDetail) {
    setActionMsg(null);
    const isBlocked = item.status === "REJECTED" || item.status === "REMOVED";
    await apiRequest(
      `/api/v1/admin/listings/${item.id}/${isBlocked ? "unblock" : "block"}`,
      {
        method: "POST",
        body: JSON.stringify({
          reason: isBlocked ? "Restored from Admin Listings" : "Blocked from Admin Listings",
        }),
      }
    );
    setActionMsg(isBlocked ? "Post unblocked." : "Post blocked.");
    await load();
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">Listing Moderation &amp; Control</h1>
          <Link href="/admin" className="text-sm font-semibold text-indigo-600 hover:underline">
            ← Back to Admin Control Center
          </Link>
        </div>
        {error && <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
        {actionMsg && (
          <div className="mt-4 rounded-xl bg-indigo-50 p-3 text-xs font-medium text-indigo-800">
            {actionMsg}
          </div>
        )}

        <section className="mt-6">
          <h2 className="text-base font-bold text-slate-900">
            Pending Review Queue ({queue.length})
          </h2>
          <div className="mt-3 space-y-3">
            {queue.length === 0 && !error && (
              <p className="rounded-xl border border-slate-200 bg-white p-4 text-sm text-slate-500">
                No listings pending review.
              </p>
            )}
            {queue.map((item) => (
              <div
                key={item.id}
                className="flex flex-col justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center"
              >
                <div>
                  <h3 className="font-semibold text-slate-900">{item.title}</h3>
                  <p className="text-xs text-slate-500">
                    {item.localityName ? `${item.localityName}, ` : ""}
                    {item.cityName} · {formatMoneyMinor(item.rentMinor, item.currency)}
                  </p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => decide(item.id, "approve")}
                    className="rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    Approve
                  </button>
                  <button
                    type="button"
                    onClick={() => decide(item.id, "reject")}
                    className="rounded-xl bg-red-600 px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    Reject
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="mt-10">
          <h2 className="text-base font-bold text-slate-900">
            All Platform Posts ({allPosts.length})
          </h2>
          <div className="mt-3 space-y-3">
            {allPosts.map((item) => {
              const isBlocked = item.status === "REJECTED" || item.status === "REMOVED";
              return (
                <div
                  key={item.id}
                  className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-4"
                >
                  <div>
                    <div className="flex items-center gap-2">
                      <Link
                        href={`/listings/${item.id}`}
                        className="text-sm font-bold text-slate-900 hover:underline"
                      >
                        {item.title}
                      </Link>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          item.status === "ACTIVE"
                            ? "bg-emerald-100 text-emerald-700"
                            : isBlocked
                              ? "bg-red-100 text-red-700"
                              : "bg-slate-100 text-slate-600"
                        }`}
                      >
                        {item.status}
                      </span>
                    </div>
                    <p className="text-xs text-slate-500">
                      Owner: {item.ownerDisplayName} ({item.ownerEmail ?? "n/a"}) ·{" "}
                      {item.cityName ?? "Unknown"} · Reports: {item.reportCount}
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => toggleBlock(item)}
                    className={`rounded-xl px-3.5 py-1.5 text-xs font-semibold text-white ${
                      isBlocked
                        ? "bg-emerald-600 hover:bg-emerald-700"
                        : "bg-red-600 hover:bg-red-700"
                    }`}
                  >
                    {isBlocked ? "Unblock" : "Block Post"}
                  </button>
                </div>
              );
            })}
          </div>
        </section>
      </main>
    </div>
  );
}
