"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { FormEvent, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { GoogleSignInButton } from "@/components/GoogleSignInButton";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse } from "@/lib/types";

export default function LoginPage() {
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [needsVerification, setNeedsVerification] = useState(false);
  const [resendStatus, setResendStatus] = useState<string | null>(null);
  const [resending, setResending] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setNeedsVerification(false);
    setResendStatus(null);
    setSubmitting(true);
    try {
      const session = await apiRequest<AuthTokenResponse>("/api/v1/auth/login", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ email, password, deviceLabel: "web-browser" }),
      });
      saveAuthSession(session);
      if (session.user.roles?.includes("ADMIN") || session.user.roles?.includes("DATA_OPS")) {
        router.push("/admin");
      } else {
        router.push("/my-listings");
      }
    } catch (err) {
      if (err instanceof ApiClientError && err.code === "EMAIL_NOT_VERIFIED") {
        setNeedsVerification(true);
        setError(err.message);
      } else {
        setError(err instanceof ApiClientError ? err.message : "Login failed.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleResendVerification() {
    if (!email.trim()) return;
    setResending(true);
    setResendStatus(null);
    try {
      const res = await apiRequest<{ message: string }>("/api/v1/auth/resend-verification", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ email: email.trim() }),
      });
      setResendStatus(
        res?.message || "Verification email sent. Please check your inbox and Spam folder."
      );
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Could not resend verification email."
      );
    } finally {
      setResending(false);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-md px-6 py-12">
        <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          <h1 className="text-2xl font-bold text-slate-900">Sign in to RentMate AI</h1>
          <p className="mt-1 text-sm text-slate-600">Access your listings, saved homes, and profile.</p>
          {error && (
            <div className="mt-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">
              <p>{error}</p>
              {needsVerification && email.trim() && (
                <button
                  type="button"
                  disabled={resending}
                  onClick={handleResendVerification}
                  className="mt-2 font-semibold text-indigo-700 underline disabled:opacity-60"
                >
                  {resending ? "Sending verification email..." : "Resend verification email"}
                </button>
              )}
            </div>
          )}
          {resendStatus && (
            <div className="mt-4 rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
              {resendStatus}
            </div>
          )}
          <ClientOnly>
            <form onSubmit={handleSubmit} className="mt-6 space-y-4">
              <div>
                <label htmlFor="email" className="block text-sm font-medium text-slate-700">
                  Email
                </label>
                <input
                  id="email"
                  type="email"
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <div className="flex items-center justify-between">
                  <label htmlFor="password" className="block text-sm font-medium text-slate-700">
                    Password
                  </label>
                  <Link
                    href="/auth/forgot-password"
                    className="text-xs font-medium text-indigo-600 hover:underline"
                  >
                    Forgot password?
                  </Link>
                </div>
                <input
                  id="password"
                  type="password"
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <button
                type="submit"
                disabled={submitting}
                className="w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
              >
                {submitting ? "Signing in..." : "Sign In"}
              </button>
            </form>
            <GoogleSignInButton buttonText="signin_with" onError={setError} />
          </ClientOnly>
          <div className="mt-4 flex justify-end text-xs text-slate-600">
            <Link href="/auth/signup" className="font-semibold text-indigo-600">
              Create account
            </Link>
          </div>
        </div>
      </main>
    </div>
  );
}
