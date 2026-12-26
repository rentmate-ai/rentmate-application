"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, getStoredUser } from "@/lib/api";
import type { AppFeedbackCategory, AppFeedbackListResponse } from "@/lib/types";

const CATEGORIES: Array<{ value: AppFeedbackCategory; label: string }> = [
  { value: "GENERAL", label: "General Review" },
  { value: "FEATURE_REQUEST", label: "Feature Request" },
  { value: "UI_UX", label: "Design & UX" },
  { value: "SEARCH_AI", label: "Search & AI Copilot" },
  { value: "BUG_REPORT", label: "Bug Report" },
];

function categoryLabel(value: string): string {
  return CATEGORIES.find((c) => c.value === value)?.label ?? value;
}

export default function AppFeedbackPage() {
  const [data, setData] = useState<AppFeedbackListResponse | null>(null);
  const [activeCategory, setActiveCategory] = useState<string>("");
  const [currentUser, setCurrentUser] = useState<ReturnType<typeof getStoredUser>>(null);

  const [rating, setRating] = useState<number | null>(5);
  const [category, setCategory] = useState<AppFeedbackCategory>("GENERAL");
  const [title, setTitle] = useState("");
  const [comment, setComment] = useState("");
  const [busy, setBusy] = useState(false);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const loadFeedback = useCallback(async (cat: string) => {
    try {
      const qs = cat ? `?category=${encodeURIComponent(cat)}` : "";
      const res = await apiRequest<AppFeedbackListResponse>(`/api/v1/app-feedback${qs}`, {
        auth: false,
      });
      setData(res);
    } catch (err) {
      setErrorMsg(
        err instanceof ApiClientError ? err.message : "Could not load app reviews right now."
      );
    }
  }, []);

  useEffect(() => {
    setCurrentUser(getStoredUser());
    loadFeedback(activeCategory);
  }, [activeCategory, loadFeedback]);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!comment.trim()) return;
    setBusy(true);
    setStatusMsg(null);
    setErrorMsg(null);
    try {
      await apiRequest("/api/v1/app-feedback", {
        method: "POST",
        body: JSON.stringify({
          rating,
          category,
          title: title.trim() || null,
          comment: comment.trim(),
        }),
      });
      setTitle("");
      setComment("");
      setStatusMsg("Thank you! Your review & feedback for RentMate has been posted.");
      await loadFeedback(activeCategory);
    } catch (err) {
      setErrorMsg(
        err instanceof ApiClientError
          ? err.message
          : "Please sign in to submit feedback."
      );
    } finally {
      setBusy(false);
    }
  }

  async function handleDelete(feedbackId: string) {
    setBusy(true);
    setStatusMsg(null);
    setErrorMsg(null);
    try {
      await apiRequest(`/api/v1/app-feedback/${feedbackId}`, { method: "DELETE" });
      setStatusMsg("Feedback removed.");
      await loadFeedback(activeCategory);
    } catch (err) {
      setErrorMsg(
        err instanceof ApiClientError ? err.message : "Could not remove feedback."
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-6 sm:py-10">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <span className="inline-block rounded-full bg-indigo-100 px-3 py-0.5 text-[11px] font-bold uppercase tracking-wide text-indigo-700">
              RentMate Community
            </span>
            <h1 className="mt-2 text-2xl font-bold text-slate-900">
              RentMate App Reviews &amp; Feedback
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Rate your experience with RentMate, suggest new features, or report issues to help us improve.
            </p>
          </div>
          <div className="flex w-full items-center gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 sm:w-auto">
            {data && data.averageRating !== null && data.averageRating !== undefined ? (
              <div className="text-left sm:text-right">
                <p className="text-lg font-extrabold text-amber-600">
                  ★ {data.averageRating.toFixed(1)} / 5
                </p>
                <p className="text-[11px] text-slate-500">
                  {data.totalRatings} {data.totalRatings === 1 ? "rating" : "ratings"} ·{" "}
                  {data.totalFeedback} total posts
                </p>
              </div>
            ) : (
              <div className="text-left sm:text-right">
                <p className="text-sm font-semibold text-slate-700">No ratings yet</p>
                <p className="text-[11px] text-slate-500">Be the first to review RentMate</p>
              </div>
            )}
          </div>
        </div>

        <ClientOnly>
          <form
            onSubmit={handleSubmit}
            className="mt-6 space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs"
          >
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-base font-bold text-slate-900">
                Post Your Review or Feedback
              </h2>
              <div className="flex items-center gap-1">
                {[1, 2, 3, 4, 5].map((star) => (
                  <button
                    key={star}
                    type="button"
                    aria-label={`Rate RentMate ${star} stars`}
                    onClick={() => setRating((prev) => (prev === star ? null : star))}
                    className={`rounded-lg px-2 py-1 text-base transition ${
                      rating !== null && star <= rating
                        ? "bg-amber-100 text-amber-600"
                        : "bg-slate-100 text-slate-400 hover:text-amber-500"
                    }`}
                  >
                    ★
                  </button>
                ))}
                <button
                  type="button"
                  onClick={() => setRating(null)}
                  className={`ml-1 rounded-lg px-2.5 py-1 text-xs font-medium ${
                    rating === null
                      ? "bg-indigo-100 text-indigo-700"
                      : "bg-slate-100 text-slate-600 hover:bg-slate-200"
                  }`}
                >
                  Feedback only
                </button>
              </div>
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-700">
                  Category
                </label>
                <select
                  aria-label="Feedback category"
                  value={category}
                  onChange={(e) => setCategory(e.target.value as AppFeedbackCategory)}
                  className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-indigo-500"
                >
                  {CATEGORIES.map((c) => (
                    <option key={c.value} value={c.value}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </div>
              <div className="sm:col-span-2">
                <label className="mb-1 block text-xs font-semibold text-slate-700">
                  Headline (optional)
                </label>
                <input
                  type="text"
                  maxLength={120}
                  placeholder="e.g., Landmark nearby search works great in Hyderabad"
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
                />
              </div>
            </div>

            <div>
              <label className="mb-1 block text-xs font-semibold text-slate-700">
                Your Review / Feedback
              </label>
              <textarea
                rows={4}
                required
                minLength={3}
                maxLength={2000}
                placeholder={
                  currentUser
                    ? "Tell us what you love, what felt confusing, or what feature we should build next..."
                    : "Sign in to share your review or feedback about RentMate..."
                }
                value={comment}
                onChange={(e) => setComment(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
              />
            </div>

            {statusMsg && (
              <p className="rounded-xl bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-700">
                {statusMsg}
              </p>
            )}
            {errorMsg && (
              <p className="rounded-xl bg-red-50 px-3 py-2 text-xs font-medium text-red-700">
                {errorMsg}
              </p>
            )}

            <div className="flex flex-wrap items-center justify-between gap-3">
              <span className="text-xs text-slate-500">
                {currentUser
                  ? `Posting as ${currentUser.displayName}`
                  : "Sign in required to submit feedback."}
              </span>
              {currentUser ? (
                <button
                  type="submit"
                  disabled={busy || comment.trim().length < 3}
                  className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                >
                  {busy ? "Submitting..." : "Submit App Feedback"}
                </button>
              ) : (
                <Link
                  href="/auth/login"
                  className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
                >
                  Sign in to post feedback
                </Link>
              )}
            </div>
          </form>
        </ClientOnly>

        <div className="mt-8 flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setActiveCategory("")}
            className={`rounded-full px-3.5 py-1.5 text-xs font-semibold transition ${
              activeCategory === ""
                ? "bg-slate-900 text-white"
                : "border border-slate-200 bg-white text-slate-700 hover:bg-slate-100"
            }`}
          >
            All ({data?.totalFeedback ?? 0})
          </button>
          {CATEGORIES.map((c) => (
            <button
              key={c.value}
              type="button"
              onClick={() => setActiveCategory(c.value)}
              className={`rounded-full px-3.5 py-1.5 text-xs font-semibold transition ${
                activeCategory === c.value
                  ? "bg-slate-900 text-white"
                  : "border border-slate-200 bg-white text-slate-700 hover:bg-slate-100"
              }`}
            >
              {c.label}
            </button>
          ))}
        </div>

        <section className="mt-4 space-y-3">
          {!data || data.items.length === 0 ? (
            <p className="rounded-2xl border border-dashed border-slate-300 bg-white p-8 text-center text-sm text-slate-500">
              No feedback in this category yet. Share the first review above!
            </p>
          ) : (
            data.items.map((item) => {
              const canDelete = Boolean(
                currentUser &&
                  (currentUser.id === item.authorUserId ||
                    currentUser.roles?.includes("ADMIN"))
              );
              return (
                <article
                  key={item.id}
                  className="rounded-2xl border border-slate-200 bg-white p-5"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-sm font-bold text-slate-900">
                        {item.authorDisplayName}
                      </span>
                      <span className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-semibold text-indigo-700">
                        {categoryLabel(item.category)}
                      </span>
                      {item.rating !== null && item.rating !== undefined && (
                        <span className="rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-700">
                          {"★".repeat(item.rating)}
                          {"☆".repeat(Math.max(0, 5 - item.rating))}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-3">
                      <span className="text-xs text-slate-400">
                        {new Date(item.createdAt).toLocaleDateString()}
                      </span>
                      {canDelete && (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => handleDelete(item.id)}
                          className="text-xs font-semibold text-red-600 hover:underline disabled:opacity-50"
                        >
                          Delete
                        </button>
                      )}
                    </div>
                  </div>
                  {item.title && (
                    <h3 className="mt-2 text-sm font-semibold text-slate-900">
                      {item.title}
                    </h3>
                  )}
                  <p className="mt-1.5 whitespace-pre-line text-sm text-slate-700">
                    {item.comment}
                  </p>
                </article>
              );
            })
          )}
        </section>
      </main>
    </div>
  );
}
