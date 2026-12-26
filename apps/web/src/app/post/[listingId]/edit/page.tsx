"use client";

import { useEffect, useState } from "react";
import { useParams } from "next/navigation";
import { ListingWizard } from "@/components/ListingWizard";
import { Navbar } from "@/components/Navbar";
import { ApiClientError, apiRequest } from "@/lib/api";
import type { ListingDetail } from "@/lib/types";

export default function EditListingPage() {
  const params = useParams<{ listingId: string }>();
  const [listing, setListing] = useState<ListingDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!params.listingId) return;
    apiRequest<ListingDetail>(`/api/v1/listings/${params.listingId}`)
      .then(setListing)
      .catch((err) =>
        setError(err instanceof ApiClientError ? err.message : "Failed to load listing.")
      );
  }, [params.listingId]);

  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <h1 className="mb-6 text-2xl font-bold text-slate-900">Edit Listing</h1>
        {error && (
          <div className="rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>
        )}
        {!listing && !error && <p className="text-sm text-slate-600">Loading listing...</p>}
        {listing && <ListingWizard initial={listing} />}
      </main>
    </div>
  );
}
