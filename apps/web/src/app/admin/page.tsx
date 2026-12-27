"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, formatMoneyMinor } from "@/lib/api";
import type {
  AdminAnalytics,
  AdminIngestionRun,
  AdminListingDetail,
  AdminOverview,
  AdminReviewDetail,
  AdminSourceView,
  AdminUserDetail,
  AnalyticsLabelCount,
  AppFeedbackItem,
  AppFeedbackListResponse,
  AuditEventItem,
} from "@/lib/types";

type AdminTab =
  | "USERS"
  | "LISTINGS"
  | "ANALYTICS"
  | "FETCH_JOBS"
  | "REVIEWS"
  | "APP_FEEDBACK"
  | "REPORTS"
  | "AUDIT";

interface ReportItem {
  id: string;
  listingId?: string | null;
  reason: string;
  description?: string | null;
  status: string;
  createdAt: string;
}

const ALL_ROLES = ["SEEKER", "OWNER", "TENANT", "BROKER", "DATA_OPS", "ADMIN"] as const;

export default function AdminDashboardPage() {
  const [activeTab, setActiveTab] = useState<AdminTab>("USERS");
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [analytics, setAnalytics] = useState<AdminAnalytics | null>(null);
  const [users, setUsers] = useState<AdminUserDetail[]>([]);
  const [listings, setListings] = useState<AdminListingDetail[]>([]);
  const [reviews, setReviews] = useState<AdminReviewDetail[]>([]);
  const [appFeedback, setAppFeedback] = useState<AppFeedbackItem[]>([]);
  const [sources, setSources] = useState<AdminSourceView[]>([]);
  const [runs, setRuns] = useState<AdminIngestionRun[]>([]);
  const [reports, setReports] = useState<ReportItem[]>([]);

  const [jobName, setJobName] = useState("");
  const [jobType, setJobType] = useState("PUBLIC_WEB_LLM");
  const [jobUrl, setJobUrl] = useState("");
  const [jobIntervalSec, setJobIntervalSec] = useState("3600");
  const [jobAutoPublish, setJobAutoPublish] = useState(true);

  const [pasteSourceName, setPasteSourceName] = useState("");
  const [pasteSourceUrl, setPasteSourceUrl] = useState("");
  const [pasteRawText, setPasteRawText] = useState("");
  const [pasteAutoPublish, setPasteAutoPublish] = useState(true);
  const [auditLogs, setAuditLogs] = useState<AuditEventItem[]>([]);

  const [userSearch, setUserSearch] = useState("");
  const [userStatusFilter, setUserStatusFilter] = useState("");
  const [listingSearch, setListingSearch] = useState("");
  const [listingStatusFilter, setListingStatusFilter] = useState("");

  const [error, setError] = useState<string | null>(null);
  const [actionMsg, setActionMsg] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const [blockTargetUser, setBlockTargetUser] = useState<AdminUserDetail | null>(null);
  const [blockUserReason, setBlockUserReason] = useState("");
  const [blockUserListings, setBlockUserListings] = useState(true);

  const [blockTargetListing, setBlockTargetListing] = useState<AdminListingDetail | null>(null);
  const [blockListingReason, setBlockListingReason] = useState("");

  const loadOverview = useCallback(async () => {
    const data = await apiRequest<AdminOverview>("/api/v1/admin/overview");
    setOverview(data);
  }, []);

  const loadUsers = useCallback(async () => {
    const params = new URLSearchParams();
    if (userSearch.trim()) params.set("q", userSearch.trim());
    if (userStatusFilter) params.set("status", userStatusFilter);
    const qs = params.toString();
    const data = await apiRequest<AdminUserDetail[]>(
      `/api/v1/admin/users${qs ? `?${qs}` : ""}`
    );
    setUsers(data);
  }, [userSearch, userStatusFilter]);

  const loadListings = useCallback(async () => {
    const params = new URLSearchParams();
    if (listingSearch.trim()) params.set("q", listingSearch.trim());
    if (listingStatusFilter) params.set("status", listingStatusFilter);
    const qs = params.toString();
    const data = await apiRequest<AdminListingDetail[]>(
      `/api/v1/admin/listings${qs ? `?${qs}` : ""}`
    );
    setListings(data);
  }, [listingSearch, listingStatusFilter]);

  const loadReviews = useCallback(async () => {
    const data = await apiRequest<AdminReviewDetail[]>("/api/v1/admin/reviews");
    setReviews(data);
  }, []);

  const loadAppFeedback = useCallback(async () => {
    const data = await apiRequest<AppFeedbackListResponse>("/api/v1/app-feedback");
    setAppFeedback(data.items);
  }, []);

  const loadReports = useCallback(async () => {
    const data = await apiRequest<ReportItem[]>("/api/v1/admin/reports");
    setReports(data);
  }, []);

  const loadAuditLogs = useCallback(async () => {
    const data = await apiRequest<AuditEventItem[]>("/api/v1/admin/audit-logs");
    setAuditLogs(data);
  }, []);

  const loadFetchJobs = useCallback(async () => {
    const [srcData, runData] = await Promise.all([
      apiRequest<AdminSourceView[]>("/api/v1/admin/sources"),
      apiRequest<AdminIngestionRun[]>("/api/v1/admin/ingestion-runs"),
    ]);
    setSources(srcData);
    setRuns(runData);
  }, []);

  const loadAnalytics = useCallback(async () => {
    const data = await apiRequest<AdminAnalytics>("/api/v1/admin/analytics");
    setAnalytics(data);
  }, []);

  const loadAll = useCallback(async () => {
    setError(null);
    try {
      await Promise.all([loadOverview(), loadUsers(), loadListings()]);
    } catch (err) {
      setError(
        err instanceof ApiClientError
          ? err.message
          : "Admin access required. Sign in with an ADMIN account."
      );
    }
  }, [loadOverview, loadUsers, loadListings]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  useEffect(() => {
    if (error) return;
    if (activeTab === "ANALYTICS") {
      loadAnalytics().catch(() => {});
    } else if (activeTab === "REVIEWS") {
      loadReviews().catch(() => {});
    } else if (activeTab === "APP_FEEDBACK") {
      loadAppFeedback().catch(() => {});
    } else if (activeTab === "FETCH_JOBS") {
      loadFetchJobs().catch(() => {});
    } else if (activeTab === "REPORTS") {
      loadReports().catch(() => {});
    } else if (activeTab === "AUDIT") {
      loadAuditLogs().catch(() => {});
    }
  }, [
    activeTab,
    error,
    loadAnalytics,
    loadReviews,
    loadAppFeedback,
    loadFetchJobs,
    loadReports,
    loadAuditLogs,
  ]);

  async function confirmBlockUser() {
    if (!blockTargetUser) return;
    setBusyId(blockTargetUser.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/users/${blockTargetUser.id}/block`, {
        method: "POST",
        body: JSON.stringify({
          reason: blockUserReason.trim() || "Blocked by admin",
          blockListings: blockUserListings,
        }),
      });
      setActionMsg(`User ${blockTargetUser.email} has been blocked.`);
      setBlockTargetUser(null);
      setBlockUserReason("");
      await Promise.all([loadOverview(), loadUsers(), loadListings()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not block user.");
    } finally {
      setBusyId(null);
    }
  }

  async function unblockUser(user: AdminUserDetail) {
    setBusyId(user.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/users/${user.id}/unblock`, { method: "POST" });
      setActionMsg(`User ${user.email} is now active.`);
      await Promise.all([loadOverview(), loadUsers()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not unblock user.");
    } finally {
      setBusyId(null);
    }
  }

  async function toggleUserRole(user: AdminUserDetail, role: string) {
    const hasRole = user.roles.includes(role);
    const nextRoles = hasRole
      ? user.roles.filter((r) => r !== role)
      : [...user.roles, role];
    if (nextRoles.length === 0) {
      setActionMsg("User must keep at least one role.");
      return;
    }
    setBusyId(user.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/users/${user.id}/roles`, {
        method: "PATCH",
        body: JSON.stringify({ roles: nextRoles }),
      });
      setActionMsg(`Updated roles for ${user.email}.`);
      await loadUsers();
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not update roles.");
    } finally {
      setBusyId(null);
    }
  }

  async function confirmBlockListing() {
    if (!blockTargetListing) return;
    setBusyId(blockTargetListing.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/listings/${blockTargetListing.id}/block`, {
        method: "POST",
        body: JSON.stringify({
          reason: blockListingReason.trim() || "Blocked by admin",
        }),
      });
      setActionMsg(`Post "${blockTargetListing.title}" has been blocked.`);
      setBlockTargetListing(null);
      setBlockListingReason("");
      await Promise.all([loadOverview(), loadListings(), loadUsers()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not block post.");
    } finally {
      setBusyId(null);
    }
  }

  async function unblockListing(listing: AdminListingDetail) {
    setBusyId(listing.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/listings/${listing.id}/unblock`, {
        method: "POST",
        body: JSON.stringify({ reason: "Restored by admin" }),
      });
      setActionMsg(`Post "${listing.title}" restored to ACTIVE.`);
      await Promise.all([loadOverview(), loadListings(), loadUsers()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not unblock post.");
    } finally {
      setBusyId(null);
    }
  }

  async function deleteListing(listing: AdminListingDetail) {
    setBusyId(listing.id);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/listings/${listing.id}?reason=Removed+by+admin`, {
        method: "DELETE",
      });
      setActionMsg(`Post "${listing.title}" permanently removed from listings.`);
      await Promise.all([loadOverview(), loadListings(), loadUsers()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not remove post.");
    } finally {
      setBusyId(null);
    }
  }

  async function deleteReview(reviewId: string) {
    setBusyId(reviewId);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/reviews/${reviewId}`, { method: "DELETE" });
      setActionMsg("Review/comment removed.");
      await Promise.all([loadOverview(), loadReviews()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not remove review.");
    } finally {
      setBusyId(null);
    }
  }

  async function deleteAppFeedback(feedbackId: string) {
    setBusyId(feedbackId);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/app-feedback/${feedbackId}`, { method: "DELETE" });
      setActionMsg("App feedback removed.");
      await loadAppFeedback();
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not remove feedback.");
    } finally {
      setBusyId(null);
    }
  }

  async function resolveReport(
    reportId: string,
    status: "RESOLVED_ACTIONED" | "RESOLVED_DISMISSED"
  ) {
    setBusyId(reportId);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/reports/${reportId}/resolve`, {
        method: "POST",
        body: JSON.stringify({ status, resolutionNote: "Resolved via Admin Portal" }),
      });
      setActionMsg(`Report marked ${status}.`);
      await Promise.all([loadOverview(), loadReports()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not resolve report.");
    } finally {
      setBusyId(null);
    }
  }

  async function createScheduledJob(e: React.FormEvent) {
    e.preventDefault();
    if (!jobName.trim() || !jobUrl.trim()) return;
    setBusyId("create-job");
    setActionMsg(null);
    try {
      const code = `JOB_${jobName
        .trim()
        .toUpperCase()
        .replace(/[^A-Z0-9]+/g, "_")
        .slice(0, 24)}_${Date.now().toString().slice(-4)}`;
      await apiRequest("/api/v1/admin/sources", {
        method: "POST",
        body: JSON.stringify({
          providerCode: code,
          displayName: jobName.trim(),
          providerType: jobType,
          targetSourceType: "PUBLIC_FEED",
          feedUrl: jobUrl.trim(),
          minimumIntervalSeconds: Number(jobIntervalSec) || 3600,
          autoPublishConfidenceThreshold: jobAutoPublish ? 0.5 : 1.1,
          enabled: true,
        }),
      });
      setJobName("");
      setJobUrl("");
      setActionMsg("Scheduled fetch job created and enabled. It will fetch via LLM on schedule (or click Run Now).");
      await Promise.all([loadOverview(), loadFetchJobs()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not schedule job.");
    } finally {
      setBusyId(null);
    }
  }

  async function runJobNow(sourceId: string) {
    setBusyId(sourceId);
    setActionMsg(null);
    try {
      const run = await apiRequest<AdminIngestionRun>(`/api/v1/admin/sources/${sourceId}/runs`, {
        method: "POST",
      });
      const errMsg =
        run.errorSummary && typeof run.errorSummary.message === "string"
          ? ` — ${run.errorSummary.message}`
          : "";
      setActionMsg(
        `Job run ${run.status}: fetched ${run.recordsFetched}, created ${run.recordsCreated}, updated ${run.recordsUpdated}, skipped ${run.recordsSkipped}${errMsg}`
      );
      await Promise.all([loadOverview(), loadListings(), loadFetchJobs()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Job run failed.");
    } finally {
      setBusyId(null);
    }
  }

  async function toggleJobEnabled(sourceId: string, currentlyEnabled: boolean) {
    setBusyId(sourceId);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/sources/${sourceId}`, {
        method: "PATCH",
        body: JSON.stringify({ enabled: !currentlyEnabled }),
      });
      setActionMsg(currentlyEnabled ? "Scheduled job paused." : "Scheduled job enabled.");
      await loadFetchJobs();
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not update job.");
    } finally {
      setBusyId(null);
    }
  }

  async function deleteJob(sourceId: string) {
    setBusyId(sourceId);
    setActionMsg(null);
    try {
      await apiRequest(`/api/v1/admin/sources/${sourceId}`, { method: "DELETE" });
      setActionMsg("Scheduled job deleted.");
      await Promise.all([loadOverview(), loadFetchJobs()]);
    } catch (err) {
      setActionMsg(err instanceof ApiClientError ? err.message : "Could not delete job.");
    } finally {
      setBusyId(null);
    }
  }

  async function importPastedPosts(e: React.FormEvent) {
    e.preventDefault();
    if (!pasteRawText.trim()) return;
    setBusyId("paste-import");
    setActionMsg(null);
    try {
      const run = await apiRequest<AdminIngestionRun>("/api/v1/admin/sources/import-from-text", {
        method: "POST",
        body: JSON.stringify({
          rawText: pasteRawText.trim(),
          sourceUrl: pasteSourceUrl.trim() || null,
          sourceName: pasteSourceName.trim() || "External Community Post",
          autoPublish: pasteAutoPublish,
        }),
      });
      setPasteRawText("");
      setActionMsg(
        `LLM extracted ${run.recordsFetched} post(s): ${run.recordsCreated} created, ${run.recordsUpdated} updated, ${run.recordsSkipped} skipped (posted on behalf of Admin).`
      );
      await Promise.all([loadOverview(), loadListings(), loadFetchJobs()]);
    } catch (err) {
      setActionMsg(
        err instanceof ApiClientError ? err.message : "LLM extraction import failed."
      );
    } finally {
      setBusyId(null);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 sm:py-8">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <span className="inline-block rounded-full bg-amber-100 px-3 py-0.5 text-[11px] font-bold uppercase tracking-wide text-amber-800">
              Admin Control Center
            </span>
            <h1 className="mt-2 text-2xl font-bold text-slate-900">
              Platform Administration
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Inspect full account &amp; post details, block or restore users and posts, moderate reviews, and review audit logs.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Link
              href="/admin/listings"
              className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
            >
              Moderation Queue
            </Link>
            <Link
              href="/admin/reports"
              className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
            >
              Reports Page
            </Link>
            <Link
              href="/admin/sources"
              className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
            >
              Data Ingestion
            </Link>
          </div>
        </div>

        {error && (
          <div className="mt-6 rounded-2xl border border-red-200 bg-red-50 p-5 text-sm text-red-700">
            <p className="font-semibold">{error}</p>
            <p className="mt-1 text-xs text-red-600">
              Configure <code className="font-mono">ADMIN_BOOTSTRAP_EMAILS</code> in{" "}
              <code className="font-mono">.env</code> with your account email and log in again to receive ADMIN access.
            </p>
          </div>
        )}

        {actionMsg && (
          <div className="mt-4 rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-2.5 text-xs font-medium text-indigo-800">
            {actionMsg}
          </div>
        )}

        {overview && (
          <div className="mt-6 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
            <StatCard label="Total Users" value={overview.totalUsers} sub={`${overview.activeUsers} active`} />
            <StatCard
              label="Blocked Users"
              value={overview.blockedUsers}
              tone={overview.blockedUsers > 0 ? "danger" : "neutral"}
            />
            <StatCard
              label="Posts"
              value={overview.totalListings}
              sub={`${overview.activeListings} active · ${overview.blockedListings} blocked`}
            />
            <StatCard
              label="Reports / Queue"
              value={overview.openReports + overview.pendingReviewListings}
              sub={`${overview.openReports} reports · ${overview.pendingReviewListings} pending`}
            />
            <StatCard
              label="Reviews & Comments"
              value={overview.totalReviews}
              sub={`${overview.registeredSources} feeds`}
            />
            <StatCard
              label="Visitors Today"
              value={overview.todayUniqueVisitors ?? 0}
              sub={`${overview.totalPageViews ?? 0} total views`}
            />
          </div>
        )}

        {!error && (
          <>
            <div className="mt-6 flex gap-2 overflow-x-auto border-b border-slate-200 pb-3">
              {(
                [
                  { id: "USERS", label: `Users (${users.length})` },
                  { id: "LISTINGS", label: `All Posts (${listings.length})` },
                  { id: "ANALYTICS", label: "📊 Analytics & Visitors" },
                  { id: "FETCH_JOBS", label: "External Fetch Jobs (LLM)" },
                  { id: "REVIEWS", label: "Listing Reviews" },
                  { id: "APP_FEEDBACK", label: "App Feedback" },
                  { id: "REPORTS", label: "Open Reports" },
                  { id: "AUDIT", label: "Audit Logs" },
                ] as const
              ).map((tab) => (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`shrink-0 whitespace-nowrap rounded-xl px-4 py-2 text-xs font-semibold transition ${
                    activeTab === tab.id
                      ? "bg-slate-900 text-white"
                      : "border border-slate-200 bg-white text-slate-700 hover:bg-slate-100"
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>

            {activeTab === "USERS" && (
              <section className="mt-5 space-y-4">
                <div className="flex flex-col gap-2.5 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:flex-wrap sm:gap-3">
                  <input
                    type="text"
                    placeholder="Search user by name, email, city, or phone..."
                    value={userSearch}
                    onChange={(e) => setUserSearch(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs outline-none focus:border-indigo-500 sm:min-w-[240px] sm:flex-1"
                  />
                  <select
                    aria-label="Filter user status"
                    value={userStatusFilter}
                    onChange={(e) => setUserStatusFilter(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs sm:w-auto"
                  >
                    <option value="">All Statuses</option>
                    <option value="ACTIVE">Active</option>
                    <option value="SUSPENDED">Blocked (Suspended)</option>
                    <option value="PENDING_VERIFICATION">Pending Verification</option>
                    <option value="DELETED">Deleted</option>
                  </select>
                  <button
                    type="button"
                    onClick={() => loadUsers()}
                    className="w-full rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 sm:w-auto"
                  >
                    Apply Filter
                  </button>
                </div>

                {blockTargetUser && (
                  <div className="rounded-2xl border-2 border-red-300 bg-red-50 p-5">
                    <h3 className="text-sm font-bold text-red-900">
                      Block User: {blockTargetUser.displayName} ({blockTargetUser.email})
                    </h3>
                    <p className="mt-1 text-xs text-red-700">
                      This immediately suspends the account and revokes all active login sessions.
                    </p>
                    <div className="mt-3 space-y-3">
                      <input
                        type="text"
                        placeholder="Reason for blocking (shown in audit log)..."
                        value={blockUserReason}
                        onChange={(e) => setBlockUserReason(e.target.value)}
                        className="w-full rounded-xl border border-red-200 bg-white px-3 py-2 text-xs"
                      />
                      <label className="flex items-center gap-2 text-xs font-medium text-red-900">
                        <input
                          type="checkbox"
                          checked={blockUserListings}
                          onChange={(e) => setBlockUserListings(e.target.checked)}
                        />
                        Also block/hide all posts created by this user
                      </label>
                      <div className="flex gap-2">
                        <button
                          type="button"
                          disabled={busyId === blockTargetUser.id}
                          onClick={confirmBlockUser}
                          className="rounded-xl bg-red-600 px-4 py-2 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                        >
                          Confirm Block User
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setBlockTargetUser(null);
                            setBlockUserReason("");
                          }}
                          className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-700"
                        >
                          Cancel
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                <div className="space-y-3">
                  {users.length === 0 ? (
                    <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                      No matching users found.
                    </p>
                  ) : (
                    users.map((u) => {
                      const isBlocked = u.status === "SUSPENDED" || u.status === "DELETED";
                      return (
                        <div
                          key={u.id}
                          className="rounded-2xl border border-slate-200 bg-white p-5"
                        >
                          <div className="flex flex-wrap items-start justify-between gap-4">
                            <div className="space-y-1">
                              <div className="flex flex-wrap items-center gap-2">
                                <span className="text-base font-bold text-slate-900">
                                  {u.displayName}
                                </span>
                                <span
                                  className={`rounded-full px-2.5 py-0.5 text-[11px] font-bold ${
                                    u.status === "ACTIVE"
                                      ? "bg-emerald-100 text-emerald-800"
                                      : isBlocked
                                        ? "bg-red-100 text-red-800"
                                        : "bg-slate-100 text-slate-700"
                                  }`}
                                >
                                  {u.status}
                                </span>
                                {u.roles.map((r) => (
                                  <span
                                    key={r}
                                    className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] font-semibold text-indigo-700"
                                  >
                                    {r}
                                  </span>
                                ))}
                              </div>
                              <p className="text-xs text-slate-600">
                                Email: <span className="font-medium text-slate-800">{u.email}</span>
                                {u.phoneE164 ? ` · Phone: ${u.phoneE164}` : ""}
                                {u.city ? ` · City: ${u.city}` : ""} ({u.countryCode})
                              </p>
                              <p className="text-[11px] text-slate-500">
                                ID: <code className="font-mono">{u.id}</code> · Joined{" "}
                                {new Date(u.createdAt).toLocaleDateString()}
                                {u.lastLoginAt
                                  ? ` · Last login ${new Date(u.lastLoginAt).toLocaleDateString()}`
                                  : " · Never logged in"}
                              </p>
                              <div className="flex flex-wrap gap-3 pt-1 text-xs text-slate-600">
                                <span>
                                  Posts: <strong>{u.listingsCount}</strong> ({u.activeListingsCount} active)
                                </span>
                                <span>
                                  Reports on posts: <strong>{u.reportsAgainstCount}</strong>
                                </span>
                                <span>
                                  Email verified: <strong>{u.emailVerified ? "Yes" : "No"}</strong>
                                </span>
                              </div>
                              {isBlocked && u.blockedReason && (
                                <p className="mt-1 rounded-lg bg-red-50 px-2.5 py-1 text-xs text-red-700">
                                  Block reason: {u.blockedReason}
                                </p>
                              )}
                            </div>

                            <div className="flex flex-col items-end gap-2">
                              <div className="flex flex-wrap gap-2">
                                {isBlocked ? (
                                  <button
                                    type="button"
                                    disabled={busyId === u.id}
                                    onClick={() => unblockUser(u)}
                                    className="rounded-xl bg-emerald-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                                  >
                                    Unblock User
                                  </button>
                                ) : (
                                  <button
                                    type="button"
                                    disabled={busyId === u.id}
                                    onClick={() => {
                                      setBlockTargetUser(u);
                                      setBlockUserReason("");
                                      setBlockUserListings(true);
                                    }}
                                    className="rounded-xl bg-red-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                                  >
                                    Block User
                                  </button>
                                )}
                              </div>
                              <div className="flex flex-wrap items-center gap-1">
                                <span className="text-[11px] text-slate-400">Roles:</span>
                                {ALL_ROLES.map((role) => {
                                  const active = u.roles.includes(role);
                                  return (
                                    <button
                                      key={role}
                                      type="button"
                                      disabled={busyId === u.id}
                                      onClick={() => toggleUserRole(u, role)}
                                      className={`rounded-lg border px-2 py-0.5 text-[10px] font-semibold ${
                                        active
                                          ? "border-indigo-300 bg-indigo-50 text-indigo-700"
                                          : "border-slate-200 bg-white text-slate-500 hover:bg-slate-50"
                                      }`}
                                    >
                                      {active ? `✓ ${role}` : `+ ${role}`}
                                    </button>
                                  );
                                })}
                              </div>
                            </div>
                          </div>
                        </div>
                      );
                    })
                  )}
                </div>
              </section>
            )}

            {activeTab === "LISTINGS" && (
              <section className="mt-5 space-y-4">
                <div className="flex flex-col gap-2.5 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:flex-wrap sm:gap-3">
                  <input
                    type="text"
                    placeholder="Search post by title, city, locality, or ID..."
                    value={listingSearch}
                    onChange={(e) => setListingSearch(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs outline-none focus:border-indigo-500 sm:min-w-[240px] sm:flex-1"
                  />
                  <select
                    aria-label="Filter listing status"
                    value={listingStatusFilter}
                    onChange={(e) => setListingStatusFilter(e.target.value)}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs sm:w-auto"
                  >
                    <option value="">All Statuses</option>
                    <option value="ACTIVE">Active</option>
                    <option value="PENDING_REVIEW">Pending Review</option>
                    <option value="REJECTED">Blocked / Rejected</option>
                    <option value="RENTED">Occupied (Rented)</option>
                    <option value="PAUSED">Paused</option>
                    <option value="REMOVED">Removed</option>
                  </select>
                  <button
                    type="button"
                    onClick={() => loadListings()}
                    className="w-full rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 sm:w-auto"
                  >
                    Apply Filter
                  </button>
                </div>

                {blockTargetListing && (
                  <div className="rounded-2xl border-2 border-red-300 bg-red-50 p-5">
                    <h3 className="text-sm font-bold text-red-900">
                      Block Post: {blockTargetListing.title}
                    </h3>
                    <p className="mt-1 text-xs text-red-700">
                      This immediately hides the listing from public search and recommendations.
                    </p>
                    <div className="mt-3 space-y-3">
                      <input
                        type="text"
                        placeholder="Reason for blocking post..."
                        value={blockListingReason}
                        onChange={(e) => setBlockListingReason(e.target.value)}
                        className="w-full rounded-xl border border-red-200 bg-white px-3 py-2 text-xs"
                      />
                      <div className="flex gap-2">
                        <button
                          type="button"
                          disabled={busyId === blockTargetListing.id}
                          onClick={confirmBlockListing}
                          className="rounded-xl bg-red-600 px-4 py-2 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                        >
                          Confirm Block Post
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setBlockTargetListing(null);
                            setBlockListingReason("");
                          }}
                          className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-700"
                        >
                          Cancel
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                <div className="space-y-3">
                  {listings.length === 0 ? (
                    <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                      No matching posts found.
                    </p>
                  ) : (
                    listings.map((item) => {
                      const isBlocked =
                        item.status === "REJECTED" ||
                        item.status === "REMOVED" ||
                        item.moderationStatus === "REJECTED";
                      const ownerRecord = users.find((u) => u.id === item.ownerUserId);
                      return (
                        <div
                          key={item.id}
                          className="rounded-2xl border border-slate-200 bg-white p-5"
                        >
                          <div className="flex flex-wrap items-start justify-between gap-4">
                            <div className="flex gap-4">
                              {item.primaryImageUrl ? (
                                <img
                                  src={item.primaryImageUrl}
                                  alt={item.title}
                                  className="h-16 w-20 rounded-xl object-cover"
                                />
                              ) : (
                                <div className="flex h-16 w-20 items-center justify-center rounded-xl bg-slate-100 text-[10px] font-semibold text-slate-400">
                                  No photo
                                </div>
                              )}
                              <div className="space-y-1">
                                <div className="flex flex-wrap items-center gap-2">
                                  <Link
                                    href={`/listings/${item.id}`}
                                    className="text-base font-bold text-slate-900 hover:text-indigo-600 hover:underline"
                                  >
                                    {item.title}
                                  </Link>
                                  <span
                                    className={`rounded-full px-2.5 py-0.5 text-[11px] font-bold ${
                                      item.status === "ACTIVE"
                                        ? "bg-emerald-100 text-emerald-800"
                                        : isBlocked
                                          ? "bg-red-100 text-red-800"
                                          : "bg-amber-100 text-amber-800"
                                    }`}
                                  >
                                    {item.status}
                                  </span>
                                  <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-600">
                                    {item.listingType} · {item.sourceType}
                                  </span>
                                </div>
                                <p className="text-xs text-slate-600">
                                  {item.localityName ? `${item.localityName}, ` : ""}
                                  {item.cityName ?? "Unknown city"} ·{" "}
                                  <strong>{formatMoneyMinor(item.rentMinor, item.currency)}</strong>
                                </p>
                                <p className="text-xs text-slate-600">
                                  Poster: <strong>{item.ownerDisplayName}</strong>
                                  {item.ownerEmail ? ` (${item.ownerEmail})` : ""}
                                  {item.ownerStatus ? ` [${item.ownerStatus}]` : ""}
                                </p>
                                <p className="text-[11px] text-slate-500">
                                  ID: <code className="font-mono">{item.id}</code> · Reports:{" "}
                                  <strong>{item.reportCount}</strong> · Reviews:{" "}
                                  <strong>{item.reviewCount}</strong> · Created{" "}
                                  {new Date(item.createdAt).toLocaleDateString()}
                                </p>
                              </div>
                            </div>

                            <div className="flex flex-wrap gap-2">
                              <Link
                                href={`/listings/${item.id}`}
                                className="rounded-xl border border-slate-200 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                              >
                                View
                              </Link>
                              {isBlocked ? (
                                <button
                                  type="button"
                                  disabled={busyId === item.id}
                                  onClick={() => unblockListing(item)}
                                  className="rounded-xl bg-emerald-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                                >
                                  Unblock / Activate
                                </button>
                              ) : (
                                <button
                                  type="button"
                                  disabled={busyId === item.id}
                                  onClick={() => {
                                    setBlockTargetListing(item);
                                    setBlockListingReason("");
                                  }}
                                  className="rounded-xl bg-red-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                                >
                                  Block Post
                                </button>
                              )}
                              <button
                                type="button"
                                disabled={busyId === item.id}
                                onClick={() => deleteListing(item)}
                                className="rounded-xl border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-100 disabled:opacity-50"
                              >
                                Remove
                              </button>
                              {ownerRecord && ownerRecord.status === "ACTIVE" && (
                                <button
                                  type="button"
                                  disabled={busyId === ownerRecord.id}
                                  onClick={() => {
                                    setBlockTargetUser(ownerRecord);
                                    setActiveTab("USERS");
                                  }}
                                  className="rounded-xl border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-semibold text-amber-800 hover:bg-amber-100"
                                >
                                  Block Owner
                                </button>
                              )}
                            </div>
                          </div>
                        </div>
                      );
                    })
                  )}
                </div>
              </section>
            )}

            {activeTab === "REVIEWS" && (
              <section className="mt-5 space-y-3">
                {reviews.length === 0 ? (
                  <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                    No reviews or comments submitted yet.
                  </p>
                ) : (
                  reviews.map((rev) => (
                    <div
                      key={rev.id}
                      className="flex flex-wrap items-start justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5"
                    >
                      <div className="space-y-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-sm font-bold text-slate-900">
                            {rev.authorDisplayName}
                          </span>
                          {rev.rating !== null && rev.rating !== undefined && (
                            <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-semibold text-amber-700">
                              ★ {rev.rating}/5
                            </span>
                          )}
                          <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-600">
                            {rev.status}
                          </span>
                        </div>
                        <p className="text-xs text-slate-500">
                          On post:{" "}
                          <Link
                            href={`/listings/${rev.listingId}`}
                            className="font-semibold text-indigo-600 hover:underline"
                          >
                            {rev.listingTitle}
                          </Link>{" "}
                          · {new Date(rev.createdAt).toLocaleString()}
                        </p>
                        <p className="pt-1 text-sm text-slate-800">{rev.comment}</p>
                      </div>
                      <button
                        type="button"
                        disabled={busyId === rev.id}
                        onClick={() => deleteReview(rev.id)}
                        className="rounded-xl bg-red-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                      >
                        Delete
                      </button>
                    </div>
                  ))
                )}
              </section>
            )}

            {activeTab === "APP_FEEDBACK" && (
              <section className="mt-5 space-y-3">
                {appFeedback.length === 0 ? (
                  <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                    No RentMate app feedback submitted yet.
                  </p>
                ) : (
                  appFeedback.map((fb) => (
                    <div
                      key={fb.id}
                      className="flex flex-wrap items-start justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5"
                    >
                      <div className="space-y-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-sm font-bold text-slate-900">
                            {fb.authorDisplayName}
                          </span>
                          <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] font-semibold text-indigo-700">
                            {fb.category}
                          </span>
                          {fb.rating !== null && fb.rating !== undefined && (
                            <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-semibold text-amber-700">
                              ★ {fb.rating}/5
                            </span>
                          )}
                        </div>
                        {fb.title && (
                          <p className="text-sm font-semibold text-slate-900">{fb.title}</p>
                        )}
                        <p className="text-sm text-slate-700">{fb.comment}</p>
                        <p className="text-[11px] text-slate-400">
                          {new Date(fb.createdAt).toLocaleString()}
                        </p>
                      </div>
                      <button
                        type="button"
                        disabled={busyId === fb.id}
                        onClick={() => deleteAppFeedback(fb.id)}
                        className="rounded-xl bg-red-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                      >
                        Delete
                      </button>
                    </div>
                  ))
                )}
              </section>
            )}

            {activeTab === "REPORTS" && (
              <section className="mt-5 space-y-3">
                {reports.length === 0 ? (
                  <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                    No open reports.
                  </p>
                ) : (
                  reports.map((rep) => (
                    <div
                      key={rep.id}
                      className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5"
                    >
                      <div>
                        <p className="text-sm font-bold text-slate-900">
                          {rep.reason} ·{" "}
                          <span className="text-xs font-normal text-slate-500">
                            {new Date(rep.createdAt).toLocaleString()}
                          </span>
                        </p>
                        {rep.description && (
                          <p className="mt-1 text-xs text-slate-600">{rep.description}</p>
                        )}
                        {rep.listingId && (
                          <Link
                            href={`/listings/${rep.listingId}`}
                            className="mt-1 inline-block text-xs font-semibold text-indigo-600 hover:underline"
                          >
                            Inspect Reported Post →
                          </Link>
                        )}
                      </div>
                      <div className="flex gap-2">
                        <button
                          type="button"
                          disabled={busyId === rep.id}
                          onClick={() => resolveReport(rep.id, "RESOLVED_ACTIONED")}
                          className="rounded-xl bg-red-600 px-3 py-1.5 text-xs font-semibold text-white"
                        >
                          Action &amp; Resolve
                        </button>
                        <button
                          type="button"
                          disabled={busyId === rep.id}
                          onClick={() => resolveReport(rep.id, "RESOLVED_DISMISSED")}
                          className="rounded-xl border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700"
                        >
                          Dismiss
                        </button>
                      </div>
                    </div>
                  ))
                )}
              </section>
            )}

            {activeTab === "AUDIT" && (
              <section className="mt-5 space-y-2">
                {auditLogs.length === 0 ? (
                  <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-sm text-slate-500">
                    No audit events logged yet.
                  </p>
                ) : (
                  auditLogs.map((log) => (
                    <div
                      key={log.id}
                      className="rounded-xl border border-slate-200 bg-white px-4 py-3 text-xs"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-bold text-slate-900">{log.action}</span>
                        <span className="text-slate-400">
                          {new Date(log.createdAt).toLocaleString()}
                        </span>
                      </div>
                      <p className="mt-1 text-slate-600">
                        Resource: {log.resourceType} ({log.resourceId ?? "n/a"}) · Actor:{" "}
                        <code className="font-mono">{log.actorUserId ?? "system"}</code>
                      </p>
                    </div>
                  ))
                )}
              </section>
            )}

            {activeTab === "FETCH_JOBS" && (
              <section className="mt-5 space-y-6">
                <div className="grid gap-6 lg:grid-cols-2">
                  <form
                    onSubmit={createScheduledJob}
                    className="space-y-3 rounded-2xl border border-slate-200 bg-white p-5"
                  >
                    <h2 className="text-base font-bold text-slate-900">
                      Schedule Public Website / Facebook Post Fetch Job (LLM)
                    </h2>
                    <p className="text-xs text-slate-500">
                      Fetches publicly accessible URLs on schedule, extracts rental posts + contact details via LLM, links to the original post, and publishes on behalf of Admin. Pages behind a login wall or CAPTCHA must be imported via the text box on the right.
                    </p>
                    <div className="grid gap-3 sm:grid-cols-2">
                      <div>
                        <label className="mb-1 block text-xs font-semibold text-slate-700">
                          Job Name
                        </label>
                        <input
                          type="text"
                          required
                          placeholder="e.g. Hyderabad Public Flatmates Board"
                          value={jobName}
                          onChange={(e) => setJobName(e.target.value)}
                          className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                        />
                      </div>
                      <div>
                        <label className="mb-1 block text-xs font-semibold text-slate-700">
                          Source / Fetcher Type
                        </label>
                        <select
                          aria-label="Fetch source type"
                          value={jobType}
                          onChange={(e) => setJobType(e.target.value)}
                          className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                        >
                          <option value="PUBLIC_WEB_LLM">Any Public Website (LLM Fetch)</option>
                          <option value="FACEBOOK_PUBLIC_LLM">Facebook Public Page / Group (LLM)</option>
                          <option value="RSS_FEED">Public RSS / Atom Feed</option>
                          <option value="PARTNER_API">JSON Feed Endpoint</option>
                        </select>
                      </div>
                    </div>
                    <div>
                      <label className="mb-1 block text-xs font-semibold text-slate-700">
                        Public Page or Feed URL
                      </label>
                      <input
                        type="url"
                        required
                        placeholder="https://..."
                        value={jobUrl}
                        onChange={(e) => setJobUrl(e.target.value)}
                        className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                      />
                    </div>
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <select
                        aria-label="Schedule interval"
                        value={jobIntervalSec}
                        onChange={(e) => setJobIntervalSec(e.target.value)}
                        className="rounded-xl border border-slate-300 px-3 py-2 text-xs"
                      >
                        <option value="900">Every 15 minutes</option>
                        <option value="3600">Every 1 hour</option>
                        <option value="21600">Every 6 hours</option>
                        <option value="86400">Daily (24 hours)</option>
                      </select>
                      <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
                        <input
                          type="checkbox"
                          checked={jobAutoPublish}
                          onChange={(e) => setJobAutoPublish(e.target.checked)}
                        />
                        Auto-publish extracted posts as ACTIVE
                      </label>
                      <button
                        type="submit"
                        disabled={busyId === "create-job"}
                        className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                      >
                        {busyId === "create-job" ? "Scheduling..." : "Create & Schedule Job"}
                      </button>
                    </div>
                  </form>

                  <form
                    onSubmit={importPastedPosts}
                    className="space-y-3 rounded-2xl border border-indigo-200 bg-white p-5"
                  >
                    <h2 className="text-base font-bold text-slate-900">
                      Instant LLM Import from Pasted Facebook / External Posts
                    </h2>
                    <p className="text-xs text-slate-500">
                      Paste one or multiple posts copied from Facebook groups or websites (separate multiple posts with <code className="font-mono">---</code>). LLM extracts rent, location, contact phone/WhatsApp/email, and links to the original post on behalf of Admin.
                    </p>
                    <div className="grid gap-3 sm:grid-cols-2">
                      <input
                        type="text"
                        placeholder="Source label (e.g. Flats & Flatmates Hyderabad FB)"
                        value={pasteSourceName}
                        onChange={(e) => setPasteSourceName(e.target.value)}
                        className="rounded-xl border border-slate-300 px-3 py-2 text-xs"
                      />
                      <input
                        type="url"
                        placeholder="Original external / Facebook post link (https://...)"
                        value={pasteSourceUrl}
                        onChange={(e) => setPasteSourceUrl(e.target.value)}
                        className="rounded-xl border border-slate-300 px-3 py-2 text-xs"
                      />
                    </div>
                    <textarea
                      rows={5}
                      required
                      placeholder="Paste public rental / flatmate post text here (including contact number, WhatsApp, or email)..."
                      value={pasteRawText}
                      onChange={(e) => setPasteRawText(e.target.value)}
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                    />
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
                        <input
                          type="checkbox"
                          checked={pasteAutoPublish}
                          onChange={(e) => setPasteAutoPublish(e.target.checked)}
                        />
                        Publish immediately on behalf of Admin
                      </label>
                      <button
                        type="submit"
                        disabled={busyId === "paste-import"}
                        className="rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                      >
                        {busyId === "paste-import"
                          ? "Extracting with LLM..."
                          : "Extract with LLM & Post"}
                      </button>
                    </div>
                  </form>
                </div>

                <div className="space-y-3">
                  <h3 className="text-sm font-bold text-slate-900">
                    Scheduled External Fetch Jobs ({sources.length})
                  </h3>
                  {sources.length === 0 ? (
                    <p className="rounded-2xl border border-slate-200 bg-white p-6 text-center text-xs text-slate-500">
                      No external fetch jobs scheduled yet.
                    </p>
                  ) : (
                    sources.map(({ provider, connection }) => (
                      <div
                        key={provider.id}
                        className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-4"
                      >
                        <div className="min-w-0 flex-1 space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="text-sm font-bold text-slate-900">
                              {provider.displayName}
                            </span>
                            <span
                              className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                                provider.enabled
                                  ? "bg-emerald-100 text-emerald-700"
                                  : "bg-slate-100 text-slate-600"
                              }`}
                            >
                              {provider.enabled ? "SCHEDULED" : "PAUSED"}
                            </span>
                            <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] font-semibold text-indigo-700">
                              {provider.providerType}
                            </span>
                            {connection && (
                              <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-600">
                                {connection.status}
                                {connection.lastErrorCode ? ` (${connection.lastErrorCode})` : ""}
                              </span>
                            )}
                          </div>
                          {provider.feedUrl && (
                            <p className="break-all text-xs text-indigo-600">
                              {provider.feedUrl}
                            </p>
                          )}
                          <p className="text-[11px] text-slate-500">
                            Interval: every {Math.round(provider.minimumIntervalSeconds / 60)} min
                            {provider.lastRunAt
                              ? ` · Last run: ${new Date(provider.lastRunAt).toLocaleString()}`
                              : ""}
                            {provider.nextRunAt
                              ? ` · Next: ${new Date(provider.nextRunAt).toLocaleString()}`
                              : ""}
                          </p>
                        </div>
                        <div className="flex flex-wrap gap-2 text-xs font-semibold">
                          <button
                            type="button"
                            disabled={busyId === provider.id}
                            onClick={() => runJobNow(provider.id)}
                            className="rounded-xl bg-indigo-600 px-3 py-1.5 text-white hover:bg-indigo-700 disabled:opacity-50"
                          >
                            Run Now (LLM)
                          </button>
                          <button
                            type="button"
                            disabled={busyId === provider.id}
                            onClick={() => toggleJobEnabled(provider.id, provider.enabled)}
                            className="rounded-xl border border-slate-300 px-3 py-1.5 text-slate-700 hover:bg-slate-50"
                          >
                            {provider.enabled ? "Pause" : "Resume"}
                          </button>
                          <button
                            type="button"
                            disabled={busyId === provider.id}
                            onClick={() => deleteJob(provider.id)}
                            className="rounded-xl border border-red-200 bg-red-50 px-3 py-1.5 text-red-700 hover:bg-red-100"
                          >
                            Delete
                          </button>
                        </div>
                      </div>
                    ))
                  )}
                </div>

                {runs.length > 0 && (
                  <div className="space-y-2">
                    <h3 className="text-sm font-bold text-slate-900">Recent Fetch Runs</h3>
                    {runs.slice(0, 10).map((run) => (
                      <div
                        key={run.id}
                        className="rounded-xl border border-slate-200 bg-white px-4 py-3 text-xs"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <span className="font-bold text-slate-900">
                            {run.providerCode} · {run.status}
                          </span>
                          <span className="text-slate-400">
                            {new Date(run.startedAt).toLocaleString()}
                          </span>
                        </div>
                        <p className="mt-1 text-slate-600">
                          Fetched: {run.recordsFetched} · Created: {run.recordsCreated} · Updated:{" "}
                          {run.recordsUpdated} · Skipped: {run.recordsSkipped} · Failed:{" "}
                          {run.recordsFailed}
                        </p>
                        {run.errorSummary && typeof run.errorSummary.message === "string" && (
                          <p className="mt-1 text-red-600">{run.errorSummary.message}</p>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </section>
            )}

            {activeTab === "ANALYTICS" && (
              <section className="mt-5 space-y-6">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="text-lg font-bold text-slate-900">
                      Visitor &amp; Platform Analytics
                    </h2>
                    <p className="text-xs text-slate-500">
                      Real-time web traffic, device mix, engagement funnels, and supply distribution across India.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => void loadAnalytics()}
                    className="rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                  >
                    ↻ Refresh Analytics
                  </button>
                </div>

                {!analytics ? (
                  <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-500">
                    Loading analytics metrics...
                  </div>
                ) : (
                  <>
                    <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
                      <StatCard
                        label="Today Unique Visitors"
                        value={analytics.todayUniqueVisitors}
                        sub={`${analytics.todayPageViews} page views today`}
                      />
                      <StatCard
                        label="7-Day Unique Visitors"
                        value={analytics.last7DaysUniqueVisitors}
                        sub={`${analytics.last7DaysPageViews} page views (7d)`}
                      />
                      <StatCard
                        label="All-Time Visitors"
                        value={analytics.uniqueVisitors}
                        sub={`${analytics.totalPageViews} total views · ${analytics.last30DaysUniqueVisitors} (30d)`}
                      />
                      <StatCard
                        label="7d Visitor Auth Split"
                        value={analytics.signedInVisitors7d}
                        sub={`signed-in · ${analytics.anonymousVisitors7d} guest visitors`}
                      />
                      <StatCard
                        label="Growth (Last 7 Days)"
                        value={analytics.newUsersLast7Days}
                        sub={`new users · ${analytics.newListingsLast7Days} new posts`}
                      />
                      <StatCard
                        label="Chat & Inquiries"
                        value={analytics.totalChatMessages + analytics.totalInquiries}
                        sub={`${analytics.activeChatThreads} active threads · ${analytics.totalInquiries} inquiries`}
                      />
                      <StatCard
                        label="Saved & Alerts"
                        value={analytics.totalSavedFavorites}
                        sub={`saved posts · ${analytics.totalSavedSearches} alerts`}
                      />
                      <StatCard
                        label="App Feedback Count"
                        value={analytics.totalAppFeedback}
                        sub={
                          analytics.averageAppRating != null
                            ? `Avg rating: ${analytics.averageAppRating}/5 ★`
                            : "No ratings yet"
                        }
                      />
                    </div>

                    <div className="rounded-2xl border border-slate-200 bg-white p-5">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <h3 className="text-sm font-bold text-slate-900">
                          14-Day Visitor &amp; Page View Trend (IST)
                        </h3>
                        <div className="flex items-center gap-3 text-[11px] text-slate-500">
                          <span className="inline-flex items-center gap-1">
                            <span className="h-2.5 w-2.5 rounded-sm bg-indigo-200" /> Page Views
                          </span>
                          <span className="inline-flex items-center gap-1">
                            <span className="h-2.5 w-2.5 rounded-sm bg-indigo-600" /> Unique Visitors
                          </span>
                        </div>
                      </div>
                      {(() => {
                        const maxViews = Math.max(
                          1,
                          ...analytics.dailyTraffic.map((d) => d.pageViews)
                        );
                        return (
                          <div className="mt-4 grid grid-cols-7 gap-2 sm:grid-cols-14">
                            {analytics.dailyTraffic.map((pt) => {
                              const viewPct = Math.max(4, Math.round((pt.pageViews / maxViews) * 100));
                              const uniqPct = Math.max(
                                pt.uniqueVisitors > 0 ? 4 : 0,
                                Math.round((pt.uniqueVisitors / maxViews) * 100)
                              );
                              return (
                                <div
                                  key={pt.date}
                                  title={`${pt.date}: ${pt.uniqueVisitors} visitors, ${pt.pageViews} views`}
                                  className="flex flex-col items-center gap-1"
                                >
                                  <div className="flex h-28 w-full items-end justify-center gap-0.5 rounded-lg bg-slate-50 px-1 pt-2">
                                    <div
                                      style={{ height: `${viewPct}%` }}
                                      className="w-2 rounded-t bg-indigo-200"
                                    />
                                    <div
                                      style={{ height: `${uniqPct}%` }}
                                      className="w-2 rounded-t bg-indigo-600"
                                    />
                                  </div>
                                  <span className="text-[10px] font-medium text-slate-500">
                                    {pt.date.slice(5)}
                                  </span>
                                  <span className="text-[10px] font-bold text-slate-700">
                                    {pt.uniqueVisitors}/{pt.pageViews}
                                  </span>
                                </div>
                              );
                            })}
                          </div>
                        );
                      })()}
                    </div>

                    <div className="grid gap-5 lg:grid-cols-2">
                      <BreakdownCard
                        title="Top Visited Pages"
                        items={analytics.topPages}
                        emptyText="No page views recorded yet."
                        barColor="bg-indigo-600"
                      />
                      <BreakdownCard
                        title="Visitor Device Mix"
                        items={analytics.deviceBreakdown}
                        emptyText="No device telemetry yet."
                        barColor="bg-violet-600"
                      />
                      <BreakdownCard
                        title="Active Listings by City"
                        items={analytics.listingsByCity}
                        emptyText="No active listings yet."
                        barColor="bg-emerald-600"
                      />
                      <BreakdownCard
                        title="Active Listings by Category"
                        items={analytics.listingsByCategory}
                        emptyText="No active categories yet."
                        barColor="bg-amber-500"
                      />
                      <BreakdownCard
                        title="Inventory by Source"
                        items={analytics.listingsBySource}
                        emptyText="No source breakdown yet."
                        barColor="bg-sky-600"
                      />
                    </div>
                  </>
                )}
              </section>
            )}
          </>
        )}
      </main>
    </div>
  );
}

function BreakdownCard({
  title,
  items,
  emptyText,
  barColor,
}: {
  title: string;
  items: AnalyticsLabelCount[];
  emptyText: string;
  barColor: string;
}) {
  const maxVal = Math.max(1, ...items.map((i) => i.count));
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-5">
      <h3 className="text-sm font-bold text-slate-900">{title}</h3>
      {items.length === 0 ? (
        <p className="mt-3 text-xs text-slate-500">{emptyText}</p>
      ) : (
        <div className="mt-3 space-y-2.5">
          {items.map((item) => {
            const pct = Math.max(4, Math.round((item.count / maxVal) * 100));
            return (
              <div key={item.label} className="space-y-1 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="truncate font-medium text-slate-700">{item.label}</span>
                  <span className="shrink-0 font-bold text-slate-900">{item.count}</span>
                </div>
                <div className="h-2 overflow-hidden rounded-full bg-slate-100">
                  <div style={{ width: `${pct}%` }} className={`h-full rounded-full ${barColor}`} />
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}

function StatCard({
  label,
  value,
  sub,
  tone = "neutral",
}: {
  label: string;
  value: number;
  sub?: string;
  tone?: "neutral" | "danger";
}) {
  return (
    <div
      className={`rounded-2xl border p-4 ${
        tone === "danger"
          ? "border-red-200 bg-red-50"
          : "border-slate-200 bg-white"
      }`}
    >
      <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">
        {label}
      </p>
      <p
        className={`mt-1 text-2xl font-extrabold ${
          tone === "danger" ? "text-red-700" : "text-slate-900"
        }`}
      >
        {value}
      </p>
      {sub && <p className="mt-0.5 text-[11px] text-slate-500">{sub}</p>}
    </div>
  );
}
