"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { AUTH_SESSION_EVENT, apiRequest, getStoredUser } from "@/lib/api";
import type { AuthUserSummary } from "@/lib/types";

export const LIVE_NOTIFICATION_COUNTS_EVENT = "rentmate:live-counts";
export const SOUND_ALERTS_STORAGE_KEY = "rentmate_sound_alerts_enabled";

export interface LiveNotificationItem {
  id: string;
  notificationType: string;
  status: string;
  payload: Record<string, unknown>;
  createdAt: string;
}

interface LiveNotificationsResponse {
  unreadNotifications: number;
  unreadChats: number;
  recentUnread: LiveNotificationItem[];
}

interface ToastAlert {
  id: string;
  title: string;
  body: string;
  href: string;
  kindLabel: string;
}

let sharedAudioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === "undefined") return null;
  const Ctor =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!Ctor) return null;
  if (!sharedAudioCtx) {
    sharedAudioCtx = new Ctor();
  }
  if (sharedAudioCtx.state === "suspended") {
    void sharedAudioCtx.resume().catch(() => {});
  }
  return sharedAudioCtx;
}

export function isSoundAlertsEnabled(): boolean {
  if (typeof window === "undefined") return true;
  try {
    return window.localStorage.getItem(SOUND_ALERTS_STORAGE_KEY) !== "false";
  } catch {
    return true;
  }
}

export function setSoundAlertsEnabled(enabled: boolean): void {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(SOUND_ALERTS_STORAGE_KEY, enabled ? "true" : "false");
  } catch {
    // ignore storage quota errors
  }
}

export function playNotificationSound(): boolean {
  try {
    const ctx = getAudioContext();
    if (!ctx) return false;
    const now = ctx.currentTime;
    const notes = [587.33, 880]; // Pleasant D5 -> A5 two-tone alert chime
    notes.forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      const start = now + idx * 0.13;
      const end = start + 0.28;
      osc.type = "sine";
      osc.frequency.setValueAtTime(freq, start);
      gain.gain.setValueAtTime(0.0001, start);
      gain.gain.exponentialRampToValueAtTime(0.16, start + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, end);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(start);
      osc.stop(end + 0.02);
    });
    return true;
  } catch {
    return false;
  }
}

function formatToast(item: LiveNotificationItem): ToastAlert {
  const p = item.payload ?? {};
  const listingTitle = String(p.listingTitle ?? "your listing");
  const senderName = String(p.senderName ?? "Someone");
  const preview = typeof p.messagePreview === "string" ? p.messagePreview : "";
  const listingId = typeof p.listingId === "string" ? p.listingId : "";

  if (item.notificationType === "CHAT_MESSAGE_RECEIVED") {
    return {
      id: item.id,
      kindLabel: "New Chat Message",
      title: `${senderName} • ${listingTitle}`,
      body: preview || "Sent you a new chat message.",
      href: "/inquiries",
    };
  }
  if (item.notificationType === "INQUIRY_RECEIVED") {
    return {
      id: item.id,
      kindLabel: "New Inquiry",
      title: `${senderName} inquired on ${listingTitle}`,
      body: preview || "Open inbox to read and reply.",
      href: "/inquiries",
    };
  }
  if (item.notificationType === "SAVED_SEARCH_MATCH") {
    const searchName = String(p.savedSearchName ?? "Saved Alert");
    return {
      id: item.id,
      kindLabel: "Alert Match",
      title: `New match for ${searchName}`,
      body: listingTitle,
      href: listingId ? `/listings/${listingId}` : "/notifications",
    };
  }
  return {
    id: item.id,
    kindLabel: "Notification",
    title: listingTitle,
    body: preview || "You have a new update on RentMate AI.",
    href: "/notifications",
  };
}

export function LiveNotificationsClient() {
  const [user, setUser] = useState<AuthUserSummary | null>(null);
  const [toasts, setToasts] = useState<ToastAlert[]>([]);
  const [soundEnabled, setSoundEnabledState] = useState(true);
  const [browserPerm, setBrowserPerm] = useState<NotificationPermission | "unsupported">(
    "unsupported"
  );
  const seenIdsRef = useRef<Set<string>>(new Set());
  const initializedRef = useRef(false);

  useEffect(() => {
    const syncAuth = () => {
      const stored = getStoredUser();
      setUser(stored);
      initializedRef.current = false;
      seenIdsRef.current = new Set();
      if (stored && typeof window !== "undefined") {
        try {
          const raw = window.sessionStorage.getItem(`rentmate_seen_notifs_${stored.id}`);
          if (raw) {
            const arr = JSON.parse(raw);
            if (Array.isArray(arr)) {
              seenIdsRef.current = new Set(arr.map(String));
              initializedRef.current = true;
            }
          }
        } catch {
          // ignore
        }
      }
    };

    syncAuth();
    setSoundEnabledState(isSoundAlertsEnabled());
    if (typeof window !== "undefined" && "Notification" in window) {
      setBrowserPerm(window.Notification.permission);
    }

    const unlockAudio = () => {
      getAudioContext();
    };
    window.addEventListener("pointerdown", unlockAudio, { once: true });
    window.addEventListener("keydown", unlockAudio, { once: true });
    window.addEventListener(AUTH_SESSION_EVENT, syncAuth);
    window.addEventListener("storage", syncAuth);
    return () => {
      window.removeEventListener("pointerdown", unlockAudio);
      window.removeEventListener("keydown", unlockAudio);
      window.removeEventListener(AUTH_SESSION_EVENT, syncAuth);
      window.removeEventListener("storage", syncAuth);
    };
  }, []);

  useEffect(() => {
    if (!user || typeof window === "undefined") {
      setToasts([]);
      return;
    }

    let cancelled = false;
    const storageKey = `rentmate_seen_notifs_${user.id}`;

    const persistSeen = () => {
      try {
        const recent = Array.from(seenIdsRef.current).slice(-100);
        window.sessionStorage.setItem(storageKey, JSON.stringify(recent));
      } catch {
        // ignore
      }
    };

    const pollLive = async () => {
      if (cancelled || document.visibilityState === "hidden") return;
      try {
        const res = await apiRequest<LiveNotificationsResponse>("/api/v1/notifications/live");
        if (cancelled || !res) return;

        window.dispatchEvent(
          new CustomEvent(LIVE_NOTIFICATION_COUNTS_EVENT, {
            detail: {
              unreadChats: res.unreadChats ?? 0,
              unreadNotifications: res.unreadNotifications ?? 0,
            },
          })
        );

        const items = res.recentUnread ?? [];
        if (!initializedRef.current) {
          items.forEach((item) => seenIdsRef.current.add(item.id));
          initializedRef.current = true;
          persistSeen();
          return;
        }

        const freshItems = items.filter((item) => !seenIdsRef.current.has(item.id));
        if (freshItems.length > 0) {
          freshItems.forEach((item) => seenIdsRef.current.add(item.id));
          persistSeen();

          const formatted = freshItems.slice(0, 3).map(formatToast);
          setToasts((prev) => [...formatted, ...prev].slice(0, 4));

          if (isSoundAlertsEnabled()) {
            playNotificationSound();
          }

          if (
            "Notification" in window &&
            window.Notification.permission === "granted"
          ) {
            formatted.forEach((t) => {
              try {
                const n = new window.Notification(t.title, {
                  body: t.body,
                  tag: t.id,
                });
                n.onclick = () => {
                  window.focus();
                  window.location.assign(t.href);
                };
              } catch {
                // ignore browser notification constructor issues
              }
            });
          }
        }
      } catch {
        // Ignore transient offline/auth failures cleanly
      }
    };

    const initialTimer = window.setTimeout(() => void pollLive(), 1200);
    const intervalTimer = window.setInterval(() => void pollLive(), 12000);
    const onVisible = () => {
      if (document.visibilityState === "visible") {
        void pollLive();
      }
    };
    document.addEventListener("visibilitychange", onVisible);
    window.addEventListener("focus", onVisible);

    return () => {
      cancelled = true;
      window.clearTimeout(initialTimer);
      window.clearInterval(intervalTimer);
      document.removeEventListener("visibilitychange", onVisible);
      window.removeEventListener("focus", onVisible);
    };
  }, [user]);

  function dismissToast(id: string) {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }

  function handleMarkReadAndClose(id: string) {
    dismissToast(id);
    void apiRequest(`/api/v1/notifications/${id}/read`, { method: "PATCH" }).catch(() => {});
  }

  function toggleSound() {
    const next = !soundEnabled;
    setSoundEnabledState(next);
    setSoundAlertsEnabled(next);
    if (next) {
      playNotificationSound();
    }
  }

  async function enableBrowserNotifications() {
    if (typeof window === "undefined" || !("Notification" in window)) return;
    try {
      const perm = await window.Notification.requestPermission();
      setBrowserPerm(perm);
    } catch {
      // ignore
    }
  }

  if (!user || toasts.length === 0) {
    return null;
  }

  return (
    <div
      aria-live="polite"
      className="fixed bottom-4 right-4 z-50 flex w-[calc(100vw-2rem)] max-w-sm flex-col gap-2.5"
    >
      {toasts.map((toast) => (
        <div
          key={toast.id}
          role="status"
          className="rounded-2xl border border-indigo-200 bg-white p-4 shadow-xl ring-1 ring-slate-900/5"
        >
          <div className="flex items-start justify-between gap-2">
            <span className="inline-flex items-center gap-1 rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-bold text-indigo-700">
              🔔 {toast.kindLabel}
            </span>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={toggleSound}
                title={soundEnabled ? "Mute alert sound" : "Enable alert sound"}
                className="rounded-lg px-1.5 py-0.5 text-xs text-slate-500 hover:bg-slate-100"
              >
                {soundEnabled ? "🔊" : "🔇"}
              </button>
              <button
                type="button"
                aria-label="Dismiss notification"
                onClick={() => dismissToast(toast.id)}
                className="rounded-lg px-1.5 py-0.5 text-xs font-semibold text-slate-400 hover:bg-slate-100 hover:text-slate-700"
              >
                ✕
              </button>
            </div>
          </div>

          <p className="mt-1.5 text-sm font-bold text-slate-900">{toast.title}</p>
          <p className="mt-1 line-clamp-2 text-xs text-slate-600">{toast.body}</p>

          <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
            <Link
              href={toast.href}
              onClick={() => handleMarkReadAndClose(toast.id)}
              className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700"
            >
              Open &amp; Reply →
            </Link>
            {browserPerm === "default" && (
              <button
                type="button"
                onClick={enableBrowserNotifications}
                className="text-[11px] font-medium text-indigo-600 hover:underline"
              >
                Enable browser popups
              </button>
            )}
          </div>
        </div>
      ))}
    </div>
  );
}
