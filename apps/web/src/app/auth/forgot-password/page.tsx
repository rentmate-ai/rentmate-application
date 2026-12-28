"use client";

import Link from "next/link";
import { FormEvent, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [sentMessage, setSentMessage] = useState<string | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSentMessage(null);
    setSubmitting(true);
    try {
      const res = await apiRequest<{ message: string }>("/api/v1/auth/forgot-password", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ email: email.trim() }),
      });
      setSentMessage(
        res?.message ||
          "If an account exists for that email, we have sent password reset instructions."
      );
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Could not send password reset email. Please try again."
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-md px-6 py-12">
        <div className="rounded-2xl border border-slate-200 bg-white p-8 shadow-sm">
          <h1 className="text-2xl font-bold text-slate-900">Forgot your password?</h1>
          <p className="mt-1 text-sm text-slate-600">
            Enter your account email and we will send a 1-hour reset link.
          </p>

          {error && (
            <div className="mt-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>
          )}

          {sentMessage ? (
            <div className="mt-6 space-y-4">
              <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
                {sentMessage}
              </div>
              <p className="text-xs text-slate-500">
                Did not receive it? Check your Spam/Promotions folder or try again in a minute.
              </p>
              <Link
                href="/auth/login"
                className="inline-block w-full rounded-xl bg-indigo-600 py-2.5 text-center text-sm font-semibold text-white hover:bg-indigo-700"
              >
                Back to Sign In
              </Link>
            </div>
          ) : (
            <ClientOnly>
              <form onSubmit={handleSubmit} className="mt-6 space-y-4">
                <div>
                  <label htmlFor="reset-email" className="block text-sm font-medium text-slate-700">
                    Email address
                  </label>
                  <input
                    id="reset-email"
                    type="email"
                    required
                    placeholder="you@example.com"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
                  />
                </div>
                <button
                  type="submit"
                  disabled={submitting}
                  className="w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
                >
                  {submitting ? "Sending reset link..." : "Send Reset Link"}
                </button>
              </form>
            </ClientOnly>
          )}

          <div className="mt-5 flex justify-between text-xs text-slate-600">
            <Link href="/auth/login" className="font-semibold text-indigo-600 hover:underline">
              ← Back to Sign In
            </Link>
            <Link href="/auth/signup" className="font-semibold text-indigo-600 hover:underline">
              Create account
            </Link>
          </div>
        </div>
      </main>
    </div>
  );
}
