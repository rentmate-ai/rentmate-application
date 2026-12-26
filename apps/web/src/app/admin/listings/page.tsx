"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, formatMoneyMinor } from "@/lib/api";
import type { ListingSummary } from "@/lib/types";

export default function AdminReviewQueuePage() {
  const [items, setItems] = useState<ListingSummary[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const data = await apiRequest<ListingSummary[]>("/api/v1/admin/listings/review-queue");
      setItems(data);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Admin access required.");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function decide(id: string, action: "approve" | "reject") {
    await apiRequest(`/api/v1/admin/listings/${id}/${action}`, {
      method: "POST",
      body: JSON.stringify({ reason: `Moderator ${action}` }),
    });
    await load();
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">Listing Review Queue</h1>
          <Link href="/admin" className="text-sm text-indigo-600 hover:underline">
            ← Back to Console
          </Link>
        </div>
        {error && <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
        <div className="mt-6 space-y-4">
          {items.length === 0 && !error && (
            <p className="text-sm text-slate-500">Review queue is empty.</p>
          )}
          {items.map((item) => (
            <div
              key={item.id}
              className="flex flex-col justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center"
            >
              <div>
                <span className="text-xs font-semibold text-indigo-600">{item.sourceType}</span>
                <h2 className="font-semibold text-slate-900">{item.title}</h2>
                <p className="text-xs text-slate-500">
                  {formatMoneyMinor(item.rentMinor, item.currency)} •{" "}
                  {[item.localityName, item.cityName].filter(Boolean).join(", ")}
                </p>
              </div>
              <div className="flex gap-2 text-xs font-semibold">
                <button
                  type="button"
                  onClick={() => decide(item.id, "approve")}
                  className="rounded-lg bg-emerald-600 px-3 py-1.5 text-white"
                >
                  Approve
                </button>
                <button
                  type="button"
                  onClick={() => decide(item.id, "reject")}
                  className="rounded-lg bg-red-600 px-3 py-1.5 text-white"
                >
                  Reject
                </button>
              </div>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
