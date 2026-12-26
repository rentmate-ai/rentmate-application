"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

interface IngestionRun {
  id: string;
  providerCode: string;
  startedAt: string;
  status: string;
  recordsFetched: number;
  recordsCreated: number;
  recordsUpdated: number;
  recordsSkipped: number;
  recordsFailed: number;
}

export default function AdminIngestionRunsPage() {
  const [runs, setRuns] = useState<IngestionRun[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    apiRequest<IngestionRun[]>("/api/v1/admin/ingestion-runs")
      .then(setRuns)
      .catch((err) =>
        setError(err instanceof ApiClientError ? err.message : "Admin or Data Ops access required.")
      );
  }, []);

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">Ingestion Run History</h1>
          <Link href="/admin" className="text-sm text-indigo-600 hover:underline">
            ← Back to Console
          </Link>
        </div>
        {error && <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
        <div className="mt-6 overflow-x-auto rounded-2xl border border-slate-200 bg-white">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-slate-200 bg-slate-50 text-slate-600">
              <tr>
                <th className="p-3">Provider</th>
                <th className="p-3">Status</th>
                <th className="p-3">Fetched</th>
                <th className="p-3">Created</th>
                <th className="p-3">Updated</th>
                <th className="p-3">Skipped</th>
                <th className="p-3">Failed</th>
                <th className="p-3">Started</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {runs.map((r) => (
                <tr key={r.id}>
                  <td className="p-3 font-medium text-slate-900">{r.providerCode}</td>
                  <td className="p-3 font-semibold">{r.status}</td>
                  <td className="p-3">{r.recordsFetched}</td>
                  <td className="p-3">{r.recordsCreated}</td>
                  <td className="p-3">{r.recordsUpdated}</td>
                  <td className="p-3">{r.recordsSkipped}</td>
                  <td className="p-3">{r.recordsFailed}</td>
                  <td className="p-3 text-slate-500">
                    {new Date(r.startedAt).toLocaleString("en-IN")}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </main>
    </div>
  );
}
