"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

interface SourceView {
  provider: {
    id: string;
    providerCode: string;
    displayName: string;
    providerType: string;
    enabled: boolean;
    minimumIntervalSeconds: number;
    feedUrl?: string | null;
  };
  connection?: {
    status: string;
    lastSuccessAt?: string | null;
    lastErrorCode?: string | null;
  } | null;
}

export default function AdminSourcesPage() {
  const [sources, setSources] = useState<SourceView[]>([]);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    try {
      const data = await apiRequest<SourceView[]>("/api/v1/admin/sources");
      setSources(data);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Admin or Data Ops access required.");
    }
  }

  useEffect(() => {
    load();
  }, []);

  async function toggleEnabled(id: string, current: boolean) {
    setMessage(null);
    await apiRequest(`/api/v1/admin/sources/${id}`, {
      method: "PATCH",
      body: JSON.stringify({ enabled: !current }),
    });
    await load();
  }

  async function triggerRun(id: string) {
    setMessage(null);
    const run = await apiRequest<{ id: string; status: string }>(
      `/api/v1/admin/sources/${id}/runs`,
      { method: "POST" }
    );
    setMessage(`Run ${run.id} finished with status: ${run.status}`);
    await load();
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-bold text-slate-900">Source Connectors</h1>
          <Link href="/admin" className="text-sm text-indigo-600 hover:underline">
            ← Back to Console
          </Link>
        </div>
        {error && <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
        {message && (
          <div className="mt-4 rounded-xl bg-indigo-50 p-4 text-sm text-indigo-800">{message}</div>
        )}
        <div className="mt-6 space-y-4">
          {sources.map(({ provider, connection }) => (
            <div
              key={provider.id}
              className="flex flex-col justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center"
            >
              <div>
                <div className="flex items-center gap-2">
                  <span
                    className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                      provider.enabled
                        ? "bg-emerald-50 text-emerald-700"
                        : "bg-slate-100 text-slate-600"
                    }`}
                  >
                    {provider.enabled ? "ENABLED" : "DISABLED"}
                  </span>
                  <span className="text-xs text-slate-500">{provider.providerType}</span>
                </div>
                <h2 className="mt-1 font-semibold text-slate-900">{provider.displayName}</h2>
                <p className="text-xs text-slate-500">
                  Code: {provider.providerCode} • Min interval: {provider.minimumIntervalSeconds}s
                  {connection ? ` • Health: ${connection.status}` : ""}
                </p>
              </div>
              <div className="flex gap-2 text-xs font-semibold">
                <button
                  type="button"
                  onClick={() => toggleEnabled(provider.id, provider.enabled)}
                  className="rounded-lg border border-slate-300 px-3 py-1.5"
                >
                  {provider.enabled ? "Disable" : "Enable"}
                </button>
                <button
                  type="button"
                  onClick={() => triggerRun(provider.id)}
                  className="rounded-lg bg-indigo-600 px-3 py-1.5 text-white"
                >
                  Trigger Run
                </button>
              </div>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
