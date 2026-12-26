"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, clearAuthSession } from "@/lib/api";

export default function SettingsPage() {
  const router = useRouter();
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function handleExport() {
    setError(null);
    setMessage(null);
    try {
      const data = await apiRequest<Record<string, unknown>>("/api/v1/users/me/export");
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: "application/json" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "rentmate-my-data.json";
      a.click();
      URL.revokeObjectURL(url);
      setMessage("Your personal data export has been downloaded.");
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Sign in to export your data.");
    }
  }

  async function handleDeleteAccount() {
    if (!window.confirm("Are you sure you want to permanently delete your account?")) {
      return;
    }
    try {
      await apiRequest("/api/v1/users/me", { method: "DELETE" });
      clearAuthSession();
      router.push("/");
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Could not delete account.");
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-2xl px-6 py-10">
        <h1 className="text-2xl font-bold text-slate-900">Privacy &amp; Account Settings</h1>
        {message && (
          <div className="mt-4 rounded-xl bg-emerald-50 p-4 text-sm text-emerald-700">{message}</div>
        )}
        {error && (
          <div className="mt-4 rounded-xl bg-red-50 p-4 text-sm text-red-700">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}

        <div className="mt-6 space-y-6">
          <div className="rounded-2xl border border-slate-200 bg-white p-6">
            <h2 className="font-semibold text-slate-900">Export Your Data</h2>
            <p className="mt-1 text-xs text-slate-500">
              Download a JSON archive of your profile, preferences, listings, saved items, and inquiries.
            </p>
            <button
              type="button"
              onClick={handleExport}
              className="mt-4 rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white"
            >
              Download My Data (JSON)
            </button>
          </div>

          <div className="rounded-2xl border border-red-200 bg-white p-6">
            <h2 className="font-semibold text-red-700">Delete Account</h2>
            <p className="mt-1 text-xs text-slate-500">
              Revokes all active sessions and anonymizes your account data.
            </p>
            <button
              type="button"
              onClick={handleDeleteAccount}
              className="mt-4 rounded-xl bg-red-600 px-4 py-2 text-sm font-semibold text-white"
            >
              Delete My Account
            </button>
          </div>
        </div>
      </main>
    </div>
  );
}
