"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { ListingCard } from "@/components/ListingCard";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import { Navbar } from "@/components/Navbar";
import {
  AUTH_SESSION_EVENT,
  ApiClientError,
  aiRequest,
  apiRequest,
  getStoredAccessToken,
} from "@/lib/api";
import type {
  AlertDraftSuggestion,
  BrokerageType,
  FurnishingStatus,
  ListingType,
  OccupancyType,
  SavedSearch,
  SearchResults,
} from "@/lib/types";

const ALERT_EXAMPLES = [
  {
    label: "Prestige Replacement",
    prompt:
      "Male replacement in Prestige High Fields Financial District Hyderabad under 25k furnished with gym and attached bath",
  },
  {
    label: "Koramangala Private Room",
    prompt:
      "Furnished private room in Koramangala Bengaluru under 18k no brokerage with wifi and washing machine",
  },
  {
    label: "Gachibowli 2BHK",
    prompt:
      "Semi-furnished 2BHK apartment in Gachibowli Hyderabad under 32k with parking and lift for bachelors",
  },
  {
    label: "Golf Edge Flatmate",
    prompt: "Single room or flatmate in Golf Edge Hyderabad under 26k with AC and balcony",
  },
];

const AMENITY_OPTIONS = [
  "WIFI",
  "ATTACHED_BATHROOM",
  "AC",
  "POWER_BACKUP",
  "PARKING",
  "LIFT",
  "SECURITY",
  "WASHING_MACHINE",
  "FRIDGE",
  "BALCONY",
];

interface DraftFormState {
  name: string;
  customPrompt: string;
  city: string;
  localities: string;
  q: string;
  listingType: ListingType | "";
  minRentMajor: string;
  maxRentMajor: string;
  furnishing: FurnishingStatus | "";
  occupancy: OccupancyType | "";
  brokerageType: BrokerageType | "";
  availableFrom: string;
  amenities: string[];
  notificationEnabled: boolean;
}

const EMPTY_DRAFT: DraftFormState = {
  name: "",
  customPrompt: "",
  city: "",
  localities: "",
  q: "",
  listingType: "",
  minRentMajor: "",
  maxRentMajor: "",
  furnishing: "",
  occupancy: "",
  brokerageType: "",
  availableFrom: "",
  amenities: [],
  notificationEnabled: true,
};

interface AlertErrorState {
  message: string;
  requiresAuth: boolean;
}

function getTodayIsoLocal(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function filtersToDraftState(
  name: string,
  filters: Record<string, unknown>,
  customPrompt?: string | null,
  notificationEnabled = true
): DraftFormState {
  const localitiesArr = Array.isArray(filters.localities)
    ? (filters.localities as string[])
    : [];
  const listingTypesArr = Array.isArray(filters.listingTypes)
    ? (filters.listingTypes as ListingType[])
    : [];
  const furnishingArr = Array.isArray(filters.furnishing)
    ? (filters.furnishing as FurnishingStatus[])
    : [];
  const occupancyArr = Array.isArray(filters.occupancy)
    ? (filters.occupancy as OccupancyType[])
    : [];
  const amenitiesArr = Array.isArray(filters.amenities)
    ? (filters.amenities as string[])
    : [];
  const minMinor = typeof filters.minRentMinor === "number" ? filters.minRentMinor : null;
  const maxMinor = typeof filters.maxRentMinor === "number" ? filters.maxRentMinor : null;

  return {
    name,
    customPrompt: customPrompt ?? "",
    city: typeof filters.city === "string" ? filters.city : "",
    localities: localitiesArr.join(", "),
    q: typeof filters.q === "string" ? filters.q : "",
    listingType: listingTypesArr[0] ?? "",
    minRentMajor: minMinor != null ? String(Math.round(minMinor / 100)) : "",
    maxRentMajor: maxMinor != null ? String(Math.round(maxMinor / 100)) : "",
    furnishing: furnishingArr[0] ?? "",
    occupancy: occupancyArr[0] ?? "",
    brokerageType:
      typeof filters.brokerageType === "string"
        ? (filters.brokerageType as BrokerageType)
        : "",
    availableFrom:
      typeof filters.availableFrom === "string" ? filters.availableFrom : "",
    amenities: amenitiesArr,
    notificationEnabled,
  };
}

function draftStateToSearchFilter(form: DraftFormState): Record<string, unknown> {
  const minNum = form.minRentMajor.trim() ? Number(form.minRentMajor) : null;
  const maxNum = form.maxRentMajor.trim() ? Number(form.maxRentMajor) : null;
  const hasRent = (minNum !== null && !Number.isNaN(minNum)) || (maxNum !== null && !Number.isNaN(maxNum));
  const locList = form.localities
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);

  return {
    countryCode: "IN",
    city: form.city.trim() || null,
    localities: locList.length > 0 ? locList : null,
    q: form.q.trim() || null,
    listingTypes: form.listingType ? [form.listingType] : null,
    currency: hasRent ? "INR" : null,
    minRentMinor: minNum !== null && !Number.isNaN(minNum) ? Math.max(0, Math.round(minNum * 100)) : null,
    maxRentMinor: maxNum !== null && !Number.isNaN(maxNum) ? Math.max(0, Math.round(maxNum * 100)) : null,
    furnishing: form.furnishing ? [form.furnishing] : null,
    occupancy: form.occupancy ? [form.occupancy] : null,
    brokerageType: form.brokerageType || null,
    availableFrom: form.availableFrom || null,
    amenities: form.amenities.length > 0 ? form.amenities : null,
    sort: "NEWEST",
  };
}

function buildFilterBadges(filters: Record<string, unknown>): string[] {
  const badges: string[] = [];
  if (typeof filters.city === "string" && filters.city) {
    badges.push(`📍 ${filters.city}`);
  }
  if (Array.isArray(filters.localities) && filters.localities.length > 0) {
    badges.push(`Area: ${(filters.localities as string[]).join(", ")}`);
  }
  if (typeof filters.q === "string" && filters.q) {
    badges.push(`Keywords: "${filters.q}"`);
  }
  if (Array.isArray(filters.listingTypes) && filters.listingTypes.length > 0) {
    badges.push((filters.listingTypes as string[]).map((t) => t.replace(/_/g, " ")).join(", "));
  }
  const minM = typeof filters.minRentMinor === "number" ? filters.minRentMinor : null;
  const maxM = typeof filters.maxRentMinor === "number" ? filters.maxRentMinor : null;
  if (minM != null && maxM != null) {
    badges.push(`₹${Math.round(minM / 100).toLocaleString("en-IN")}–₹${Math.round(maxM / 100).toLocaleString("en-IN")}/mo`);
  } else if (maxM != null) {
    badges.push(`≤ ₹${Math.round(maxM / 100).toLocaleString("en-IN")}/mo`);
  } else if (minM != null) {
    badges.push(`≥ ₹${Math.round(minM / 100).toLocaleString("en-IN")}/mo`);
  }
  if (Array.isArray(filters.furnishing) && filters.furnishing.length > 0) {
    badges.push(String(filters.furnishing[0]).replace(/_/g, " "));
  }
  if (Array.isArray(filters.occupancy) && filters.occupancy.length > 0) {
    badges.push(`${String(filters.occupancy[0])} occupancy`);
  }
  if (filters.brokerageType === "NO_BROKERAGE") {
    badges.push("Zero Brokerage");
  }
  if (typeof filters.availableFrom === "string" && filters.availableFrom) {
    badges.push(`From ${filters.availableFrom}`);
  }
  if (Array.isArray(filters.amenities) && filters.amenities.length > 0) {
    badges.push(
      (filters.amenities as string[]).slice(0, 4).map((a) => a.replace(/_/g, " ")).join(" • ")
    );
  }
  return badges;
}

function buildExploreHref(filters: Record<string, unknown>): string {
  const params = new URLSearchParams();
  if (typeof filters.city === "string" && filters.city) params.set("city", filters.city);
  if (Array.isArray(filters.localities) && filters.localities.length > 0) {
    params.set("localities", (filters.localities as string[]).join(","));
  }
  if (typeof filters.q === "string" && filters.q) params.set("q", filters.q);
  if (typeof filters.maxRentMinor === "number") {
    params.set("maxRentMajor", String(Math.round(filters.maxRentMinor / 100)));
  }
  if (Array.isArray(filters.listingTypes) && filters.listingTypes.length > 0) {
    params.set("listingType", String(filters.listingTypes[0]));
  }
  if (Array.isArray(filters.furnishing) && filters.furnishing.length > 0) {
    params.set("furnishing", String(filters.furnishing[0]));
  }
  if (typeof filters.brokerageType === "string" && filters.brokerageType) {
    params.set("brokerageType", filters.brokerageType);
  }
  return `/search?${params.toString()}`;
}

export default function SavedSearchesPage() {
  const [items, setItems] = useState<SavedSearch[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<AlertErrorState | null>(null);
  const [banner, setBanner] = useState<{ text: string; tone: "success" | "error" } | null>(null);

  // Builder state
  const [builderMode, setBuilderMode] = useState<"AI" | "MANUAL">("AI");
  const [aiPrompt, setAiPrompt] = useState("");
  const [aiParsing, setAiParsing] = useState(false);
  const [aiMeta, setAiMeta] = useState<{ modelUsed: string; fallbackUsed: boolean; tags: string[] } | null>(null);
  const [draftOpen, setDraftOpen] = useState(false);
  const [draftForm, setDraftForm] = useState<DraftFormState>(EMPTY_DRAFT);
  const [savingDraft, setSavingDraft] = useState(false);

  // Preview & edit state per saved alert
  const [previewResults, setPreviewResults] = useState<Record<string, SearchResults>>({});
  const [previewLoadingId, setPreviewLoadingId] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editForm, setEditForm] = useState<DraftFormState>(EMPTY_DRAFT);
  const [savingEdit, setSavingEdit] = useState(false);

  const todayIso = getTodayIsoLocal();

  async function load() {
    setLoading(true);
    setError(null);
    const hasAccessToken = Boolean(getStoredAccessToken());
    const hasRefreshToken =
      typeof window !== "undefined" && Boolean(window.localStorage.getItem("rentmate_refresh_token"));
    if (!hasAccessToken && !hasRefreshToken) {
      setItems([]);
      setError({ message: "Sign in to save and manage search alerts.", requiresAuth: true });
      setLoading(false);
      return;
    }

    try {
      const data = await apiRequest<SavedSearch[]>("/api/v1/saved-searches");
      setItems(data);
    } catch (err) {
      if (err instanceof ApiClientError && err.status === 401) {
        setError({
          message: "Your session expired. Sign in again to manage your search alerts.",
          requiresAuth: true,
        });
      } else if (err instanceof ApiClientError) {
        setError({
          message: err.message || "Could not load your search alerts.",
          requiresAuth: false,
        });
      } else {
        setError({
          message: "Could not connect to the RentMate API to load search alerts. Please retry.",
          requiresAuth: false,
        });
      }
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load();
    const handleAuthChange = () => {
      void load();
    };
    window.addEventListener(AUTH_SESSION_EVENT, handleAuthChange);
    window.addEventListener("storage", handleAuthChange);
    return () => {
      window.removeEventListener(AUTH_SESSION_EVENT, handleAuthChange);
      window.removeEventListener("storage", handleAuthChange);
    };
  }, []);

  async function handleParseWithAi(createImmediately = false) {
    const trimmed = aiPrompt.trim();
    if (trimmed.length < 3) return;
    setAiParsing(true);
    setBanner(null);

    try {
      const draft = await aiRequest<AlertDraftSuggestion>("/api/v1/ai/alerts/draft-from-text", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ prompt: trimmed }),
      });

      const nextForm = filtersToDraftState(
        draft.name,
        draft.filters,
        draft.customPrompt ?? trimmed,
        draft.notificationEnabled
      );
      setDraftForm(nextForm);
      setAiMeta({
        modelUsed: draft.modelUsed,
        fallbackUsed: draft.fallbackUsed,
        tags: draft.summaryTags ?? [],
      });
      setDraftOpen(true);

      if (createImmediately) {
        await submitNewAlert(nextForm);
      }
    } catch (err) {
      setBanner({
        tone: "error",
        text:
          err instanceof Error
            ? `Could not parse alert (${err.message}). You can switch to Manual Filters instead.`
            : "AI alert parser unavailable right now.",
      });
    } finally {
      setAiParsing(false);
    }
  }

  async function submitNewAlert(formToSave: DraftFormState) {
    const hasToken =
      Boolean(getStoredAccessToken()) ||
      (typeof window !== "undefined" && Boolean(window.localStorage.getItem("rentmate_refresh_token")));
    if (!hasToken) {
      setBanner({
        tone: "error",
        text: "Sign in first to activate this alert — your AI-parsed filters are ready below.",
      });
      return;
    }

    const alertName =
      formToSave.name.trim() ||
      [formToSave.q, formToSave.localities, formToSave.city].filter(Boolean).join(" • ") ||
      "Custom Rental Alert";
    if (alertName.length < 2) {
      setBanner({ tone: "error", text: "Please enter a short name for this alert." });
      return;
    }

    setSavingDraft(true);
    setBanner(null);
    try {
      await apiRequest<SavedSearch>("/api/v1/saved-searches", {
        method: "POST",
        body: JSON.stringify({
          name: alertName.slice(0, 120),
          customPrompt: formToSave.customPrompt.trim() || null,
          filters: draftStateToSearchFilter(formToSave),
          notificationEnabled: formToSave.notificationEnabled,
        }),
      });
      setBanner({
        tone: "success",
        text: `Alert "${alertName}" created! You'll get instant in-app and email alerts for matching posts.`,
      });
      setAiPrompt("");
      setDraftForm(EMPTY_DRAFT);
      setDraftOpen(false);
      setAiMeta(null);
      await load();
    } catch (err) {
      setBanner({
        tone: "error",
        text: err instanceof ApiClientError ? err.message : "Could not save search alert.",
      });
    } finally {
      setSavingDraft(false);
    }
  }

  async function toggleAlerts(s: SavedSearch) {
    await apiRequest(`/api/v1/saved-searches/${s.id}`, {
      method: "PATCH",
      body: JSON.stringify({ notificationEnabled: !s.notificationEnabled }),
    });
    await load();
  }

  async function previewMatches(id: string) {
    setPreviewLoadingId(id);
    try {
      const res = await apiRequest<SearchResults>(`/api/v1/saved-searches/${id}/test`, {
        method: "POST",
      });
      setPreviewResults((prev) => ({ ...prev, [id]: res }));
    } catch (err) {
      setBanner({
        tone: "error",
        text: err instanceof ApiClientError ? err.message : "Could not preview matches.",
      });
    } finally {
      setPreviewLoadingId(null);
    }
  }

  function startEdit(s: SavedSearch) {
    setEditingId(s.id);
    setEditForm(
      filtersToDraftState(s.name, s.filters, s.customPrompt ?? "", s.notificationEnabled)
    );
  }

  async function saveEdit(id: string) {
    if (editForm.name.trim().length < 2) {
      setBanner({ tone: "error", text: "Alert name must be at least 2 characters." });
      return;
    }
    setSavingEdit(true);
    setBanner(null);
    try {
      await apiRequest(`/api/v1/saved-searches/${id}`, {
        method: "PATCH",
        body: JSON.stringify({
          name: editForm.name.trim().slice(0, 120),
          customPrompt: editForm.customPrompt.trim() || null,
          filters: draftStateToSearchFilter(editForm),
          notificationEnabled: editForm.notificationEnabled,
        }),
      });
      setEditingId(null);
      setBanner({ tone: "success", text: "Search alert updated." });
      await load();
    } catch (err) {
      setBanner({
        tone: "error",
        text: err instanceof ApiClientError ? err.message : "Failed to update alert.",
      });
    } finally {
      setSavingEdit(false);
    }
  }

  async function remove(id: string) {
    await apiRequest(`/api/v1/saved-searches/${id}`, { method: "DELETE" });
    setPreviewResults((prev) => {
      const copy = { ...prev };
      delete copy[id];
      return copy;
    });
    await load();
  }

  function toggleFormAmenity(
    form: DraftFormState,
    setForm: (next: DraftFormState) => void,
    code: string
  ) {
    const exists = form.amenities.includes(code);
    setForm({
      ...form,
      amenities: exists
        ? form.amenities.filter((a) => a !== code)
        : [...form.amenities, code],
    });
  }

  const activeCount = items.filter((s) => s.notificationEnabled).length;
  const pausedCount = items.length - activeCount;

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-10">
        {/* Hero Header */}
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700">
              <span className="h-2 w-2 rounded-full bg-indigo-600" />
              Real-Time Match Alerts
            </span>
            <h1 className="mt-2 text-3xl font-bold text-slate-900">Search Alerts</h1>
            <p className="mt-1 max-w-2xl text-sm text-slate-600">
              Create custom alerts in your own words with AI or structured filters. We watch new posts
              across India and alert you instantly when a match appears.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2 text-xs font-semibold">
            <div className="flex items-center gap-3 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-slate-700 shadow-2xs">
              <span>
                <strong className="text-slate-900">{items.length}</strong> alerts
              </span>
              <span className="text-slate-300">|</span>
              <span className="text-emerald-700">
                <strong>{activeCount}</strong> live
              </span>
              <span className="text-slate-300">|</span>
              <span className="text-slate-500">
                <strong>{pausedCount}</strong> paused
              </span>
            </div>
            <Link
              href="/notifications"
              className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-slate-700 hover:bg-slate-50"
            >
              Inbox
            </Link>
            <Link
              href="/settings"
              className="rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-slate-700 hover:bg-slate-50"
            >
              Alert Channels
            </Link>
          </div>
        </div>

        {/* AI + Manual Alert Builder */}
        <section className="mt-7 overflow-hidden rounded-3xl border border-indigo-200/80 bg-gradient-to-br from-indigo-50/80 via-white to-violet-50/70 p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="text-lg font-bold text-slate-900">
                Create a Custom Search Alert
              </h2>
              <p className="text-xs text-slate-600">
                Write naturally — mention society names, flatmate preferences, budget, BHK, or amenities.
              </p>
            </div>
            <div className="inline-flex rounded-xl border border-indigo-200 bg-white p-1 text-xs font-semibold">
              <button
                type="button"
                onClick={() => setBuilderMode("AI")}
                className={`rounded-lg px-3 py-1.5 transition ${
                  builderMode === "AI"
                    ? "bg-indigo-600 text-white shadow-2xs"
                    : "text-slate-600 hover:text-slate-900"
                }`}
              >
                ✨ Create with AI
              </button>
              <button
                type="button"
                onClick={() => {
                  setBuilderMode("MANUAL");
                  setDraftOpen(true);
                }}
                className={`rounded-lg px-3 py-1.5 transition ${
                  builderMode === "MANUAL"
                    ? "bg-indigo-600 text-white shadow-2xs"
                    : "text-slate-600 hover:text-slate-900"
                }`}
              >
                🎛️ Manual Filters
              </button>
            </div>
          </div>

          {builderMode === "AI" && (
            <div className="mt-4">
              <textarea
                rows={3}
                aria-label="Describe your search alert in your own words"
                placeholder="e.g. Male replacement in Prestige High Fields Financial District Hyderabad under 25k furnished with gym and attached bath, available from Feb 2027"
                value={aiPrompt}
                onChange={(e) => setAiPrompt(e.target.value)}
                className="w-full rounded-2xl border border-indigo-200 bg-white px-4 py-3 text-sm text-slate-800 shadow-2xs outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200"
              />
              <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
                <div className="flex flex-wrap gap-1.5">
                  {ALERT_EXAMPLES.map((ex) => (
                    <button
                      key={ex.label}
                      type="button"
                      onClick={() => setAiPrompt(ex.prompt)}
                      className="rounded-full border border-indigo-200 bg-white px-3 py-1 text-[11px] font-medium text-indigo-700 transition hover:bg-indigo-50"
                    >
                      Try: {ex.label}
                    </button>
                  ))}
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={aiParsing || aiPrompt.trim().length < 3}
                    onClick={() => void handleParseWithAi(false)}
                    className="rounded-xl border border-indigo-300 bg-white px-4 py-2 text-xs font-semibold text-indigo-700 shadow-2xs transition hover:bg-indigo-50 disabled:opacity-50"
                  >
                    {aiParsing ? "Analyzing words..." : "✨ Understand & Preview"}
                  </button>
                  <button
                    type="button"
                    disabled={aiParsing || savingDraft || aiPrompt.trim().length < 3}
                    onClick={() => void handleParseWithAi(true)}
                    className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-indigo-700 disabled:opacity-50"
                  >
                    {aiParsing || savingDraft ? "Creating..." : "⚡ Create Alert with AI"}
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Review / Manual Structured Editor */}
          {(draftOpen || builderMode === "MANUAL") && (
            <div className="mt-5 rounded-2xl border border-indigo-200 bg-white p-5 shadow-xs">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
                <div>
                  <h3 className="text-sm font-bold text-slate-900">
                    {builderMode === "AI"
                      ? "Review & Fine-Tune Your AI Alert"
                      : "Configure Alert Filters"}
                  </h3>
                  {aiMeta && (
                    <p className="mt-0.5 text-[11px] text-slate-500">
                      Parsed via {aiMeta.fallbackUsed ? "Smart Parser" : aiMeta.modelUsed}
                    </p>
                  )}
                </div>
                {draftOpen && builderMode === "AI" && (
                  <button
                    type="button"
                    onClick={() => {
                      setDraftOpen(false);
                      setAiMeta(null);
                    }}
                    className="text-xs font-medium text-slate-500 hover:text-slate-800"
                  >
                    Hide Preview
                  </button>
                )}
              </div>

              {aiMeta && aiMeta.tags.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  {aiMeta.tags.map((tag) => (
                    <span
                      key={tag}
                      className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-[11px] font-medium text-indigo-800"
                    >
                      {tag}
                    </span>
                  ))}
                </div>
              )}

              <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                <div className="sm:col-span-2 lg:col-span-2">
                  <label className="block text-xs font-semibold text-slate-700">Alert Name *</label>
                  <input
                    type="text"
                    aria-label="Alert name"
                    placeholder="e.g. Prestige High Fields Replacement ≤ ₹25k"
                    value={draftForm.name}
                    onChange={(e) => setDraftForm({ ...draftForm, name: e.target.value })}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">
                    Max Rent (INR / mo)
                  </label>
                  <input
                    type="number"
                    min={0}
                    aria-label="Max rent INR"
                    placeholder="e.g. 25000"
                    value={draftForm.maxRentMajor}
                    onChange={(e) => setDraftForm({ ...draftForm, maxRentMajor: e.target.value })}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">City</label>
                  <div className="mt-1">
                    <LocationAutocomplete
                      value={draftForm.city}
                      onChange={(val) => setDraftForm({ ...draftForm, city: val })}
                      onSelect={(s) =>
                        setDraftForm({
                          ...draftForm,
                          city: s.cityName || s.name,
                          localities:
                            s.type === "LOCALITY" && !draftForm.localities
                              ? s.name
                              : draftForm.localities,
                        })
                      }
                      placeholder="e.g. Hyderabad, Bengaluru"
                    />
                  </div>
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">
                    Localities (comma-separated)
                  </label>
                  <input
                    type="text"
                    aria-label="Alert localities"
                    placeholder="e.g. Financial District, Gachibowli"
                    value={draftForm.localities}
                    onChange={(e) => setDraftForm({ ...draftForm, localities: e.target.value })}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">
                    Custom Words / Society / BHK
                  </label>
                  <input
                    type="text"
                    aria-label="Custom keywords"
                    placeholder="e.g. Prestige High Fields, male, 3.5BHK"
                    value={draftForm.q}
                    onChange={(e) => setDraftForm({ ...draftForm, q: e.target.value })}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">Listing Type</label>
                  <select
                    aria-label="Alert listing type"
                    value={draftForm.listingType}
                    onChange={(e) =>
                      setDraftForm({ ...draftForm, listingType: e.target.value as ListingType | "" })
                    }
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  >
                    <option value="">Any Type</option>
                    <option value="ENTIRE_PROPERTY">Entire Home</option>
                    <option value="PRIVATE_ROOM">Private Room</option>
                    <option value="SHARED_ROOM">Shared Room / PG</option>
                    <option value="REPLACEMENT">Replacement</option>
                    <option value="ROOMMATE_WANTED">Flatmate Wanted</option>
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">Furnishing</label>
                  <select
                    aria-label="Alert furnishing"
                    value={draftForm.furnishing}
                    onChange={(e) =>
                      setDraftForm({
                        ...draftForm,
                        furnishing: e.target.value as FurnishingStatus | "",
                      })
                    }
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  >
                    <option value="">Any Furnishing</option>
                    <option value="FURNISHED">Furnished</option>
                    <option value="SEMI_FURNISHED">Semi-Furnished</option>
                    <option value="UNFURNISHED">Unfurnished</option>
                  </select>
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-700">
                    Move-in Needed By
                  </label>
                  <input
                    type="date"
                    min={todayIso}
                    aria-label="Move-in date"
                    value={draftForm.availableFrom}
                    onChange={(e) => setDraftForm({ ...draftForm, availableFrom: e.target.value })}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-xs"
                  />
                </div>
              </div>

              <div className="mt-3">
                <span className="block text-xs font-semibold text-slate-700">Amenities</span>
                <div className="mt-1.5 flex flex-wrap gap-1.5">
                  {AMENITY_OPTIONS.map((code) => {
                    const active = draftForm.amenities.includes(code);
                    return (
                      <button
                        key={code}
                        type="button"
                        onClick={() => toggleFormAmenity(draftForm, setDraftForm, code)}
                        className={`rounded-full border px-2.5 py-1 text-[11px] font-medium transition ${
                          active
                            ? "border-indigo-500 bg-indigo-50 text-indigo-700"
                            : "border-slate-200 bg-slate-50 text-slate-600 hover:bg-slate-100"
                        }`}
                      >
                        {code.replace(/_/g, " ")}
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3">
                <label className="flex items-center gap-2 text-xs font-medium text-slate-700">
                  <input
                    type="checkbox"
                    checked={draftForm.notificationEnabled}
                    onChange={(e) =>
                      setDraftForm({ ...draftForm, notificationEnabled: e.target.checked })
                    }
                    className="rounded border-slate-300"
                  />
                  Enable instant in-app &amp; email notifications
                </label>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={savingDraft}
                    onClick={() => void submitNewAlert(draftForm)}
                    className="rounded-xl bg-emerald-600 px-4 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-emerald-700 disabled:opacity-50"
                  >
                    {savingDraft ? "Saving Alert..." : "✓ Save Search Alert"}
                  </button>
                </div>
              </div>
            </div>
          )}
        </section>

        {banner && (
          <div
            className={`mt-5 rounded-2xl border px-4 py-3 text-sm ${
              banner.tone === "success"
                ? "border-emerald-200 bg-emerald-50 text-emerald-900"
                : "border-amber-200 bg-amber-50 text-amber-900"
            }`}
          >
            {banner.text}
          </div>
        )}

        {error && (
          <div className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-amber-200 bg-amber-50 p-5 text-sm text-amber-900">
            <div>
              {error.message}{" "}
              {error.requiresAuth && (
                <Link href="/auth/login" className="font-semibold underline">
                  Sign in
                </Link>
              )}
            </div>
            {!error.requiresAuth && (
              <button
                type="button"
                onClick={() => void load()}
                className="rounded-xl border border-amber-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-amber-900 hover:bg-amber-100"
              >
                Retry
              </button>
            )}
          </div>
        )}

        {/* Saved Alerts List */}
        <section className="mt-7 space-y-4">
          {!loading && !error && items.length === 0 && (
            <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-10 text-center">
              <h2 className="text-base font-bold text-slate-900">No search alerts yet</h2>
              <p className="mt-1 text-sm text-slate-500">
                Type what you&apos;re looking for above — like a society name, budget, or flatmate
                preference — and click <strong>Create Alert with AI</strong>.
              </p>
            </div>
          )}

          {items.map((s) => {
            const badges = buildFilterBadges(s.filters);
            const preview = previewResults[s.id];
            const isEditing = editingId === s.id;

            return (
              <article
                key={s.id}
                className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs transition hover:border-indigo-200"
              >
                <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                  <div className="space-y-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <span
                        className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                          s.notificationEnabled
                            ? "bg-emerald-50 text-emerald-700"
                            : "bg-slate-100 text-slate-600"
                        }`}
                      >
                        <span
                          className={`h-1.5 w-1.5 rounded-full ${
                            s.notificationEnabled ? "bg-emerald-500" : "bg-slate-400"
                          }`}
                        />
                        {s.notificationEnabled ? "Live Alerts On" : "Paused"}
                      </span>
                      <h2 className="text-base font-bold text-slate-900">{s.name}</h2>
                    </div>

                    {s.customPrompt && (
                      <p className="text-xs italic text-slate-500">
                        Your words: &ldquo;{s.customPrompt}&rdquo;
                      </p>
                    )}

                    {badges.length > 0 && (
                      <div className="flex flex-wrap gap-1.5">
                        {badges.map((b) => (
                          <span
                            key={b}
                            className="rounded-full border border-slate-200 bg-slate-50 px-2.5 py-0.5 text-[11px] font-medium text-slate-700"
                          >
                            {b}
                          </span>
                        ))}
                      </div>
                    )}

                    <p className="text-[11px] text-slate-400">
                      {s.lastMatchedAt
                        ? `Last matched ${new Date(s.lastMatchedAt).toLocaleString("en-IN")}`
                        : "Waiting for next matching listing"}
                      {preview && ` • ${preview.totalMatching} active match(es) right now`}
                    </p>
                  </div>

                  <div className="flex flex-wrap gap-2 text-xs font-semibold">
                    <button
                      type="button"
                      disabled={previewLoadingId === s.id}
                      onClick={() => void previewMatches(s.id)}
                      className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                    >
                      {previewLoadingId === s.id ? "Checking..." : "Preview Matches"}
                    </button>
                    <button
                      type="button"
                      onClick={() => (isEditing ? setEditingId(null) : startEdit(s))}
                      className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-slate-700 hover:bg-slate-50"
                    >
                      {isEditing ? "Cancel" : "Edit"}
                    </button>
                    <button
                      type="button"
                      onClick={() => void toggleAlerts(s)}
                      className="rounded-xl border border-indigo-200 bg-indigo-50 px-3 py-1.5 text-indigo-700 hover:bg-indigo-100"
                    >
                      {s.notificationEnabled ? "Pause" : "Resume"}
                    </button>
                    <button
                      type="button"
                      onClick={() => void remove(s.id)}
                      className="rounded-xl border border-red-200 px-3 py-1.5 text-red-600 hover:bg-red-50"
                    >
                      Delete
                    </button>
                  </div>
                </div>

                {/* Inline Edit Panel */}
                {isEditing && (
                  <div className="mt-4 rounded-xl border border-indigo-100 bg-slate-50 p-4">
                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">
                          Alert Name
                        </label>
                        <input
                          type="text"
                          value={editForm.name}
                          onChange={(e) => setEditForm({ ...editForm, name: e.target.value })}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">City</label>
                        <input
                          type="text"
                          value={editForm.city}
                          onChange={(e) => setEditForm({ ...editForm, city: e.target.value })}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">
                          Localities
                        </label>
                        <input
                          type="text"
                          value={editForm.localities}
                          onChange={(e) => setEditForm({ ...editForm, localities: e.target.value })}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">
                          Custom Keywords
                        </label>
                        <input
                          type="text"
                          value={editForm.q}
                          onChange={(e) => setEditForm({ ...editForm, q: e.target.value })}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">
                          Max Rent (INR)
                        </label>
                        <input
                          type="number"
                          min={0}
                          value={editForm.maxRentMajor}
                          onChange={(e) =>
                            setEditForm({ ...editForm, maxRentMajor: e.target.value })
                          }
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        />
                      </div>
                      <div>
                        <label className="block text-xs font-semibold text-slate-700">
                          Listing Type
                        </label>
                        <select
                          value={editForm.listingType}
                          onChange={(e) =>
                            setEditForm({
                              ...editForm,
                              listingType: e.target.value as ListingType | "",
                            })
                          }
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                        >
                          <option value="">Any Type</option>
                          <option value="ENTIRE_PROPERTY">Entire Home</option>
                          <option value="PRIVATE_ROOM">Private Room</option>
                          <option value="SHARED_ROOM">Shared Room / PG</option>
                          <option value="REPLACEMENT">Replacement</option>
                          <option value="ROOMMATE_WANTED">Flatmate Wanted</option>
                        </select>
                      </div>
                    </div>
                    <div className="mt-3 flex justify-end gap-2">
                      <button
                        type="button"
                        disabled={savingEdit}
                        onClick={() => void saveEdit(s.id)}
                        className="rounded-xl bg-indigo-600 px-4 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                      >
                        {savingEdit ? "Saving..." : "Save Changes"}
                      </button>
                    </div>
                  </div>
                )}

                {/* Inline Match Preview Drawer */}
                {preview && (
                  <div className="mt-4 border-t border-slate-100 pt-4">
                    <div className="flex items-center justify-between">
                      <h3 className="text-xs font-bold uppercase tracking-wide text-slate-500">
                        Current Matching Listings ({preview.totalMatching})
                      </h3>
                      <Link
                        href={buildExploreHref(s.filters)}
                        className="text-xs font-semibold text-indigo-600 hover:underline"
                      >
                        Open all in Explore →
                      </Link>
                    </div>
                    {preview.items.length === 0 ? (
                      <p className="mt-2 text-xs text-slate-500">
                        No active listings match right now — we&apos;ll notify you as soon as one is
                        posted.
                      </p>
                    ) : (
                      <div className="mt-3 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                        {preview.items.slice(0, 3).map((item) => (
                          <ListingCard key={item.id} listing={item} />
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </article>
            );
          })}
        </section>
      </main>
    </div>
  );
}
