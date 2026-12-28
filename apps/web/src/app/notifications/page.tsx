"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import {
  isSoundAlertsEnabled,
  playNotificationSound,
  setSoundAlertsEnabled,
} from "@/components/LiveNotificationsClient";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

interface NotificationItem {
  id: string;
  notificationType: string;
  status: string;
  payload: Record<string, unknown>;
  createdAt: string;
}

interface NotificationPrefs {
  inAppEnabled: boolean;
  emailEnabled: boolean;
  smsEnabled: boolean;
}

export default function NotificationsPage() {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [prefs, setPrefs] = useState<NotificationPrefs | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [soundEnabled, setSoundEnabled] = useState(true);
  const [browserPerm, setBrowserPerm] = useState<NotificationPermission | "unsupported">(
    "unsupported"
  );

  async function load() {
    try {
      const [notifs, prefData] = await Promise.all([
        apiRequest<NotificationItem[]>("/api/v1/notifications"),
        apiRequest<NotificationPrefs>("/api/v1/notification-preferences"),
      ]);
      setItems(notifs);
      setPrefs(prefData);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Sign in to view notifications.");
    }
  }

  useEffect(() => {
    setSoundEnabled(isSoundAlertsEnabled());
    if (typeof window !== "undefined" && "Notification" in window) {
      setBrowserPerm(window.Notification.permission);
    }
    load();
  }, []);

  async function enableBrowserPush() {
    if (typeof window === "undefined" || !("Notification" in window)) return;
    const perm = await window.Notification.requestPermission();
    setBrowserPerm(perm);
    if (perm === "granted") {
      new window.Notification("RentMate AI Push Alerts Enabled", {
        body: "You will hear a chime and see popups while active on RentMate AI.",
      });
    }
  }

  async function markRead(id: string) {
    await apiRequest(`/api/v1/notifications/${id}/read`, { method: "PATCH" });
    await load();
  }

  async function togglePref(key: "inAppEnabled" | "emailEnabled") {
    if (!prefs) return;
    const updated = { ...prefs, [key]: !prefs[key] };
    const saved = await apiRequest<NotificationPrefs>("/api/v1/notification-preferences", {
      method: "PUT",
      body: JSON.stringify(updated),
    });
    setPrefs(saved);
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-4xl px-6 py-10">
        <h1 className="text-2xl font-bold text-slate-900">Notifications &amp; Alert Preferences</h1>
        {error && (
          <div className="mt-4 rounded-xl bg-amber-50 p-4 text-sm text-amber-800">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}

        {prefs && (
          <div className="mt-6 flex flex-wrap items-center gap-6 rounded-2xl border border-slate-200 bg-white p-5 text-sm">
            <label className="flex items-center gap-2 font-medium text-slate-700">
              <input
                type="checkbox"
                checked={prefs.inAppEnabled}
                onChange={() => togglePref("inAppEnabled")}
              />
              In-App Alerts
            </label>
            <label className="flex items-center gap-2 font-medium text-slate-700">
              <input
                type="checkbox"
                checked={prefs.emailEnabled}
                onChange={() => togglePref("emailEnabled")}
              />
              Email Alerts (only when offline)
            </label>
            <label className="flex items-center gap-2 font-medium text-slate-700">
              <input
                type="checkbox"
                checked={soundEnabled}
                onChange={() => {
                  const next = !soundEnabled;
                  setSoundEnabled(next);
                  setSoundAlertsEnabled(next);
                  if (next) playNotificationSound();
                }}
              />
              Alert Sound Chime
            </label>
            <button
              type="button"
              onClick={() => playNotificationSound()}
              className="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
            >
              🔊 Test Sound
            </button>
            {browserPerm !== "unsupported" && (
              <button
                type="button"
                onClick={enableBrowserPush}
                disabled={browserPerm === "granted"}
                className="rounded-lg bg-indigo-50 px-3 py-1.5 text-xs font-semibold text-indigo-700 hover:bg-indigo-100 disabled:opacity-70"
              >
                {browserPerm === "granted"
                  ? "✓ Browser Push Active"
                  : browserPerm === "denied"
                    ? "Browser Push Blocked (check site settings)"
                    : "🔔 Enable Browser Push Popups"}
              </button>
            )}
          </div>
        )}

        <div className="mt-6 space-y-3">
          {items.length === 0 && !error && (
            <p className="text-sm text-slate-500">No notifications yet.</p>
          )}
          {items.map((n) => (
            <div
              key={n.id}
              className={`flex items-center justify-between rounded-2xl border p-4 ${
                n.status === "UNREAD"
                  ? "border-indigo-200 bg-indigo-50/40"
                  : "border-slate-200 bg-white"
              }`}
            >
              <div>
                <span className="text-xs font-semibold text-indigo-600">{n.notificationType}</span>
                <p className="mt-1 text-sm font-medium text-slate-900">
                  {String(n.payload?.listingTitle ?? "Notification")}
                </p>
                {Boolean(n.payload?.listingId) && (
                  <Link
                    href={`/listings/${String(n.payload.listingId)}`}
                    className="text-xs text-indigo-600 underline"
                  >
                    View listing
                  </Link>
                )}
              </div>
              {n.status === "UNREAD" && (
                <button
                  type="button"
                  onClick={() => markRead(n.id)}
                  className="rounded-lg border border-slate-300 bg-white px-3 py-1 text-xs font-medium"
                >
                  Mark Read
                </button>
              )}
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
