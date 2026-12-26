"use client";

import Link from "next/link";
import { FormEvent, useCallback, useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest, getStoredUser } from "@/lib/api";
import type { ListingChatThread } from "@/lib/types";

interface InquiryItem {
  id: string;
  listingId: string;
  listingTitle: string;
  senderDisplayName: string;
  message: string;
  status: string;
  createdAt: string;
}

export default function InquiriesPage() {
  const [tab, setTab] = useState<"CHATS" | "INQUIRIES">("CHATS");
  const [chats, setChats] = useState<ListingChatThread[]>([]);
  const [selectedThreadId, setSelectedThreadId] = useState<string | null>(null);
  const [replyText, setReplyText] = useState("");
  const [sending, setSending] = useState(false);

  const [sent, setSent] = useState<InquiryItem[]>([]);
  const [received, setReceived] = useState<InquiryItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [currentUserId, setCurrentUserId] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    try {
      const [chatList, inqRes] = await Promise.all([
        apiRequest<ListingChatThread[]>("/api/v1/users/me/chats"),
        apiRequest<{ sent: InquiryItem[]; received: InquiryItem[] }>("/api/v1/users/me/inquiries"),
      ]);
      const safeChats = Array.isArray(chatList) ? chatList : [];
      setChats(safeChats);
      setSent(Array.isArray(inqRes?.sent) ? inqRes.sent : []);
      setReceived(Array.isArray(inqRes?.received) ? inqRes.received : []);
      setSelectedThreadId((prev) => prev ?? (safeChats[0]?.threadId ?? null));
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Sign in to view messages and inquiries."
      );
    }
  }, []);

  useEffect(() => {
    setCurrentUserId(getStoredUser()?.id ?? null);
    void loadAll();
  }, [loadAll]);

  useEffect(() => {
    if (error || tab !== "CHATS") return;
    const timer = window.setInterval(() => {
      void loadAll();
    }, 5000);
    return () => window.clearInterval(timer);
  }, [error, tab, loadAll]);

  const activeThread = chats.find((c) => c.threadId === selectedThreadId) ?? chats[0] ?? null;

  async function openThread(thread: ListingChatThread) {
    setSelectedThreadId(thread.threadId);
    try {
      const refreshed = await apiRequest<ListingChatThread>(
        `/api/v1/listings/${thread.listingId}/chat?seekerUserId=${encodeURIComponent(thread.seekerUserId)}`
      );
      setChats((prev) => prev.map((c) => (c.threadId === refreshed.threadId ? refreshed : c)));
    } catch {
      // ignore
    }
  }

  async function handleSendReply(e: FormEvent) {
    e.preventDefault();
    if (!activeThread || !replyText.trim()) return;
    setSending(true);
    setError(null);
    try {
      const updated = await apiRequest<ListingChatThread>(
        `/api/v1/listings/${activeThread.listingId}/chat`,
        {
          method: "POST",
          body: JSON.stringify({
            message: replyText.trim(),
            seekerUserId: activeThread.seekerUserId,
          }),
        }
      );
      setReplyText("");
      setChats((prev) =>
        prev.map((c) => (c.threadId === updated.threadId ? updated : c))
      );
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Could not send message.");
    } finally {
      setSending(false);
    }
  }

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-10">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold text-slate-900">Messages &amp; Inquiries</h1>
            <p className="text-xs text-slate-500">
              Chat back-and-forth with property owners and interested seekers.
            </p>
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => setTab("CHATS")}
              className={`rounded-xl px-3.5 py-2 text-xs font-semibold ${
                tab === "CHATS"
                  ? "bg-slate-900 text-white"
                  : "border border-slate-200 bg-white text-slate-700"
              }`}
            >
              💬 Owner &amp; Seeker Chats ({chats.length})
            </button>
            <button
              type="button"
              onClick={() => setTab("INQUIRIES")}
              className={`rounded-xl px-3.5 py-2 text-xs font-semibold ${
                tab === "INQUIRIES"
                  ? "bg-slate-900 text-white"
                  : "border border-slate-200 bg-white text-slate-700"
              }`}
            >
              📩 Inquiries History ({received.length + sent.length})
            </button>
          </div>
        </div>

        {error && (
          <div className="mt-4 rounded-xl bg-amber-50 p-4 text-sm text-amber-800">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}

        {tab === "CHATS" ? (
          <div className="mt-6 grid gap-5 md:grid-cols-12">
            <aside className="max-h-72 overflow-y-auto rounded-2xl border border-slate-200 bg-white p-3 md:col-span-4 md:max-h-[560px]">
              {chats.length === 0 ? (
                <p className="p-4 text-center text-xs text-slate-500">
                  No chats yet. Open any listing and click{" "}
                  <strong>Chat with Owner</strong> to start messaging.
                </p>
              ) : (
                <div className="space-y-2">
                  {chats.map((thread) => {
                    const isOwnerThread = thread.ownerUserId === currentUserId;
                    const partnerName = isOwnerThread
                      ? thread.seekerDisplayName
                      : thread.ownerDisplayName;
                    const selected = activeThread?.threadId === thread.threadId;
                    return (
                      <button
                        key={thread.threadId}
                        type="button"
                        onClick={() => void openThread(thread)}
                        className={`w-full rounded-xl p-3 text-left transition ${
                          selected
                            ? "bg-indigo-50 ring-1 ring-indigo-300"
                            : "bg-slate-50 hover:bg-slate-100"
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="truncate text-xs font-bold text-slate-900">
                            {partnerName}
                          </span>
                          <span className="rounded-full bg-white px-2 py-0.5 text-[10px] font-semibold text-slate-600">
                            {isOwnerThread ? "Seeker" : "Owner"}
                          </span>
                        </div>
                        <p className="mt-0.5 truncate text-xs font-medium text-indigo-700">
                          {thread.listingTitle}
                        </p>
                        {thread.lastMessagePreview && (
                          <p className="mt-1 truncate text-[11px] text-slate-500">
                            {thread.lastMessagePreview}
                          </p>
                        )}
                      </button>
                    );
                  })}
                </div>
              )}
            </aside>

            <section className="flex min-h-[420px] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white md:col-span-8 md:min-h-[560px]">
              {!activeThread ? (
                <div className="flex flex-1 items-center justify-center p-8 text-center text-sm text-slate-500">
                  Select a conversation to view and reply to messages.
                </div>
              ) : (
                <>
                  <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 px-5 py-3.5">
                    <div className="min-w-0">
                      <p className="truncate text-sm font-bold text-slate-900">
                        {activeThread.ownerUserId === currentUserId
                          ? `Chat with Seeker: ${activeThread.seekerDisplayName}`
                          : `Chat with Owner: ${activeThread.ownerDisplayName}`}
                      </p>
                      <Link
                        href={`/listings/${activeThread.listingId}`}
                        className="truncate text-xs font-semibold text-indigo-600 hover:underline"
                      >
                        {activeThread.listingTitle} →
                      </Link>
                    </div>
                  </div>

                  <div className="flex-1 space-y-3 overflow-y-auto bg-slate-50/60 p-4">
                    {activeThread.messages.map((m) => {
                      const mine = m.senderUserId === currentUserId;
                      return (
                        <div
                          key={m.id}
                          className={`flex flex-col ${mine ? "items-end" : "items-start"}`}
                        >
                          <div
                            className={`max-w-[85%] break-words rounded-2xl px-3.5 py-2 text-sm sm:max-w-md ${
                              mine
                                ? "bg-indigo-600 text-white"
                                : "border border-slate-200 bg-white text-slate-800"
                            }`}
                          >
                            {m.body}
                          </div>
                          <span className="mt-1 text-[10px] text-slate-400">
                            {mine ? "You" : m.senderDisplayName} ·{" "}
                            {new Date(m.createdAt).toLocaleString()}
                          </span>
                        </div>
                      );
                    })}
                  </div>

                  <form
                    onSubmit={handleSendReply}
                    className="flex gap-2 border-t border-slate-200 bg-white p-3.5"
                  >
                    <input
                      type="text"
                      required
                      placeholder="Write a reply..."
                      value={replyText}
                      onChange={(e) => setReplyText(e.target.value)}
                      className="min-w-0 flex-1 rounded-xl border border-slate-300 px-3.5 py-2 text-sm outline-none focus:border-indigo-500"
                    />
                    <button
                      type="submit"
                      disabled={sending || !replyText.trim()}
                      className="shrink-0 rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                    >
                      {sending ? "Sending..." : "Send"}
                    </button>
                  </form>
                </>
              )}
            </section>
          </div>
        ) : (
          <div className="mt-6 grid gap-6 md:grid-cols-2">
            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h2 className="text-lg font-semibold text-slate-900">Received ({received.length})</h2>
              <div className="mt-4 space-y-3">
                {received.map((inq) => (
                  <div key={inq.id} className="rounded-xl border border-slate-100 bg-slate-50 p-3 text-sm">
                    <Link
                      href={`/listings/${inq.listingId}`}
                      className="font-semibold text-indigo-600 hover:underline"
                    >
                      {inq.listingTitle}
                    </Link>
                    <p className="mt-1 text-xs text-slate-500">From: {inq.senderDisplayName}</p>
                    <p className="mt-2 text-slate-800">{inq.message}</p>
                  </div>
                ))}
                {received.length === 0 && <p className="text-xs text-slate-500">No inquiries received.</p>}
              </div>
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-5">
              <h2 className="text-lg font-semibold text-slate-900">Sent ({sent.length})</h2>
              <div className="mt-4 space-y-3">
                {sent.map((inq) => (
                  <div key={inq.id} className="rounded-xl border border-slate-100 bg-slate-50 p-3 text-sm">
                    <Link
                      href={`/listings/${inq.listingId}`}
                      className="font-semibold text-indigo-600 hover:underline"
                    >
                      {inq.listingTitle}
                    </Link>
                    <p className="mt-2 text-slate-800">{inq.message}</p>
                  </div>
                ))}
                {sent.length === 0 && <p className="text-xs text-slate-500">No inquiries sent.</p>}
              </div>
            </section>
          </div>
        )}
      </main>
    </div>
  );
}
