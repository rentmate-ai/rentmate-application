"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

interface AdminMetrics {
  activeListingsTotal: number;
  externalActiveListings: number;
  pendingReviewCount: number;
  openReportsCount: number;
  registeredSourcesCount: number;
}

export default function AdminDashboardPage() {
  const [metrics, setMetrics] = useState<AdminMetrics | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    apiRequest<AdminMetrics>("/api/v1/admin/metrics")
      .then(setMetrics)
      .catch((err) =>
        setError(
          err instanceof ApiClientError
            ? err.message
            : "Admin or Data Ops role required to view console."
        )
      );
  }, []);

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <h1 className="text-2xl font-bold text-slate-900">Admin &amp; Data Operations Console</h1>
        {error && (
          <div className="mt-4 rounded-xl bg-amber-50 p-4 text-sm text-amber-800">{error}</div>
        )}

        {metrics && (
          <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
            <div className="rounded-2xl border border-slate-200 bg-white p-4">
              <p className="text-xs text-slate-500">Active Listings</p>
              <p className="mt-1 text-2xl font-bold text-slate-900">{metrics.activeListingsTotal}</p>
            </div>
            <div className="rounded-2xl border border-slate-200 bg-white p-4">
              <p className="text-xs text-slate-500">Imported Active</p>
              <p className="mt-1 text-2xl font-bold text-slate-900">{metrics.externalActiveListings}</p>
            </div>
            <div className="rounded-2xl border border-slate-200 bg-white p-4">
              <p className="text-xs text-slate-500">Review Queue</p>
              <p className="mt-1 text-2xl font-bold text-amber-600">{metrics.pendingReviewCount}</p>
            </div>
            <div className="rounded-2xl border border-slate-200 bg-white p-4">
              <p className="text-xs text-slate-500">Open Reports</p>
              <p className="mt-1 text-2xl font-bold text-red-600">{metrics.openReportsCount}</p>
            </div>
            <div className="rounded-2xl border border-slate-200 bg-white p-4">
              <p className="text-xs text-slate-500">Registered Sources</p>
              <p className="mt-1 text-2xl font-bold text-indigo-600">{metrics.registeredSourcesCount}</p>
            </div>
          </div>
        )}

        <div className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Link
            href="/admin/listings"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs hover:border-indigo-300"
          >
            <h2 className="font-semibold text-slate-900">Listing Review Queue</h2>
            <p className="mt-1 text-xs text-slate-500">Approve or reject flagged &amp; uncertain listings.</p>
          </Link>
          <Link
            href="/admin/reports"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs hover:border-indigo-300"
          >
            <h2 className="font-semibold text-slate-900">User Reports</h2>
            <p className="mt-1 text-xs text-slate-500">Review scam, duplicate, and stale reports.</p>
          </Link>
          <Link
            href="/admin/sources"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs hover:border-indigo-300"
          >
            <h2 className="font-semibold text-slate-900">Source Connectors</h2>
            <p className="mt-1 text-xs text-slate-500">Enable approved feeds and trigger runs.</p>
          </Link>
          <Link
            href="/admin/ingestion-runs"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs hover:border-indigo-300"
          >
            <h2 className="font-semibold text-slate-900">Ingestion Runs</h2>
            <p className="mt-1 text-xs text-slate-500">Inspect fetch counts, errors, and rate limits.</p>
          </Link>
        </div>
      </main>
    </div>
  );
}
