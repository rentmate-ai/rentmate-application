"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { FormEvent, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { GoogleSignInButton } from "@/components/GoogleSignInButton";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse, UserRole } from "@/lib/types";

const SELECTABLE_ROLES: { value: UserRole; label: string }[] = [
  { value: "SEEKER", label: "Looking for a place / room" },
  { value: "OWNER", label: "Owner / Landlord" },
  { value: "TENANT", label: "Existing Tenant (Replacement / Flatmate)" },
  { value: "BROKER", label: "Broker / Property Manager" },
];

export default function SignupPage() {
  const router = useRouter();
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [city, setCity] = useState("");
  const [roles, setRoles] = useState<UserRole[]>(["SEEKER", "OWNER"]);
  const [error, setError] = useState<string | null>(null);
  const [pendingEmail, setPendingEmail] = useState<string | null>(null);
  const [resendMessage, setResendMessage] = useState<string | null>(null);
  const [resending, setResending] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  function toggleRole(role: UserRole) {
    setRoles((prev) =>
      prev.includes(role) ? prev.filter((r) => r !== role) : [...prev, role]
    );
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const session = await apiRequest<AuthTokenResponse>("/api/v1/auth/signup", {
        method: "POST",
        auth: false,
        body: JSON.stringify({
          displayName,
          email,
          password,
          countryCode: "IN",
          city: city || null,
          roles: roles.length > 0 ? roles : ["SEEKER"],
        }),
      });
      if (session.user.status === "PENDING_VERIFICATION" || !session.user.emailVerified) {
        setPendingEmail(session.user.email || email.trim());
        return;
      }
      saveAuthSession(session);
      if (session.user.roles?.includes("ADMIN") || session.user.roles?.includes("DATA_OPS")) {
        router.push("/admin");
      } else {
        router.push("/my-listings");
      }
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Signup failed.");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleResendVerification() {
    if (!pendingEmail) return;
    setResending(true);
    setResendMessage(null);
    try {
      const res = await apiRequest<{ message: string }>("/api/v1/auth/resend-verification", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ email: pendingEmail }),
      });
      setResendMessage(
        res?.message || "A fresh verification link has been sent to your email."
      );
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Failed to resend verification email."
      );
    } finally {
      setResending(false);
    }
  }

  if (pendingEmail) {
    return (
      <div className="min-h-screen bg-slate-50">
        <Navbar />
        <main className="mx-auto max-w-md px-6 py-12">
          <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
            <h1 className="text-2xl font-bold text-slate-900">Verify your email</h1>
            <p className="mt-2 text-sm text-slate-600">
              We sent a verification link to{" "}
              <strong className="text-slate-900">{pendingEmail}</strong>. Click the link in your
              inbox (or Spam folder) to activate your account before signing in.
            </p>
            {error && (
              <div className="mt-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">
                {error}
              </div>
            )}
            {resendMessage && (
              <div className="mt-4 rounded-lg bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
                {resendMessage}
              </div>
            )}
            <div className="mt-6 space-y-3">
              <Link
                href="/auth/login"
                className="inline-block w-full rounded-xl bg-indigo-600 py-2.5 text-center text-sm font-semibold text-white hover:bg-indigo-700"
              >
                Go to Sign In →
              </Link>
              <button
                type="button"
                disabled={resending}
                onClick={handleResendVerification}
                className="w-full rounded-xl border border-slate-300 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-60"
              >
                {resending ? "Sending..." : "Resend verification email"}
              </button>
            </div>
          </div>
        </main>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-md px-6 py-12">
        <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          <h1 className="text-2xl font-bold text-slate-900">Create your account</h1>
          <p className="mt-1 text-sm text-slate-600">
            Post rentals or find rooms &amp; flatmates across India.
          </p>
          {error && (
            <div className="mt-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>
          )}
          <ClientOnly>
            <form onSubmit={handleSubmit} className="mt-6 space-y-4">
              <div>
                <label htmlFor="displayName" className="block text-sm font-medium text-slate-700">
                  Full name
                </label>
                <input
                  id="displayName"
                  type="text"
                  required
                  minLength={2}
                  value={displayName}
                  onChange={(e) => setDisplayName(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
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
                <label htmlFor="password" className="block text-sm font-medium text-slate-700">
                  Password (min 8 chars)
                </label>
                <input
                  id="password"
                  type="password"
                  required
                  minLength={8}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <label htmlFor="city" className="block text-sm font-medium text-slate-700">
                  City (India)
                </label>
                <input
                  id="city"
                  type="text"
                  placeholder="e.g. Bengaluru, Hyderabad, Pune"
                  value={city}
                  onChange={(e) => setCity(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <fieldset>
                <legend className="text-sm font-medium text-slate-700">I am using RentMate as</legend>
                <div className="mt-2 space-y-2">
                  {SELECTABLE_ROLES.map((item) => (
                    <label key={item.value} className="flex items-center gap-2 text-sm text-slate-700">
                      <input
                        type="checkbox"
                        checked={roles.includes(item.value)}
                        onChange={() => toggleRole(item.value)}
                      />
                      {item.label}
                    </label>
                  ))}
                </div>
              </fieldset>
              <button
                type="submit"
                disabled={submitting}
                className="w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
              >
                {submitting ? "Creating account..." : "Create Account"}
              </button>
            </form>
            <GoogleSignInButton
              buttonText="signup_with"
              roles={roles.length > 0 ? roles : ["SEEKER"]}
              onError={setError}
            />
          </ClientOnly>
          <p className="mt-4 text-center text-xs text-slate-600">
            Already have an account?{" "}
            <Link href="/auth/login" className="font-semibold text-indigo-600">
              Sign in
            </Link>
          </p>
        </div>
      </main>
    </div>
  );
}
