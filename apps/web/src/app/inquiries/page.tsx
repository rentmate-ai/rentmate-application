"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";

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
  const [sent, setSent] = useState<InquiryItem[]>([]);
  const [received, setReceived] = useState<InquiryItem[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    apiRequest<{ sent: InquiryItem[]; received: InquiryItem[] }>("/api/v1/users/me/inquiries")
      .then((res) => {
        setSent(res.sent);
        setReceived(res.received);
      })
      .catch((err) =>
        setError(err instanceof ApiClientError ? err.message : "Sign in to view inquiries.")
      );
  }, []);

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-5xl px-6 py-10">
        <h1 className="text-2xl font-bold text-slate-900">Inquiries</h1>
        {error && (
          <div className="mt-4 rounded-xl bg-amber-50 p-4 text-sm text-amber-800">
            {error}{" "}
            <Link href="/auth/login" className="font-semibold underline">
              Sign in
            </Link>
          </div>
        )}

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
      </main>
    </div>
  );
}
