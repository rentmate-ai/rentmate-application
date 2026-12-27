"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { GOOGLE_NONCE_KEY, GOOGLE_ROLES_KEY } from "@/components/GoogleSignInButton";
import { ApiClientError, apiRequest, saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse, UserRole } from "@/lib/types";

export default function GoogleCallbackPage() {
  const router = useRouter();
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (typeof window === "undefined") return;

    const hash = window.location.hash.startsWith("#")
      ? window.location.hash.slice(1)
      : window.location.hash;
    const hashParams = new URLSearchParams(hash);
    const searchParams = new URLSearchParams(window.location.search);

    const errParam = hashParams.get("error") || searchParams.get("error");
    if (errParam) {
      setError(`Google Sign-In was cancelled or failed (${errParam}).`);
      return;
    }

    const idToken =
      hashParams.get("id_token") ||
      searchParams.get("id_token") ||
      searchParams.get("credential");

    if (!idToken) {
      setError("No Google sign-in token was returned. Please try again.");
      return;
    }

    let roles: UserRole[] | undefined;
    try {
      const rawRoles = window.sessionStorage.getItem(GOOGLE_ROLES_KEY);
      if (rawRoles) {
        const parsed = JSON.parse(rawRoles);
        if (Array.isArray(parsed) && parsed.length > 0) {
          roles = parsed as UserRole[];
        }
      }
      window.sessionStorage.removeItem(GOOGLE_ROLES_KEY);
      window.sessionStorage.removeItem(GOOGLE_NONCE_KEY);
    } catch {
      // ignore storage errors
    }

    apiRequest<AuthTokenResponse>("/api/v1/auth/google", {
      method: "POST",
      auth: false,
      body: JSON.stringify({
        idToken,
        deviceLabel: "web-google-redirect",
        ...(roles ? { roles } : {}),
      }),
    })
      .then((session) => {
        saveAuthSession(session);
        if (
          session.user.roles?.includes("ADMIN") ||
          session.user.roles?.includes("DATA_OPS")
        ) {
          router.replace("/admin");
        } else {
          router.replace("/my-listings");
        }
      })
      .catch((err) => {
        setError(
          err instanceof ApiClientError ? err.message : "Could not verify Google login."
        );
      });
  }, [router]);

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-md px-6 py-16 text-center">
        <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          {error ? (
            <>
              <h1 className="text-lg font-bold text-slate-900">Google Sign-In Issue</h1>
              <p className="mt-2 text-sm text-red-600">{error}</p>
              <Link
                href="/auth/login"
                className="mt-5 inline-block rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
              >
                Back to Sign In
              </Link>
            </>
          ) : (
            <>
              <h1 className="text-lg font-bold text-slate-900">Completing Google Sign-In...</h1>
              <p className="mt-2 text-xs text-slate-500">
                Verifying your Google account and signing you into RentMate AI.
              </p>
            </>
          )}
        </div>
      </main>
    </div>
  );
}
