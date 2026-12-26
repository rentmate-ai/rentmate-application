"use client";

import Link from "next/link";
import { FormEvent, useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";
import type { UserProfile } from "@/lib/types";

export default function ProfilePage() {
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [displayName, setDisplayName] = useState("");
  const [city, setCity] = useState("");
  const [contactPreference, setContactPreference] = useState("INQUIRY_FORM");
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    apiRequest<UserProfile>("/api/v1/users/me")
      .then((data) => {
        setProfile(data);
        setDisplayName(data.displayName);
        setCity(data.city ?? "");
        setContactPreference(data.contactPreference ?? "INQUIRY_FORM");
      })
      .catch((err) => {
        setError(err instanceof ApiClientError ? err.message : "Please sign in first.");
      })
      .finally(() => setLoading(false));
  }, []);

  async function handleSave(e: FormEvent) {
    e.preventDefault();
    setMessage(null);
    setError(null);
    try {
      const updated = await apiRequest<UserProfile>("/api/v1/users/me", {
        method: "PATCH",
        body: JSON.stringify({ displayName, city, contactPreference }),
      });
      setProfile(updated);
      setMessage("Profile updated.");
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Update failed.");
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-2xl px-6 py-10">
        <h1 className="text-2xl font-bold text-slate-900">Profile &amp; Account</h1>
        {loading && <p className="mt-4 text-sm text-slate-600">Loading profile...</p>}
        {error && !profile && (
          <div className="mt-4 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-800">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}
        {profile && (
          <form
            onSubmit={handleSave}
            className="mt-6 space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-sm"
          >
            <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
              <span>Email: {profile.email}</span>
              <span
                className={`rounded-full px-2.5 py-0.5 font-semibold ${
                  profile.emailVerified
                    ? "bg-emerald-50 text-emerald-700"
                    : "bg-amber-50 text-amber-700"
                }`}
              >
                {profile.emailVerified ? "Email Verified" : "Pending Email Verification"}
              </span>
            </div>
            {message && (
              <div className="rounded-lg bg-emerald-50 px-4 py-2 text-sm text-emerald-700">
                {message}
              </div>
            )}
            {error && (
              <div className="rounded-lg bg-red-50 px-4 py-2 text-sm text-red-700">{error}</div>
            )}
            <div>
              <label className="block text-sm font-medium text-slate-700">Display Name</label>
              <input
                type="text"
                required
                minLength={2}
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-700">City (India)</label>
              <input
                type="text"
                value={city}
                onChange={(e) => setCity(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-slate-700">
                Default Contact Preference
              </label>
              <select
                value={contactPreference}
                onChange={(e) => setContactPreference(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              >
                <option value="INQUIRY_FORM">In-app inquiry form</option>
                <option value="AUTHENTICATED_USERS">Reveal to verified signed-in users</option>
              </select>
            </div>
            <button
              type="submit"
              className="rounded-xl bg-indigo-600 px-5 py-2 text-sm font-semibold text-white hover:bg-indigo-700"
            >
              Save Changes
            </button>
          </form>
        )}
      </main>
    </div>
  );
}
