"use client";

import Link from "next/link";
import { FormEvent, useEffect, useRef, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { ChatMarkdown } from "@/components/ChatMarkdown";
import { VoiceSearchButton } from "@/components/VoiceSearchButton";
import { aiRequest, formatMoneyMinor, getStoredUser } from "@/lib/api";
import { useFavorites } from "@/lib/useFavorites";
import type { ListingSummary } from "@/lib/types";

interface AiFilters {
  countryCode?: string;
  city?: string | null;
  localities?: string[];
  postalCode?: string | null;
  listingTypes?: string[];
  currency?: string | null;
  minRentMinor?: number | null;
  maxRentMinor?: number | null;
  furnishing?: string[];
  amenities?: string[];
  brokerageType?: string | null;
}

interface AiTurn {
  conversationId: string;
  message: string;
  appliedFilters: AiFilters;
  clarificationRequired?: string | null;
  listings: ListingSummary[];
  totalMatching: number;
  toolUsed: string;
  fallbackUsed: boolean;
}

interface ConversationSummary {
  id: string;
  title: string;
  updatedAt: string;
}

interface ChatEntry {
  id: string;
  role: "user" | "assistant";
  content: string;
  listings?: ListingSummary[];
  filters?: AiFilters;
  feedback?: "helpful" | "not_relevant";
}

const SAMPLE_PROMPTS = [
  "Private room in Koramangala Bengaluru under 18k furnished",
  "Gachibowli me 2bhk chahiye 25k ke andar no brokerage",
  "Replacement tenant in Hinjewadi Pune around 12k",
];

const QUICK_REFINEMENTS = [
  "Under 15k",
  "No brokerage",
  "Make it furnished",
  "Show private rooms",
  "Reset filters",
];

export function AiChatWorkspace({ initialConversationId }: { initialConversationId?: string }) {
  const [signedIn, setSignedIn] = useState(false);
  const [conversations, setConversations] = useState<ConversationSummary[]>([]);
  const [activeConvId, setActiveConvId] = useState<string | null>(initialConversationId ?? null);
  const [entries, setEntries] = useState<ChatEntry[]>([]);
  const [activeFilters, setActiveFilters] = useState<AiFilters | null>(null);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const { savedIds, toggleFavorite: saveListing, feedback: saveToast } = useFavorites();
  const [explanations, setExplanations] = useState<Record<string, string[]>>({});
  const [explainingId, setExplainingId] = useState<string | null>(null);
  const endRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const user = getStoredUser();
    setSignedIn(Boolean(user));
    if (user) {
      loadConversations();
    }
    if (typeof window !== "undefined") {
      const q = new URLSearchParams(window.location.search).get("q");
      if (q) {
        setInput(q);
      }
    }
  }, []);

  useEffect(() => {
    if (!initialConversationId || !signedIn) return;
    loadConversationDetail(initialConversationId);
  }, [initialConversationId, signedIn]);

  useEffect(() => {
    if (typeof endRef.current?.scrollIntoView === "function") {
      endRef.current.scrollIntoView({ behavior: "smooth" });
    }
  }, [entries, sending]);

  async function loadConversations() {
    try {
      const list = await aiRequest<ConversationSummary[]>("/api/v1/ai/conversations");
      setConversations(list);
    } catch {
      setConversations([]);
    }
  }

  async function loadConversationDetail(convId: string) {
    try {
      const detail = await aiRequest<{
        id: string;
        searchState?: { normalizedFilters?: AiFilters };
        messages: {
          id: string;
          role: "user" | "assistant";
          content: string;
          listings?: ListingSummary[];
        }[];
      }>(`/api/v1/ai/conversations/${convId}`);
      setActiveConvId(detail.id);
      setActiveFilters(detail.searchState?.normalizedFilters ?? null);
      setEntries(
        detail.messages.map((m) => ({
          id: m.id,
          role: m.role,
          content: m.content,
          listings: m.listings,
        }))
      );
    } catch {
      setError("Could not load conversation.");
    }
  }

  async function startNewConversation() {
    setActiveConvId(null);
    setEntries([]);
    setActiveFilters(null);
    setExplanations({});
    setError(null);
  }

  async function deleteConversation(id: string) {
    await aiRequest(`/api/v1/ai/conversations/${id}`, { method: "DELETE" });
    if (activeConvId === id) {
      startNewConversation();
    }
    await loadConversations();
  }

  async function submitPrompt(rawText: string) {
    const text = rawText.trim();
    if (!text || sending) return;

    setInput("");
    setError(null);
    setSending(true);
    const userEntry: ChatEntry = { id: `u-${Date.now()}`, role: "user", content: text };
    setEntries((prev) => [...prev, userEntry]);

    try {
      let turn: AiTurn;
      if (signedIn) {
        let convId = activeConvId;
        if (!convId) {
          const created = await aiRequest<{ id: string }>("/api/v1/ai/conversations", {
            method: "POST",
            body: JSON.stringify({ title: text.slice(0, 80), locale: "en-IN" }),
          });
          convId = created.id;
          setActiveConvId(convId);
        }
        turn = await aiRequest<AiTurn>(`/api/v1/ai/conversations/${convId}/messages`, {
          method: "POST",
          body: JSON.stringify({ message: text }),
        });
        await loadConversations();
      } else {
        turn = await aiRequest<AiTurn>("/api/v1/ai/search/preview", {
          method: "POST",
          auth: false,
          body: JSON.stringify({ query: text, previousFilters: activeFilters }),
        });
      }

      setActiveFilters(turn.appliedFilters);
      setEntries((prev) => [
        ...prev,
        {
          id: `a-${Date.now()}`,
          role: "assistant",
          content: turn.message,
          listings: turn.listings,
          filters: turn.appliedFilters,
        },
      ]);
    } catch {
      setError("AI search service is unreachable right now. Use standard search filters instead.");
    } finally {
      setSending(false);
    }
  }

  async function sendMessage(e: FormEvent) {
    e.preventDefault();
    await submitPrompt(input);
  }

  async function explainListing(id: string) {
    setExplainingId(id);
    try {
      const res = await aiRequest<{ reasons?: string[]; summary?: string }>(
        `/api/v1/ai/matches/${id}/explain`,
        {
          method: "POST",
          auth: Boolean(signedIn),
          body: JSON.stringify({ filters: activeFilters }),
        }
      );
      const list = res.reasons?.length
        ? res.reasons
        : res.summary
          ? [res.summary]
          : ["Matches your current city and rental criteria."];
      setExplanations((prev) => ({ ...prev, [id]: list }));
    } catch {
      setExplanations((prev) => ({
        ...prev,
        [id]: ["Matches active search filters for location and budget."],
      }));
    } finally {
      setExplainingId(null);
    }
  }

  function renderFilterChips(f: AiFilters | null) {
    if (!f) return null;
    const chips: string[] = [];
    if (f.city) chips.push(`City: ${f.city}`);
    if (f.localities?.length) chips.push(`Locality: ${f.localities.join(", ")}`);
    if (f.postalCode) chips.push(`PIN: ${f.postalCode}`);
    if (f.maxRentMinor) chips.push(`Max ₹${Math.round(f.maxRentMinor / 100).toLocaleString("en-IN")}`);
    if (f.listingTypes?.length) chips.push(f.listingTypes.join(", ").replaceAll("_", " "));
    if (f.furnishing?.length) chips.push(f.furnishing.join(", ").replaceAll("_", " "));
    if (f.brokerageType) chips.push(f.brokerageType.replaceAll("_", " "));
    if (f.amenities?.length) chips.push(`Amenities: ${f.amenities.join(", ")}`);
    if (chips.length === 0) return null;

    return (
      <div className="flex flex-wrap items-center gap-2 border-b border-slate-100 bg-slate-50/70 px-5 py-3">
        <span className="text-xs font-semibold text-slate-500">Active filters:</span>
        {chips.map((c) => (
          <span
            key={c}
            className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-medium text-indigo-700 ring-1 ring-indigo-100"
          >
            {c}
          </span>
        ))}
        <Link
          href={`/search?city=${encodeURIComponent(f.city ?? "")}`}
          className="ml-auto text-xs font-semibold text-indigo-600 hover:underline"
        >
          Open in Explore →
        </Link>
      </div>
    );
  }

  return (
    <div className="mx-auto grid max-w-6xl gap-4 px-4 py-6 sm:gap-6 sm:px-6 sm:py-8 md:grid-cols-4">
      <aside className="max-h-56 overflow-y-auto rounded-2xl border border-slate-200 bg-white p-4 shadow-sm md:col-span-1 md:max-h-none md:overflow-visible">
        <ClientOnly>
          <button
            type="button"
            onClick={startNewConversation}
            className="w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700"
          >
            + New AI Search
          </button>
        </ClientOnly>
        {!signedIn ? (
          <div className="mt-4 rounded-xl bg-slate-50 p-3 text-xs text-slate-600">
            <Link href="/auth/login" className="font-semibold text-indigo-600 underline">
              Sign in
            </Link>{" "}
            to save conversation history &amp; multi-device preferences.
          </div>
        ) : (
          <ul className="mt-4 space-y-1.5">
            {conversations.map((c) => (
              <li
                key={c.id}
                className={`flex items-center justify-between rounded-xl px-3 py-2 text-xs transition ${
                  activeConvId === c.id
                    ? "bg-indigo-50 font-semibold text-indigo-700"
                    : "text-slate-700 hover:bg-slate-50"
                }`}
              >
                <button
                  type="button"
                  onClick={() => loadConversationDetail(c.id)}
                  className="flex-1 truncate text-left"
                >
                  {c.title}
                </button>
                <button
                  type="button"
                  onClick={() => deleteConversation(c.id)}
                  aria-label="Delete conversation"
                  className="ml-2 text-slate-400 hover:text-red-600"
                >
                  ×
                </button>
              </li>
            ))}
          </ul>
        )}
      </aside>

      <section className="flex min-h-[460px] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm sm:min-h-[580px] md:col-span-3">
        {renderFilterChips(activeFilters)}

        <div className="flex-1 space-y-5 overflow-y-auto p-5">
          {entries.length === 0 && (
            <div className="py-10 text-center">
              <span className="inline-block rounded-full bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700">
                ✨ Conversational Rental Copilot
              </span>
              <h1 className="mt-3 text-2xl font-bold text-slate-900">Ask RentMate AI</h1>
              <p className="mx-auto mt-2 max-w-lg text-sm text-slate-600">
                Describe what you need in English or Hinglish. Click any sample below to run an instant live search.
              </p>
              <ClientOnly>
                <div className="mt-6 flex flex-wrap justify-center gap-2 text-xs">
                  {SAMPLE_PROMPTS.map((sample) => (
                    <button
                      key={sample}
                      type="button"
                      onClick={() => submitPrompt(sample)}
                      className="rounded-full border border-indigo-200 bg-indigo-50/50 px-3.5 py-2 font-medium text-indigo-800 transition hover:bg-indigo-100"
                    >
                      {sample}
                    </button>
                  ))}
                </div>
              </ClientOnly>
            </div>
          )}

          {entries.map((entry) => (
            <div
              key={entry.id}
              className={`animate-fade-in-up flex flex-col ${entry.role === "user" ? "items-end" : "items-start"}`}
            >
              <div
                className={`max-w-full break-words rounded-2xl px-4 py-3 text-sm leading-relaxed sm:max-w-2xl ${
                  entry.role === "user"
                    ? "whitespace-pre-line bg-indigo-600 text-white shadow-xs"
                    : "border border-slate-200 bg-slate-50 text-slate-800"
                }`}
              >
                {entry.role === "assistant" ? (
                  <ChatMarkdown content={entry.content} />
                ) : (
                  entry.content
                )}
              </div>

              {entry.listings && entry.listings.length > 0 && (
                <div className="mt-3 grid w-full gap-3 sm:grid-cols-2">
                  {entry.listings.map((item) => {
                    const isSaved = Boolean(savedIds[item.id]);
                    const reasons = explanations[item.id];
                    return (
                      <div
                        key={item.id}
                        className="flex flex-col rounded-xl border border-slate-200 bg-white p-3.5 shadow-xs transition hover:border-indigo-200 hover:shadow-sm"
                      >
                        <div className="flex items-center justify-between text-[11px]">
                          <span className="font-semibold text-indigo-600">
                            {item.listingType.replace("_", " ")}
                          </span>
                          <button
                            type="button"
                            onClick={() => explainListing(item.id)}
                            disabled={explainingId === item.id}
                            className="font-medium text-slate-500 hover:text-indigo-600"
                          >
                            {explainingId === item.id ? "Explaining..." : "Why this matches?"}
                          </button>
                        </div>
                        <Link
                          href={`/listings/${item.id}`}
                          className="mt-1 block truncate text-sm font-semibold text-slate-900 hover:text-indigo-600"
                        >
                          {item.title}
                        </Link>
                        <p className="text-xs text-slate-500">
                          {[item.localityName, item.cityName].filter(Boolean).join(", ")}
                        </p>
                        {reasons && (
                          <ul className="mt-2 space-y-0.5 rounded-lg bg-emerald-50 p-2 text-[11px] text-emerald-800">
                            {reasons.slice(0, 3).map((r) => (
                              <li key={r}>✓ {r}</li>
                            ))}
                          </ul>
                        )}
                        <div className="mt-auto flex items-center justify-between pt-3">
                          <span className="text-sm font-bold text-slate-900">
                            {formatMoneyMinor(item.rentMinor, item.currency)}
                          </span>
                          <div className="flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => saveListing(item.id)}
                              className={`rounded-lg border px-2.5 py-1 text-xs font-medium transition ${
                                isSaved
                                  ? "border-rose-200 bg-rose-50 text-rose-700"
                                  : "border-slate-200 text-slate-700 hover:bg-slate-50"
                              }`}
                            >
                              {isSaved ? "♥ Saved" : "♡ Save"}
                            </button>
                            <Link
                              href={`/listings/${item.id}`}
                              className="rounded-lg bg-indigo-50 px-2.5 py-1 text-xs font-semibold text-indigo-700 hover:bg-indigo-100"
                            >
                              Open Post →
                            </Link>
                            {item.sourceAttribution?.sourceUrl && (
                              <a
                                href={item.sourceAttribution.sourceUrl}
                                target="_blank"
                                rel="noopener noreferrer"
                                className="rounded-lg border border-slate-200 px-2 py-1 text-xs font-medium text-slate-600 hover:bg-slate-50"
                              >
                                Source ↗
                              </a>
                            )}
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {entry.role === "assistant" && (
                <div className="mt-1.5 flex gap-2 text-[11px] text-slate-400">
                  <button
                    type="button"
                    onClick={() =>
                      setEntries((prev) =>
                        prev.map((x) => (x.id === entry.id ? { ...x, feedback: "helpful" } : x))
                      )
                    }
                    className={entry.feedback === "helpful" ? "font-semibold text-emerald-600" : "hover:text-slate-600"}
                  >
                    Helpful
                  </button>
                  <span>•</span>
                  <button
                    type="button"
                    onClick={() =>
                      setEntries((prev) =>
                        prev.map((x) => (x.id === entry.id ? { ...x, feedback: "not_relevant" } : x))
                      )
                    }
                    className={entry.feedback === "not_relevant" ? "font-semibold text-red-600" : "hover:text-slate-600"}
                  >
                    Not relevant
                  </button>
                </div>
              )}
            </div>
          ))}

          {sending && (
            <div className="inline-flex items-center gap-2 rounded-2xl border border-indigo-100 bg-indigo-50/70 px-4 py-2.5 text-xs font-medium text-indigo-700">
              <span className="h-2 w-2 animate-ping rounded-full bg-indigo-600" />
              Extracting requirements and searching active inventory...
            </div>
          )}
          {saveToast && (
            <div className="rounded-xl bg-indigo-50 px-4 py-2 text-xs text-indigo-800">
              {saveToast}{" "}
              <Link href="/saved" className="font-semibold underline">
                View Saved Posts →
              </Link>
            </div>
          )}
          {error && (
            <div className="rounded-xl bg-amber-50 px-4 py-2 text-xs text-amber-800">
              {error}{" "}
              <Link href="/search" className="font-semibold underline">
                Open Explore Search
              </Link>
            </div>
          )}
          <div ref={endRef} />
        </div>

        <ClientOnly>
          {entries.length > 0 && (
            <div className="flex flex-wrap gap-1.5 border-t border-slate-100 bg-slate-50/60 px-4 py-2.5">
              {QUICK_REFINEMENTS.map((chip) => (
                <button
                  key={chip}
                  type="button"
                  disabled={sending}
                  onClick={() => submitPrompt(chip)}
                  className="rounded-full border border-slate-200 bg-white px-3 py-1 text-[11px] font-medium text-slate-700 transition hover:border-indigo-300 hover:text-indigo-700 disabled:opacity-50"
                >
                  + {chip}
                </button>
              ))}
            </div>
          )}

          <form onSubmit={sendMessage} className="flex gap-2 border-t border-slate-200 p-3 sm:gap-3 sm:p-4">
            <input
              type="text"
              value={input}
              onChange={(e) => setInput(e.target.value)}
              placeholder="Ask for a flat, private room, or flatmate across India..."
              aria-label="AI search message"
              className="min-w-0 flex-1 rounded-xl border border-slate-300 px-3.5 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200 sm:px-4"
            />
            <VoiceSearchButton
              disabled={sending}
              onTranscript={(spoken) => {
                setInput(spoken);
                void submitPrompt(spoken);
              }}
            />
            <button
              type="submit"
              disabled={sending || !input.trim()}
              className="shrink-0 rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white shadow-xs transition hover:bg-indigo-700 disabled:opacity-50 sm:px-5"
            >
              Send
            </button>
          </form>
        </ClientOnly>
      </section>
    </div>
  );
}
