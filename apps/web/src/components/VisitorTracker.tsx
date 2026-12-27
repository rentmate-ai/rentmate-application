"use client";

import { useEffect, useRef } from "react";
import { usePathname } from "next/navigation";
import { getStoredAccessToken } from "@/lib/api";
import { env } from "@/lib/env";

const VISITOR_KEY = "rentmate_visitor_id";
const SESSION_KEY = "rentmate_session_id";

function getOrCreateStorageId(storage: Storage, key: string, prefix: string): string {
  try {
    const existing = storage.getItem(key);
    if (existing) return existing;
    const generated =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
    storage.setItem(key, generated);
    return generated;
  } catch {
    return `${prefix}-${Date.now()}`;
  }
}

function detectDeviceType(): "MOBILE" | "TABLET" | "DESKTOP" {
  if (typeof window === "undefined") return "DESKTOP";
  const w = window.innerWidth;
  if (w < 768) return "MOBILE";
  if (w < 1024) return "TABLET";
  return "DESKTOP";
}

export function VisitorTracker() {
  const pathname = usePathname();
  const lastTrackedRef = useRef<string | null>(null);

  useEffect(() => {
    if (typeof window === "undefined" || !pathname) return;
    if (pathname.startsWith("/admin")) return;
    if (lastTrackedRef.current === pathname) return;
    lastTrackedRef.current = pathname;

    const visitorId = getOrCreateStorageId(window.localStorage, VISITOR_KEY, "vis");
    const sessionId = getOrCreateStorageId(window.sessionStorage, SESSION_KEY, "sess");
    const token = getStoredAccessToken();
    const headers: Record<string, string> = { "Content-Type": "application/json" };
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }

    let referrer: string | null = null;
    if (document.referrer) {
      try {
        const refUrl = new URL(document.referrer);
        if (refUrl.origin !== window.location.origin) {
          referrer = `${refUrl.hostname}${refUrl.pathname}`.slice(0, 280);
        }
      } catch {
        referrer = document.referrer.slice(0, 280);
      }
    }

    void fetch(`${env.apiBaseUrl}/api/v1/analytics/visit`, {
      method: "POST",
      headers,
      keepalive: true,
      body: JSON.stringify({
        visitorId,
        sessionId,
        path: pathname,
        referrer,
        deviceType: detectDeviceType(),
        countryCode: "IN",
      }),
    }).catch(() => {
      // Non-blocking background analytics
    });
  }, [pathname]);

  return null;
}
