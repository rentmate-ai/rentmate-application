"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

interface ReportItem {
  id: string;
  listingId?: string | null;
  reason: string;
  description?: string | null;
  status: string;
  createdAt: string;
}

export default function AdminReportsPage() {
  const [reports, setReports] = useState<ReportItem[]>([]);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const data = await apiRequest<ReportItem[]>("/api/v1/admin/reports");
      setReports(data);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Admin access required.");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function resolve(id: string, status: "RESOLVED_ACTIONED" | "RESOLVED_DISMISSED") {
    await apiRequest(`/api/v1/admin/reports/${id}/resolve`, {
      method: "POST",
      body: JSON.stringify({ status, resolutionNote: "Reviewed in admin console" }),
    });
    await load();
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">Open Reports</h1>
          <Link href="/admin" className="text-sm text-indigo-600 hover:underline">
            ← Back to Console
          </Link>
        </div>
        {error && <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
        <div className="mt-6 space-y-4">
          {reports.length === 0 && !error && (
            <p className="text-sm text-slate-500">No open reports.</p>
          )}
          {reports.map((r) => (
            <div
              key={r.id}
              className="flex flex-col justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center"
            >
              <div>
                <span className="rounded-full bg-red-50 px-2.5 py-0.5 text-xs font-semibold text-red-700">
                  {r.reason}
                </span>
                <p className="mt-2 text-sm text-slate-800">{r.description || "No details provided."}</p>
                {r.listingId && (
                  <Link
                    href={`/listings/${r.listingId}`}
                    className="mt-1 inline-block text-xs text-indigo-600 underline"
                  >
                    Listing: {r.listingId}
                  </Link>
                )}
              </div>
              <div className="flex gap-2 text-xs font-semibold">
                <button
                  type="button"
                  onClick={() => resolve(r.id, "RESOLVED_ACTIONED")}
                  className="rounded-lg bg-indigo-600 px-3 py-1.5 text-white"
                >
                  Action Taken
                </button>
                <button
                  type="button"
                  onClick={() => resolve(r.id, "RESOLVED_DISMISSED")}
                  className="rounded-lg border border-slate-300 px-3 py-1.5 text-slate-700"
                >
                  Dismiss
                </button>
              </div>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
