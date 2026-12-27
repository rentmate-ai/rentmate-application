"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { ClientOnly } from "@/components/ClientOnly";
import { Navbar } from "@/components/Navbar";
import { aiRequest, ApiClientError, apiRequest, formatMoneyMinor, getStoredUser } from "@/lib/api";
import { useFavorites } from "@/lib/useFavorites";
import type { ListingChatThread, ListingDetail, ListingReviewsResponse } from "@/lib/types";

const INQUIRY_TEMPLATES = [
  "Hi, is this place still available? I would love to schedule a visit this week.",
  "Hello! Could you share what utilities (Wi-Fi, maid, electricity) are included in the rent?",
  "Hi, I am looking to move in soon and fit the profile. Can we connect?",
];

export default function ListingDetailPage() {
  const params = useParams<{ listingId: string }>();
  const router = useRouter();
  const [listing, setListing] = useState<ListingDetail | null>(null);
  const [isOwner, setIsOwner] = useState(false);
  const [ownerBusy, setOwnerBusy] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [ownerMsg, setOwnerMsg] = useState<string | null>(null);
  const [activeImageIdx, setActiveImageIdx] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const { savedIds, toggleFavorite: toggleFavHook, feedback: saveMsg } = useFavorites();
  const saved = Boolean(listing && savedIds[listing.id]);
  const [matchReasons, setMatchReasons] = useState<string[] | null>(null);
  const [explaining, setExplaining] = useState(false);

  const [reportReason, setReportReason] = useState("UNAVAILABLE");
  const [reportDesc, setReportDesc] = useState("");
  const [reportMsg, setReportMsg] = useState<string | null>(null);
  const [showReport, setShowReport] = useState(false);

  const [inquiryMessage, setInquiryMessage] = useState("");
  const [inquiryStatus, setInquiryStatus] = useState<string | null>(null);
  const [revealedEmail, setRevealedEmail] = useState<string | null>(null);

  const [currentUser, setCurrentUser] = useState<ReturnType<typeof getStoredUser>>(null);
  const [contactMode, setContactMode] = useState<"CHAT" | "INQUIRY">("CHAT");
  const [chatThread, setChatThread] = useState<ListingChatThread | null>(null);
  const [chatInput, setChatInput] = useState("");
  const [chatBusy, setChatBusy] = useState(false);
  const [chatError, setChatError] = useState<string | null>(null);
  const [reviewsData, setReviewsData] = useState<ListingReviewsResponse | null>(null);
  const [reviewRating, setReviewRating] = useState<number | null>(5);
  const [reviewComment, setReviewComment] = useState("");
  const [reviewBusy, setReviewBusy] = useState(false);
  const [reviewMsg, setReviewMsg] = useState<string | null>(null);

  function loadReviews(listingId: string) {
    apiRequest<ListingReviewsResponse>(`/api/v1/listings/${listingId}/reviews`, {
      auth: false,
    })
      .then(setReviewsData)
      .catch(() => {});
  }

  function loadChatThread(listingId: string) {
    apiRequest<ListingChatThread>(`/api/v1/listings/${listingId}/chat`)
      .then(setChatThread)
      .catch(() => {});
  }

  useEffect(() => {
    if (!params.listingId) return;
    const user = getStoredUser();
    setCurrentUser(user);
    apiRequest<ListingDetail>(`/api/v1/listings/${params.listingId}`)
      .then((data) => {
        setListing(data);
        setActiveImageIdx(0);
        const ownerCheck = Boolean(
          user && (user.id === data.ownerUserId || user.roles?.includes("ADMIN"))
        );
        setIsOwner(ownerCheck);
        if (user && data.ownerUserId && user.id !== data.ownerUserId) {
          loadChatThread(data.id);
        }
      })
      .catch((err) =>
        setError(err instanceof ApiClientError ? err.message : "Listing not found.")
      );
    loadReviews(params.listingId);
  }, [params.listingId]);

  useEffect(() => {
    if (!listing || !currentUser || !listing.ownerUserId || currentUser.id === listing.ownerUserId) {
      return;
    }
    const timer = window.setInterval(() => {
      loadChatThread(listing.id);
    }, 6000);
    return () => window.clearInterval(timer);
  }, [listing, currentUser]);

  async function handleOwnerStatusAction(action: "mark-occupied" | "publish" | "pause") {
    if (!listing) return;
    setOwnerBusy(true);
    setOwnerMsg(null);
    try {
      const updated = await apiRequest<ListingDetail>(
        `/api/v1/listings/${listing.id}/${action}`,
        { method: "POST" }
      );
      setListing(updated);
      setOwnerMsg(
        action === "mark-occupied"
          ? "Post marked as occupied (hidden from search)."
          : action === "publish"
            ? "Post is now active and visible in search."
            : "Post paused."
      );
    } catch (err) {
      setOwnerMsg(err instanceof ApiClientError ? err.message : "Action failed.");
    } finally {
      setOwnerBusy(false);
    }
  }

  async function handleOwnerDelete() {
    if (!listing) return;
    setOwnerBusy(true);
    setOwnerMsg(null);
    try {
      await apiRequest(`/api/v1/listings/${listing.id}`, { method: "DELETE" });
      router.push("/my-listings");
    } catch (err) {
      setOwnerMsg(err instanceof ApiClientError ? err.message : "Could not delete post.");
      setOwnerBusy(false);
    }
  }

  async function toggleFavorite() {
    if (!listing) return;
    await toggleFavHook(listing.id);
  }

  async function handleExplainMatch() {
    if (!listing) return;
    setExplaining(true);
    try {
      const res = await aiRequest<{ reasons?: string[]; summary?: string }>(
        `/api/v1/ai/matches/${listing.id}/explain`,
        {
          method: "POST",
          auth: Boolean(getStoredUser()),
          body: JSON.stringify({}),
        }
      );
      setMatchReasons(
        res.reasons?.length
          ? res.reasons
          : res.summary
            ? [res.summary]
            : ["Listing has verified location, rent, and amenity details."]
      );
    } catch {
      setMatchReasons([
        `${listing.listingType.replace("_", " ")} in ${listing.location.cityName} at ${formatMoneyMinor(listing.rentMinor, listing.currency)}/${listing.billingPeriod.toLowerCase()}.`,
      ]);
    } finally {
      setExplaining(false);
    }
  }

  async function submitReport() {
    if (!listing) return;
    setReportMsg(null);
    try {
      await apiRequest("/api/v1/reports", {
        method: "POST",
        body: JSON.stringify({
          listingId: listing.id,
          reason: reportReason,
          description: reportDesc || null,
        }),
      });
      setReportMsg("Thank you. Our moderation team will review this report.");
      setShowReport(false);
    } catch (err) {
      setReportMsg(
        err instanceof ApiClientError ? err.message : "Please sign in to submit a report."
      );
    }
  }

  async function sendChatMessage(e?: React.FormEvent) {
    if (e) e.preventDefault();
    if (!listing || !chatInput.trim()) return;
    setChatBusy(true);
    setChatError(null);
    try {
      const updated = await apiRequest<ListingChatThread>(`/api/v1/listings/${listing.id}/chat`, {
        method: "POST",
        body: JSON.stringify({ message: chatInput.trim() }),
      });
      setChatThread(updated);
      setChatInput("");
    } catch (err) {
      setChatError(
        err instanceof ApiClientError ? err.message : "Please sign in to chat with the owner."
      );
    } finally {
      setChatBusy(false);
    }
  }

  async function submitInquiry() {
    if (!listing || !inquiryMessage.trim()) return;
    setInquiryStatus(null);
    try {
      const res = await apiRequest<{ revealedContactEmail?: string | null }>(
        `/api/v1/listings/${listing.id}/inquiries`,
        {
          method: "POST",
          body: JSON.stringify({ message: inquiryMessage.trim() }),
        }
      );
      setInquiryMessage("");
      setInquiryStatus("Inquiry sent to the listing poster.");
      if (res.revealedContactEmail) {
        setRevealedEmail(res.revealedContactEmail);
      }
    } catch (err) {
      setInquiryStatus(
        err instanceof ApiClientError ? err.message : "Please sign in to contact the owner."
      );
    }
  }

  async function submitReview(e: React.FormEvent) {
    e.preventDefault();
    if (!listing || !reviewComment.trim()) return;
    setReviewBusy(true);
    setReviewMsg(null);
    try {
      await apiRequest(`/api/v1/listings/${listing.id}/reviews`, {
        method: "POST",
        body: JSON.stringify({
          rating: reviewRating,
          comment: reviewComment.trim(),
        }),
      });
      setReviewComment("");
      setReviewMsg("Your review & comment has been posted.");
      loadReviews(listing.id);
    } catch (err) {
      setReviewMsg(
        err instanceof ApiClientError ? err.message : "Please sign in to post a comment or review."
      );
    } finally {
      setReviewBusy(false);
    }
  }

  async function deleteReview(reviewId: string) {
    if (!listing) return;
    setReviewBusy(true);
    setReviewMsg(null);
    try {
      await apiRequest(`/api/v1/reviews/${reviewId}`, { method: "DELETE" });
      setReviewMsg("Comment removed.");
      loadReviews(listing.id);
    } catch (err) {
      setReviewMsg(err instanceof ApiClientError ? err.message : "Could not delete comment.");
    } finally {
      setReviewBusy(false);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-4 py-6 sm:px-6 sm:py-8">
        <div className="mb-4">
          <Link href="/search" className="text-xs font-semibold text-indigo-600 hover:underline">
            ← Back to Explore
          </Link>
        </div>

        {error && (
          <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
            {error}
          </div>
        )}
        {!listing && !error && (
          <div className="animate-pulse space-y-4">
            <div className="h-8 w-2/3 rounded bg-slate-200" />
            <div className="h-72 rounded-2xl bg-slate-200" />
          </div>
        )}
        {listing && (
          <div className="space-y-6">
            {isOwner && (
              <ClientOnly>
                <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-indigo-200 bg-white p-4 shadow-xs">
                  <div className="flex items-center gap-2 text-xs">
                    <span className="font-semibold text-slate-600">Your Post Status:</span>
                    <span
                      className={`rounded-full px-2.5 py-0.5 font-bold ${
                        listing.status === "ACTIVE"
                          ? "bg-emerald-100 text-emerald-700"
                          : listing.status === "RENTED"
                            ? "bg-amber-100 text-amber-800"
                            : "bg-slate-200 text-slate-700"
                      }`}
                    >
                      {listing.status === "RENTED" ? "OCCUPIED" : listing.status}
                    </span>
                    {ownerMsg && <span className="text-indigo-700">{ownerMsg}</span>}
                  </div>
                  <div className="flex flex-wrap items-center gap-2 text-xs font-semibold">
                    <Link
                      href={`/post/${listing.id}/edit`}
                      className="rounded-xl border border-slate-300 px-3 py-1.5 text-slate-700 hover:bg-slate-50"
                    >
                      ✏️ Edit Post
                    </Link>
                    {listing.status !== "RENTED" ? (
                      <button
                        type="button"
                        disabled={ownerBusy}
                        onClick={() => handleOwnerStatusAction("mark-occupied")}
                        className="rounded-xl border border-amber-300 bg-amber-50 px-3 py-1.5 text-amber-800 hover:bg-amber-100 disabled:opacity-50"
                      >
                        ✓ Mark Occupied
                      </button>
                    ) : (
                      <button
                        type="button"
                        disabled={ownerBusy}
                        onClick={() => handleOwnerStatusAction("publish")}
                        className="rounded-xl border border-emerald-300 bg-emerald-50 px-3 py-1.5 text-emerald-700 hover:bg-emerald-100 disabled:opacity-50"
                      >
                        ↻ Mark Available
                      </button>
                    )}
                    {!confirmDelete ? (
                      <button
                        type="button"
                        disabled={ownerBusy}
                        onClick={() => setConfirmDelete(true)}
                        className="rounded-xl border border-red-200 px-3 py-1.5 text-red-600 hover:bg-red-50 disabled:opacity-50"
                      >
                        🗑 Delete Post
                      </button>
                    ) : (
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          disabled={ownerBusy}
                          onClick={handleOwnerDelete}
                          className="rounded-xl bg-red-600 px-3 py-1.5 text-white hover:bg-red-700 disabled:opacity-50"
                        >
                          Confirm Delete
                        </button>
                        <button
                          type="button"
                          onClick={() => setConfirmDelete(false)}
                          className="rounded-xl border border-slate-300 px-2.5 py-1.5 text-slate-600 hover:bg-slate-50"
                        >
                          Cancel
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              </ClientOnly>
            )}
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <div className="flex flex-wrap items-center gap-2 text-xs font-semibold">
                  <span className="rounded-full bg-indigo-50 px-3 py-1 text-indigo-700">
                    {listing.listingType.replace("_", " ")}
                  </span>
                  <span className="rounded-full bg-slate-200 px-3 py-1 text-slate-700">
                    {listing.sourceType.replace("_", " ")}
                  </span>
                  {listing.lastConfirmedAt && (
                    <span className="rounded-full bg-emerald-50 px-3 py-1 text-emerald-700">
                      ✓ Confirmed {new Date(listing.lastConfirmedAt).toLocaleDateString("en-IN")}
                    </span>
                  )}
                  {listing.lastSeenAt && (
                    <span className="rounded-full bg-amber-50 px-3 py-1 text-amber-700">
                      Last seen {new Date(listing.lastSeenAt).toLocaleDateString("en-IN")}
                    </span>
                  )}
                </div>
                {listing.sourceAttribution?.sourceUrl && (
                  <p className="mt-2 text-xs text-slate-500">
                    Source: {listing.sourceAttribution.providerName ?? listing.sourceType} •{" "}
                    <a
                      href={listing.sourceAttribution.sourceUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="font-medium text-indigo-600 underline"
                    >
                      View original listing
                    </a>
                  </p>
                )}
                <h1 className="mt-3 break-words text-2xl font-bold text-slate-900 sm:text-3xl">{listing.title}</h1>
                <p className="mt-1 text-sm text-slate-600">
                  {[
                    listing.buildingName,
                    listing.location.publicAddress,
                    listing.location.localityName,
                    listing.location.cityName,
                    listing.location.stateName,
                    listing.location.countryCode,
                  ]
                    .filter(Boolean)
                    .join(", ")}
                </p>
                {(() => {
                  const rawUrl = (listing.regionalAttributes as Record<string, unknown> | undefined)
                    ?.locationUrl;
                  const mapHref =
                    typeof rawUrl === "string" && rawUrl.startsWith("http")
                      ? rawUrl
                      : listing.location.latitude != null && listing.location.longitude != null
                        ? `https://www.google.com/maps?q=${listing.location.latitude},${listing.location.longitude}`
                        : null;
                  if (!mapHref) return null;
                  return (
                    <a
                      href={mapHref}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="mt-2 inline-flex items-center gap-1.5 rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
                    >
                      📍 View Location on Map ↗
                    </a>
                  );
                })()}
              </div>
              <div className="flex w-full flex-col items-start gap-2 rounded-2xl border border-slate-200 bg-white px-5 py-4 text-left shadow-sm lg:w-auto lg:items-end lg:px-6 lg:text-right">
                <div className="text-2xl font-bold text-slate-900">
                  {formatMoneyMinor(listing.rentMinor, listing.currency)}
                  <span className="text-sm font-normal text-slate-500">
                    {" "}
                    / {listing.billingPeriod.toLowerCase()}
                  </span>
                </div>
                {listing.depositMinor != null && (
                  <p className="text-xs text-slate-500">
                    Deposit: {formatMoneyMinor(listing.depositMinor, listing.depositCurrency ?? listing.currency)}
                  </p>
                )}
                {listing.brokerageType && (
                  <p className="text-xs font-medium text-emerald-700">
                    {listing.brokerageType === "NO_BROKERAGE"
                      ? "✓ Zero Brokerage"
                      : `Brokerage: ${listing.brokerageType.replace("_", " ")}`}
                  </p>
                )}
                <ClientOnly>
                  <div className="mt-1 flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      onClick={toggleFavorite}
                      className={`rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
                        saved
                          ? "border-rose-200 bg-rose-50 text-rose-700"
                          : "border-slate-200 text-slate-700 hover:bg-slate-50"
                      }`}
                    >
                      {saved ? "♥ Saved" : "♡ Save"}
                    </button>
                    <button
                      type="button"
                      onClick={handleExplainMatch}
                      disabled={explaining}
                      className="rounded-xl border border-indigo-200 bg-indigo-50 px-3 py-1.5 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
                    >
                      {explaining ? "Analyzing..." : "✨ AI Highlights"}
                    </button>
                    <a
                      href={`https://wa.me/?text=${encodeURIComponent(
                        `${listing.title} (${formatMoneyMinor(listing.rentMinor, listing.currency)}/mo) in ${[listing.location.localityName, listing.location.cityName].filter(Boolean).join(", ")} — ${typeof window !== "undefined" ? window.location.href : ""}`
                      )}`}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="rounded-xl border border-emerald-200 bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-700 hover:bg-emerald-100"
                    >
                      📤 WhatsApp Share
                    </a>
                  </div>
                </ClientOnly>
                {saveMsg && (
                  <p className="text-[11px] text-indigo-700">
                    {saveMsg}{" "}
                    <Link href="/saved" className="font-semibold underline">
                      View Saved Posts →
                    </Link>
                  </p>
                )}
              </div>
            </div>

            {matchReasons && (
              <div className="rounded-2xl border border-indigo-200 bg-indigo-50/70 p-4">
                <p className="text-xs font-bold uppercase tracking-wide text-indigo-700">
                  ✨ AI Summary &amp; Highlights
                </p>
                <ul className="mt-2 space-y-1 text-sm text-slate-800">
                  {matchReasons.map((r) => (
                    <li key={r}>✓ {r}</li>
                  ))}
                </ul>
              </div>
            )}

            {listing.images.length > 0 && (
              <div className="space-y-3">
                <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                  <img
                    src={listing.images[activeImageIdx]?.url ?? listing.images[0].url}
                    alt={listing.title}
                    className="h-56 w-full object-cover sm:h-80 lg:h-96"
                  />
                </div>
                {listing.images.length > 1 && (
                  <div className="flex gap-2 overflow-x-auto pb-1">
                    {listing.images.map((img, idx) => (
                      <button
                        key={img.id}
                        type="button"
                        onClick={() => setActiveImageIdx(idx)}
                        className={`shrink-0 overflow-hidden rounded-xl border-2 transition ${
                          idx === activeImageIdx ? "border-indigo-600" : "border-transparent opacity-75 hover:opacity-100"
                        }`}
                      >
                        <img src={img.url} alt="" className="h-16 w-24 object-cover" />
                      </button>
                    ))}
                  </div>
                )}
              </div>
            )}

            <div className="grid gap-6 md:grid-cols-3">
              <div className="space-y-5 rounded-2xl border border-slate-200 bg-white p-6 md:col-span-2">
                <div className="flex flex-wrap gap-3 border-b border-slate-100 pb-4 text-xs font-medium text-slate-700">
                  {listing.furnishing && (
                    <span className="rounded-lg bg-slate-100 px-3 py-1.5">
                      Furnishing: {listing.furnishing.replace("_", " ")}
                    </span>
                  )}
                  {listing.occupancyType && (
                    <span className="rounded-lg bg-slate-100 px-3 py-1.5">
                      Occupancy: {listing.occupancyType}
                    </span>
                  )}
                  {listing.availableFrom && (
                    <span className="rounded-lg bg-slate-100 px-3 py-1.5">
                      Available: {listing.availableFrom}
                    </span>
                  )}
                </div>

                <div>
                  <h2 className="text-lg font-semibold text-slate-900">Overview</h2>
                  <p className="mt-2 whitespace-pre-line text-sm leading-relaxed text-slate-700">
                    {listing.description || "No description provided."}
                  </p>
                </div>

                {listing.amenities.length > 0 && (
                  <div>
                    <h3 className="text-sm font-semibold text-slate-900">Amenities</h3>
                    <div className="mt-2 flex flex-wrap gap-2">
                      {listing.amenities.map((a) => (
                        <span
                          key={a}
                          className="rounded-full bg-indigo-50 px-3 py-1 text-xs font-medium text-indigo-700"
                        >
                          ✓ {a.replace("_", " ")}
                        </span>
                      ))}
                    </div>
                  </div>
                )}

                {(() => {
                  const reg = (listing.regionalAttributes ?? {}) as Record<string, unknown>;
                  const setupCost = typeof reg.setupCostMajor === "number" ? reg.setupCostMajor : null;
                  const maintCost =
                    typeof reg.maintenanceMonthlyMajor === "number"
                      ? reg.maintenanceMonthlyMajor
                      : null;
                  const maidAvail = typeof reg.maidAvailable === "boolean" ? reg.maidAvailable : null;
                  const maidCost =
                    typeof reg.maidCostMonthlyMajor === "number" ? reg.maidCostMonthlyMajor : null;
                  const cookAvail = typeof reg.cookAvailable === "boolean" ? reg.cookAvailable : null;
                  const cookCost =
                    typeof reg.cookCostMonthlyMajor === "number" ? reg.cookCostMonthlyMajor : null;
                  const otherCosts =
                    typeof reg.otherMonthlyCostsNote === "string" ? reg.otherMonthlyCostsNote : null;
                  const tenantPref =
                    typeof reg.tenantPreference === "string"
                      ? reg.tenantPreference
                      : typeof reg.genderPreference === "string"
                        ? reg.genderPreference
                        : null;
                  const dietPref =
                    typeof reg.dietPreference === "string" ? reg.dietPreference : null;
                  const bhkVal = typeof reg.bhk === "string" ? reg.bhk : null;
                  const customAttrs = Array.isArray(reg.customAttributes)
                    ? (reg.customAttributes as { label?: string; value?: string }[]).filter(
                        (a) => a?.label && a?.value
                      )
                    : [];

                  const hasExtras =
                    setupCost !== null ||
                    maintCost !== null ||
                    maidAvail !== null ||
                    cookAvail !== null ||
                    Boolean(otherCosts) ||
                    Boolean(tenantPref) ||
                    Boolean(dietPref) ||
                    Boolean(bhkVal) ||
                    customAttrs.length > 0 ||
                    listing.houseRules.length > 0;

                  if (!hasExtras) return null;

                  return (
                    <div className="space-y-4 border-t border-slate-100 pt-4">
                      <h3 className="text-sm font-semibold text-slate-900">
                        Additional Costs, House Help &amp; Custom Details
                      </h3>
                      <div className="grid gap-3 sm:grid-cols-2">
                        {setupCost !== null && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">One-time Setup Cost</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {setupCost === 0 ? "Zero setup cost" : `₹${setupCost.toLocaleString("en-IN")}`}
                            </div>
                          </div>
                        )}
                        {maintCost !== null && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Monthly Maintenance</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {maintCost === 0 ? "Included" : `₹${maintCost.toLocaleString("en-IN")} / month`}
                            </div>
                          </div>
                        )}
                        {maidAvail !== null && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Maid / House Help</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {maidAvail
                                ? maidCost !== null
                                  ? `Available (₹${maidCost.toLocaleString("en-IN")} / month)`
                                  : "Available"
                                : "Not available"}
                            </div>
                          </div>
                        )}
                        {cookAvail !== null && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Cook</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {cookAvail
                                ? cookCost !== null
                                  ? `Available (₹${cookCost.toLocaleString("en-IN")} / month)`
                                  : "Available"
                                : "Not available"}
                            </div>
                          </div>
                        )}
                        {bhkVal && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Configuration</span>
                            <div className="mt-0.5 font-semibold text-slate-900">{bhkVal}</div>
                          </div>
                        )}
                        {tenantPref && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Flatmate / Tenant Type</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {tenantPref.replace("_", " ")}
                            </div>
                          </div>
                        )}
                        {dietPref && (
                          <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">Food Preference</span>
                            <div className="mt-0.5 font-semibold text-slate-900">
                              {dietPref.replaceAll("_", " ")}
                            </div>
                          </div>
                        )}
                        {customAttrs.map((attr, idx) => (
                          <div key={`${attr.label}-${idx}`} className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs">
                            <span className="text-slate-500">{attr.label}</span>
                            <div className="mt-0.5 font-semibold text-slate-900">{attr.value}</div>
                          </div>
                        ))}
                      </div>
                      {otherCosts && (
                        <p className="text-xs text-slate-600">
                          <span className="font-semibold text-slate-800">Other Shared Costs:</span>{" "}
                          {otherCosts}
                        </p>
                      )}
                      {listing.houseRules.length > 0 && (
                        <div>
                          <span className="text-xs font-semibold text-slate-700">House Rules:</span>
                          <div className="mt-1.5 flex flex-wrap gap-1.5">
                            {listing.houseRules.map((rule) => (
                              <span
                                key={rule}
                                className="rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-medium text-amber-800"
                              >
                                {rule}
                              </span>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  );
                })()}
              </div>

              <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6">
                <h2 className="text-lg font-semibold text-slate-900">Contact Poster</h2>
                <p className="text-sm font-medium text-slate-800">
                  {listing.ownerDisplayName ?? "RentMate Admin (External Post)"}
                </p>
                <p className="text-xs text-slate-500">
                  Contact policy: {listing.contactVisibility.replace("_", " ")}
                </p>
                {(() => {
                  const attr = (listing.sourceAttribution ?? {}) as Record<string, unknown>;
                  const reg = (listing.regionalAttributes ?? {}) as Record<string, unknown>;
                  const extContact = ((reg.externalContact as Record<string, unknown> | undefined) ??
                    attr) as Record<string, unknown>;
                  const sourceUrl =
                    typeof attr.sourceUrl === "string" && attr.sourceUrl.startsWith("http")
                      ? attr.sourceUrl
                      : typeof reg.externalPostUrl === "string" &&
                          reg.externalPostUrl.startsWith("http")
                        ? reg.externalPostUrl
                        : null;
                  const contactPhone =
                    typeof extContact.contactPhone === "string" ? extContact.contactPhone : null;
                  const contactWhatsapp =
                    typeof extContact.contactWhatsapp === "string"
                      ? extContact.contactWhatsapp
                      : null;
                  const contactEmail =
                    typeof extContact.contactEmail === "string" ? extContact.contactEmail : null;
                  const contactName =
                    typeof extContact.contactName === "string" ? extContact.contactName : null;
                  const contactHandle =
                    typeof extContact.contactHandle === "string" ? extContact.contactHandle : null;
                  const otherContact =
                    typeof extContact.otherContactInfo === "string"
                      ? extContact.otherContactInfo
                      : null;
                  const hasExtInfo = Boolean(
                    sourceUrl ||
                      contactPhone ||
                      contactWhatsapp ||
                      contactEmail ||
                      contactName ||
                      contactHandle ||
                      otherContact ||
                      attr.postedOnBehalfOfAdmin
                  );
                  if (!hasExtInfo) return null;
                  return (
                    <div className="space-y-2 rounded-xl border border-indigo-200 bg-indigo-50/70 p-3.5 text-xs">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-bold text-indigo-900">
                          External Post &amp; Contact Details
                        </span>
                        {Boolean(attr.postedOnBehalfOfAdmin) && (
                          <span className="rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-semibold text-amber-800">
                            Posted by Admin
                          </span>
                        )}
                      </div>
                      {typeof attr.providerName === "string" && (
                        <p className="text-slate-600">Source: {attr.providerName}</p>
                      )}
                      {contactName && (
                        <p className="text-slate-800">
                          Contact Name: <strong>{contactName}</strong>
                        </p>
                      )}
                      {contactPhone && (
                        <p>
                          Phone:{" "}
                          <a
                            href={`tel:${contactPhone.replace(/\s+/g, "")}`}
                            className="font-semibold text-indigo-700 hover:underline"
                          >
                            {contactPhone}
                          </a>
                        </p>
                      )}
                      {contactWhatsapp && (
                        <p>
                          WhatsApp:{" "}
                          <a
                            href={
                              contactWhatsapp.startsWith("http")
                                ? contactWhatsapp
                                : `https://wa.me/${contactWhatsapp.replace(/[^0-9]/g, "")}`
                            }
                            target="_blank"
                            rel="noopener noreferrer"
                            className="font-semibold text-emerald-700 hover:underline"
                          >
                            {contactWhatsapp} ↗
                          </a>
                        </p>
                      )}
                      {contactEmail && (
                        <p>
                          Email:{" "}
                          <a
                            href={`mailto:${contactEmail}`}
                            className="font-semibold text-indigo-700 hover:underline"
                          >
                            {contactEmail}
                          </a>
                        </p>
                      )}
                      {contactHandle && (
                        <p className="text-slate-800">
                          Handle / DM: <strong>{contactHandle}</strong>
                        </p>
                      )}
                      {otherContact && <p className="text-slate-700">{otherContact}</p>}
                      {sourceUrl && (
                        <a
                          href={sourceUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="mt-1 inline-flex w-full items-center justify-center gap-1 rounded-lg bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
                        >
                          Open Original Post ↗
                        </a>
                      )}
                    </div>
                  );
                })()}
                {revealedEmail && (
                  <p className="rounded-lg bg-emerald-50 p-2.5 text-xs font-medium text-emerald-800">
                    Contact Email: {revealedEmail}
                  </p>
                )}

                <ClientOnly>
                  <div className="space-y-3 border-t border-slate-100 pt-3">
                    {currentUser && listing.ownerUserId === currentUser.id ? (
                      <div className="rounded-xl bg-indigo-50 p-3 text-xs text-indigo-800">
                        <p className="font-semibold">You are the owner of this post.</p>
                        <Link
                          href="/inquiries"
                          className="mt-2 inline-block rounded-lg bg-indigo-600 px-3 py-1.5 font-semibold text-white hover:bg-indigo-700"
                        >
                          Open Seeker Chats in Messages →
                        </Link>
                      </div>
                    ) : (
                      <>
                        <div className="flex gap-1.5">
                          <button
                            type="button"
                            onClick={() => setContactMode("CHAT")}
                            className={`flex-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold transition ${
                              contactMode === "CHAT"
                                ? "bg-indigo-600 text-white"
                                : "bg-slate-100 text-slate-700 hover:bg-slate-200"
                            }`}
                          >
                            💬 Chat with Owner
                          </button>
                          <button
                            type="button"
                            onClick={() => setContactMode("INQUIRY")}
                            className={`flex-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold transition ${
                              contactMode === "INQUIRY"
                                ? "bg-slate-900 text-white"
                                : "bg-slate-100 text-slate-700 hover:bg-slate-200"
                            }`}
                          >
                            📩 Quick Inquiry
                          </button>
                        </div>

                        {contactMode === "CHAT" ? (
                          <div className="space-y-2.5">
                            {!currentUser ? (
                              <div className="rounded-xl bg-slate-50 p-3 text-xs text-slate-600">
                                <Link
                                  href="/auth/login"
                                  className="font-semibold text-indigo-600 underline"
                                >
                                  Sign in
                                </Link>{" "}
                                to start a live 2-way chat with the owner.
                              </div>
                            ) : !listing.ownerUserId ? (
                              <p className="rounded-xl bg-amber-50 p-3 text-xs text-amber-800">
                                This imported listing uses external contact details above.
                              </p>
                            ) : (
                              <>
                                <div className="max-h-60 space-y-2 overflow-y-auto rounded-xl border border-slate-200 bg-slate-50 p-3">
                                  {!chatThread || chatThread.messages.length === 0 ? (
                                    <p className="text-center text-[11px] text-slate-500">
                                      No messages yet. Say hi to {listing.ownerDisplayName ?? "the owner"}!
                                    </p>
                                  ) : (
                                    chatThread.messages.map((m) => {
                                      const mine = m.senderUserId === currentUser.id;
                                      return (
                                        <div
                                          key={m.id}
                                          className={`flex flex-col ${
                                            mine ? "items-end" : "items-start"
                                          }`}
                                        >
                                          <div
                                            className={`max-w-[85%] break-words rounded-xl px-3 py-2 text-xs ${
                                              mine
                                                ? "bg-indigo-600 text-white"
                                                : "border border-slate-200 bg-white text-slate-800"
                                            }`}
                                          >
                                            <p>{m.body}</p>
                                          </div>
                                          <span className="mt-0.5 text-[10px] text-slate-400">
                                            {mine ? "You" : m.senderDisplayName} ·{" "}
                                            {new Date(m.createdAt).toLocaleTimeString([], {
                                              hour: "2-digit",
                                              minute: "2-digit",
                                            })}
                                          </span>
                                        </div>
                                      );
                                    })
                                  )}
                                </div>

                                <div className="flex flex-wrap gap-1.5">
                                  {INQUIRY_TEMPLATES.map((tpl, i) => (
                                    <button
                                      key={tpl}
                                      type="button"
                                      onClick={() => setChatInput(tpl)}
                                      className="rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] text-slate-700 hover:border-indigo-300 hover:text-indigo-700"
                                    >
                                      {i === 0 ? "Ask for visit" : i === 1 ? "Ask utilities" : "Express interest"}
                                    </button>
                                  ))}
                                  <button
                                    type="button"
                                    onClick={() =>
                                      setChatInput(
                                        "📅 Visit Request: Tomorrow at 11:00 AM — does this timing work for viewing the flat?"
                                      )
                                    }
                                    className="rounded-full border border-indigo-200 bg-indigo-50 px-2.5 py-1 text-[11px] font-medium text-indigo-700 hover:bg-indigo-100"
                                  >
                                    📅 Tomorrow 11 AM
                                  </button>
                                </div>

                                <form onSubmit={sendChatMessage} className="flex gap-2">
                                  <input
                                    type="text"
                                    placeholder="Message the owner..."
                                    value={chatInput}
                                    onChange={(e) => setChatInput(e.target.value)}
                                    className="min-w-0 flex-1 rounded-xl border border-slate-300 px-3 py-2 text-xs outline-none focus:border-indigo-500"
                                  />
                                  <button
                                    type="submit"
                                    disabled={chatBusy || !chatInput.trim()}
                                    className="shrink-0 rounded-xl bg-indigo-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                                  >
                                    {chatBusy ? "..." : "Send"}
                                  </button>
                                </form>
                                {chatError && <p className="text-xs text-red-600">{chatError}</p>}
                                <Link
                                  href="/inquiries"
                                  className="inline-block text-[11px] font-semibold text-indigo-600 hover:underline"
                                >
                                  Open all chats in Messages →
                                </Link>
                              </>
                            )}
                          </div>
                        ) : (
                          <div className="space-y-2.5">
                            <div className="flex flex-wrap gap-1.5">
                              {INQUIRY_TEMPLATES.map((tpl, i) => (
                                <button
                                  key={tpl}
                                  type="button"
                                  onClick={() => setInquiryMessage(tpl)}
                                  className="rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] text-slate-700 hover:border-indigo-300 hover:text-indigo-700"
                                >
                                  {i === 0 ? "Ask for visit" : i === 1 ? "Ask utilities" : "Express interest"}
                                </button>
                              ))}
                            </div>
                            <textarea
                              rows={3}
                              placeholder="Ask about availability, move-in date, or visit timing..."
                              value={inquiryMessage}
                              onChange={(e) => setInquiryMessage(e.target.value)}
                              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs outline-none focus:border-indigo-500"
                            />
                            <button
                              type="button"
                              onClick={submitInquiry}
                              className="w-full rounded-xl bg-indigo-600 py-2.5 text-xs font-semibold text-white shadow-xs hover:bg-indigo-700"
                            >
                              Send Inquiry
                            </button>
                            {inquiryStatus && <p className="text-xs text-indigo-700">{inquiryStatus}</p>}
                          </div>
                        )}
                      </>
                    )}
                  </div>
                </ClientOnly>

                <div className="pt-2">
                  <button
                    type="button"
                    onClick={() => setShowReport((v) => !v)}
                    className="text-xs font-medium text-red-600 hover:underline"
                  >
                    Report this listing
                  </button>
                </div>
                {reportMsg && <p className="text-xs text-indigo-700">{reportMsg}</p>}
                {showReport && (
                  <div className="space-y-2 border-t border-slate-100 pt-3">
                    <select
                      value={reportReason}
                      onChange={(e) => setReportReason(e.target.value)}
                      className="w-full rounded-lg border border-slate-300 px-2 py-1.5 text-xs"
                    >
                      <option value="UNAVAILABLE">Already rented / unavailable</option>
                      <option value="DUPLICATE">Duplicate listing</option>
                      <option value="MISLEADING_PRICE">Misleading price</option>
                      <option value="SUSPICIOUS_CONTACT">Suspicious contact / scam</option>
                      <option value="PROHIBITED_CONTENT">Prohibited content</option>
                      <option value="DISCRIMINATION">Discrimination</option>
                      <option value="OTHER">Other</option>
                    </select>
                    <textarea
                      rows={2}
                      placeholder="Optional details..."
                      value={reportDesc}
                      onChange={(e) => setReportDesc(e.target.value)}
                      className="w-full rounded-lg border border-slate-300 px-2 py-1.5 text-xs"
                    />
                    <button
                      type="button"
                      onClick={submitReport}
                      className="w-full rounded-lg bg-red-600 py-1.5 text-xs font-semibold text-white"
                    >
                      Submit Report
                    </button>
                  </div>
                )}
              </div>
            </div>

            <section
              id="reviews"
              className="rounded-2xl border border-slate-200 bg-white p-6"
            >
              <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-100 pb-4">
                <div>
                  <h2 className="text-lg font-semibold text-slate-900">
                    Reviews &amp; Comments
                  </h2>
                  <p className="text-xs text-slate-500">
                    Ask questions about this society, commute, or flatmate vibe, or share a review if you visited.
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  {reviewsData && reviewsData.averageRating !== null && reviewsData.averageRating !== undefined ? (
                    <div className="flex items-center gap-1.5 rounded-xl bg-amber-50 px-3 py-1.5 text-sm font-semibold text-amber-800">
                      <span>★ {reviewsData.averageRating.toFixed(1)}</span>
                      <span className="text-xs font-normal text-amber-700">
                        ({reviewsData.totalReviews} {reviewsData.totalReviews === 1 ? "rating" : "ratings"})
                      </span>
                    </div>
                  ) : (
                    <span className="rounded-xl bg-slate-100 px-3 py-1.5 text-xs font-medium text-slate-600">
                      No ratings yet
                    </span>
                  )}
                  <span className="text-xs text-slate-500">
                    {reviewsData?.totalComments ?? 0}{" "}
                    {(reviewsData?.totalComments ?? 0) === 1 ? "comment" : "comments"}
                  </span>
                </div>
              </div>

              <ClientOnly>
                <form
                  onSubmit={submitReview}
                  className="mt-5 space-y-3 rounded-xl border border-slate-200 bg-slate-50 p-4"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-slate-700">
                      Optional Star Rating
                    </span>
                    <div className="flex items-center gap-1">
                      {[1, 2, 3, 4, 5].map((star) => (
                        <button
                          key={star}
                          type="button"
                          onClick={() =>
                            setReviewRating((prev) => (prev === star ? null : star))
                          }
                          aria-label={`Rate ${star} stars`}
                          className={`rounded-lg px-2 py-1 text-sm transition ${
                            reviewRating !== null && star <= reviewRating
                              ? "bg-amber-100 text-amber-600"
                              : "bg-white text-slate-400 hover:text-amber-500"
                          }`}
                        >
                          ★
                        </button>
                      ))}
                      <button
                        type="button"
                        onClick={() => setReviewRating(null)}
                        className={`ml-1 rounded-lg px-2 py-1 text-[11px] font-medium ${
                          reviewRating === null
                            ? "bg-indigo-100 text-indigo-700"
                            : "bg-white text-slate-500 hover:bg-slate-100"
                        }`}
                      >
                        Comment only
                      </button>
                    </div>
                  </div>
                  <textarea
                    rows={3}
                    required
                    minLength={2}
                    maxLength={1500}
                    placeholder={
                      currentUser
                        ? "Write your review, question, or feedback about this post..."
                        : "Sign in to write a review or comment..."
                    }
                    value={reviewComment}
                    onChange={(e) => setReviewComment(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm outline-none focus:border-indigo-500"
                  />
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    {reviewMsg ? (
                      <p className="text-xs text-indigo-700">{reviewMsg}</p>
                    ) : (
                      <span className="text-[11px] text-slate-500">
                        {currentUser
                          ? `Posting as ${currentUser.displayName}`
                          : "Please sign in before posting."}
                      </span>
                    )}
                    {currentUser ? (
                      <button
                        type="submit"
                        disabled={reviewBusy || !reviewComment.trim()}
                        className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                      >
                        {reviewBusy ? "Posting..." : "Post Review / Comment"}
                      </button>
                    ) : (
                      <Link
                        href="/auth/login"
                        className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700"
                      >
                        Sign in to comment
                      </Link>
                    )}
                  </div>
                </form>
              </ClientOnly>

              <div className="mt-5 space-y-3">
                {!reviewsData || reviewsData.items.length === 0 ? (
                  <p className="rounded-xl border border-dashed border-slate-200 py-6 text-center text-xs text-slate-500">
                    No reviews or comments yet. Be the first to ask a question or leave a review.
                  </p>
                ) : (
                  reviewsData.items.map((item) => {
                    const canDelete = Boolean(
                      currentUser &&
                        (currentUser.id === item.authorUserId ||
                          currentUser.roles?.includes("ADMIN"))
                    );
                    return (
                      <div
                        key={item.id}
                        className="rounded-xl border border-slate-200 bg-white p-4"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <span className="text-sm font-semibold text-slate-900">
                              {item.authorDisplayName}
                            </span>
                            {item.authorUserId === listing.ownerUserId && (
                              <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] font-semibold text-indigo-700">
                                Poster
                              </span>
                            )}
                            {item.rating !== null && item.rating !== undefined && (
                              <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-semibold text-amber-700">
                                {"★".repeat(item.rating)}
                                {"☆".repeat(Math.max(0, 5 - item.rating))}
                              </span>
                            )}
                          </div>
                          <div className="flex items-center gap-3">
                            <span className="text-[11px] text-slate-400">
                              {new Date(item.createdAt).toLocaleDateString()}
                            </span>
                            {canDelete && (
                              <button
                                type="button"
                                disabled={reviewBusy}
                                onClick={() => deleteReview(item.id)}
                                className="text-[11px] font-semibold text-red-600 hover:underline disabled:opacity-50"
                              >
                                Delete
                              </button>
                            )}
                          </div>
                        </div>
                        <p className="mt-2 whitespace-pre-line text-sm text-slate-700">
                          {item.comment}
                        </p>
                      </div>
                    );
                  })
                )}
              </div>
            </section>
          </div>
        )}
      </main>
    </div>
  );
}
