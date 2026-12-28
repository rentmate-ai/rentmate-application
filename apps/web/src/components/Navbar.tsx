"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  AUTH_SESSION_EVENT,
  apiRequest,
  clearAuthSession,
  getStoredUser,
} from "@/lib/api";
import { LIVE_NOTIFICATION_COUNTS_EVENT } from "@/components/LiveNotificationsClient";
import type { AuthUserSummary } from "@/lib/types";

const PRIMARY_LINKS = [
  { href: "/search", label: "Explore" },
  { href: "/replacements", label: "Flatmates" },
  { href: "/saved", label: "♥ Saved" },
  { href: "/feedback", label: "Feedback" },
  { href: "/ai", label: "AI Copilot", accent: true },
];

const USER_MENU_LINKS = [
  { href: "/my-listings", label: "My Listings & Drafts" },
  { href: "/saved", label: "Saved Posts" },
  { href: "/saved-searches", label: "Search Alerts" },
  { href: "/inquiries", label: "Messages & Inquiries" },
  { href: "/notifications", label: "Inbox" },
  { href: "/profile", label: "Profile" },
  { href: "/settings", label: "Settings" },
];

export function Navbar() {
  const router = useRouter();
  const [user, setUser] = useState<AuthUserSummary | null>(null);
  const [pathname, setPathname] = useState("");
  const [menuOpen, setMenuOpen] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [unreadChats, setUnreadChats] = useState(0);
  const dropdownRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const syncAuth = () => {
      setUser(getStoredUser());
    };
    syncAuth();
    if (typeof window !== "undefined") {
      setPathname(window.location.pathname);
    }
    function handleDocClick(e: MouseEvent) {
      if (dropdownRef.current && !dropdownRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
    }
    document.addEventListener("mousedown", handleDocClick);
    window.addEventListener(AUTH_SESSION_EVENT, syncAuth);
    window.addEventListener("storage", syncAuth);
    return () => {
      document.removeEventListener("mousedown", handleDocClick);
      window.removeEventListener(AUTH_SESSION_EVENT, syncAuth);
      window.removeEventListener("storage", syncAuth);
    };
  }, []);

  useEffect(() => {
    if (!user) {
      setUnreadChats(0);
      return;
    }
    let cancelled = false;
    const onLiveCounts = (e: Event) => {
      const detail = (e as CustomEvent<{ unreadChats?: number }>).detail;
      if (!cancelled && detail && typeof detail.unreadChats === "number") {
        setUnreadChats(detail.unreadChats);
      }
    };
    window.addEventListener(LIVE_NOTIFICATION_COUNTS_EVENT, onLiveCounts);
    const loadUnread = () => {
      apiRequest<{ unreadCount?: number }>("/api/v1/users/me/chats/unread-count")
        .then((res) => {
          if (!cancelled) setUnreadChats(Number(res?.unreadCount ?? 0));
        })
        .catch(() => {
          // Ignore quietly when offline or unauthenticated
        });
    };
    const initialTimer = window.setTimeout(loadUnread, 2500);
    const pollTimer = window.setInterval(loadUnread, 20000);
    return () => {
      cancelled = true;
      window.removeEventListener(LIVE_NOTIFICATION_COUNTS_EVENT, onLiveCounts);
      window.clearTimeout(initialTimer);
      window.clearInterval(pollTimer);
    };
  }, [user]);

  async function handleLogout() {
    const refreshToken =
      typeof window !== "undefined" ? window.localStorage.getItem("rentmate_refresh_token") : null;
    try {
      if (refreshToken) {
        await apiRequest("/api/v1/auth/logout", {
          method: "POST",
          auth: false,
          body: JSON.stringify({ refreshToken }),
        });
      }
    } finally {
      clearAuthSession();
      setUser(null);
      setMenuOpen(false);
      setMobileOpen(false);
      router.push("/");
    }
  }

  const initials = user?.displayName
    ? user.displayName
        .split(/\s+/)
        .map((p) => p[0])
        .slice(0, 2)
        .join("")
        .toUpperCase()
    : "U";

  return (
    <nav className="sticky top-0 z-40 border-b border-slate-200/80 bg-white/90 backdrop-blur-md">
      <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-3 sm:px-6">
        <div className="flex items-center gap-6">
          <Link href="/" className="flex items-center gap-2 text-lg font-bold tracking-tight text-slate-900">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-600 to-violet-600 text-sm font-extrabold text-white shadow-xs">
              R
            </span>
            <span>
              RentMate <span className="text-indigo-600">AI</span>
            </span>
          </Link>

          <div className="hidden items-center gap-1 lg:flex">
            {PRIMARY_LINKS.map((item) => {
              const active = pathname === item.href || (item.href !== "/" && pathname.startsWith(item.href));
              return (
                <Link
                  key={item.href}
                  href={item.href}
                  className={`rounded-lg px-3 py-1.5 text-sm font-medium transition ${
                    active
                      ? "bg-indigo-50 text-indigo-700"
                      : item.accent
                        ? "text-indigo-600 hover:bg-indigo-50/70"
                        : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                  }`}
                >
                  {item.accent ? `✨ ${item.label}` : item.label}
                </Link>
              );
            })}
          </div>
        </div>

        <div className="hidden items-center gap-2.5 lg:flex">
          {user && (user.roles?.includes("ADMIN") || user.roles?.includes("DATA_OPS")) && (
            <Link
              href="/admin"
              className={`inline-flex items-center gap-1 rounded-xl border px-3 py-2 text-xs font-bold transition ${
                pathname?.startsWith("/admin")
                  ? "border-amber-500 bg-amber-500 text-white"
                  : "border-amber-300 bg-amber-50 text-amber-800 hover:bg-amber-100"
              }`}
            >
              🛡️ Admin Portal
            </Link>
          )}
          <Link
            href="/post"
            className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-3.5 py-2 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700 active:scale-[0.99]"
          >
            <span>+ Post with AI</span>
          </Link>

          {user ? (
            <div className="relative" ref={dropdownRef}>
              <button
                type="button"
                onClick={() => setMenuOpen((prev) => !prev)}
                className="flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-2.5 py-1.5 text-sm font-medium text-slate-700 transition hover:bg-slate-50"
              >
                <span className="inline-flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-100 text-xs font-bold text-indigo-700">
                  {initials}
                </span>
                <span className="max-w-[110px] truncate">{user.displayName}</span>
                {unreadChats > 0 && (
                  <span
                    aria-label={`${unreadChats} unread chats`}
                    className="rounded-full bg-rose-600 px-1.5 py-0.5 text-[10px] font-bold text-white"
                  >
                    {unreadChats}
                  </span>
                )}
                <span className="text-[10px] text-slate-400">▼</span>
              </button>

              {menuOpen && (
                <div className="absolute right-0 mt-2 w-52 rounded-2xl border border-slate-200 bg-white py-2 shadow-xl">
                  <div className="border-b border-slate-100 px-4 py-2">
                    <p className="truncate text-xs font-semibold text-slate-900">{user.displayName}</p>
                    <p className="truncate text-[11px] text-slate-500">{user.email}</p>
                  </div>
                  <div className="py-1">
                    {USER_MENU_LINKS.map((link) => (
                      <Link
                        key={link.href}
                        href={link.href}
                        onClick={() => setMenuOpen(false)}
                        className={`flex items-center justify-between px-4 py-2 text-sm transition ${
                          pathname === link.href
                            ? "bg-indigo-50 font-semibold text-indigo-700"
                            : "text-slate-700 hover:bg-slate-50"
                        }`}
                      >
                        <span>{link.label}</span>
                        {link.href === "/inquiries" && unreadChats > 0 && (
                          <span className="rounded-full bg-rose-600 px-1.5 py-0.5 text-[10px] font-bold text-white">
                            {unreadChats}
                          </span>
                        )}
                      </Link>
                    ))}
                    {(user.roles?.includes("ADMIN") || user.roles?.includes("DATA_OPS")) && (
                      <Link
                        href="/admin"
                        onClick={() => setMenuOpen(false)}
                        className={`block px-4 py-2 text-sm transition ${
                          pathname?.startsWith("/admin")
                            ? "bg-indigo-50 font-semibold text-indigo-700"
                            : "font-semibold text-amber-700 hover:bg-amber-50"
                        }`}
                      >
                        Admin Portal
                      </Link>
                    )}
                  </div>
                  <div className="border-t border-slate-100 pt-1">
                    <button
                      type="button"
                      onClick={handleLogout}
                      className="block w-full px-4 py-2 text-left text-sm font-medium text-red-600 hover:bg-red-50"
                    >
                      Logout
                    </button>
                  </div>
                </div>
              )}
            </div>
          ) : (
            <div className="flex items-center gap-2">
              <Link
                href="/auth/login"
                className="rounded-xl px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
              >
                Login
              </Link>
              <Link
                href="/auth/signup"
                className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-semibold text-slate-800 transition hover:bg-slate-50"
              >
                Sign Up
              </Link>
            </div>
          )}
        </div>

        <div className="flex items-center gap-2 lg:hidden">
          {user && (user.roles?.includes("ADMIN") || user.roles?.includes("DATA_OPS")) && (
            <Link
              href="/admin"
              className="rounded-lg border border-amber-300 bg-amber-50 px-2.5 py-1.5 text-xs font-bold text-amber-800"
            >
              🛡️ Admin
            </Link>
          )}
          <Link
            href="/post"
            className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white"
          >
            + Post
          </Link>
          <button
            type="button"
            aria-label="Toggle menu"
            onClick={() => setMobileOpen((prev) => !prev)}
            className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-semibold text-slate-700"
          >
            {mobileOpen ? "Close" : "Menu"}
          </button>
        </div>
      </div>

      {mobileOpen && (
        <div className="border-t border-slate-200 bg-white px-4 py-3 lg:hidden">
          <div className="flex flex-col gap-1">
            {PRIMARY_LINKS.map((item) => (
              <Link
                key={item.href}
                href={item.href}
                onClick={() => setMobileOpen(false)}
                className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
              >
                {item.accent ? `✨ ${item.label}` : item.label}
              </Link>
            ))}
            {user ? (
              <>
                <div className="my-1 border-t border-slate-100" />
                {USER_MENU_LINKS.map((item) => (
                  <Link
                    key={item.href}
                    href={item.href}
                    onClick={() => setMobileOpen(false)}
                    className="flex items-center justify-between rounded-lg px-3 py-2 text-sm text-slate-700 hover:bg-slate-50"
                  >
                    <span>{item.label}</span>
                    {item.href === "/inquiries" && unreadChats > 0 && (
                      <span className="rounded-full bg-rose-600 px-1.5 py-0.5 text-[10px] font-bold text-white">
                        {unreadChats}
                      </span>
                    )}
                  </Link>
                ))}
                {(user.roles?.includes("ADMIN") || user.roles?.includes("DATA_OPS")) && (
                  <Link
                    href="/admin"
                    onClick={() => setMobileOpen(false)}
                    className="rounded-lg px-3 py-2 text-sm font-semibold text-amber-700 hover:bg-amber-50"
                  >
                    Admin Portal
                  </Link>
                )}
                <button
                  type="button"
                  onClick={handleLogout}
                  className="rounded-lg px-3 py-2 text-left text-sm font-medium text-red-600 hover:bg-red-50"
                >
                  Logout ({user.displayName})
                </button>
              </>
            ) : (
              <>
                <div className="my-1 border-t border-slate-100" />
                <Link
                  href="/auth/login"
                  onClick={() => setMobileOpen(false)}
                  className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700"
                >
                  Login
                </Link>
                <Link
                  href="/auth/signup"
                  onClick={() => setMobileOpen(false)}
                  className="rounded-lg px-3 py-2 text-sm font-semibold text-indigo-600"
                >
                  Sign Up
                </Link>
              </>
            )}
          </div>
        </div>
      )}
    </nav>
  );
}
