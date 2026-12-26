"use client";

import Link from "next/link";
import { Suspense, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { Navbar } from "@/components/Navbar";
import { apiRequest, formatMoneyMinor } from "@/lib/api";
import type { CompareListingsResponse, ListingDetail } from "@/lib/types";

function CompareContent() {
  const params = useSearchParams();
  const idsParam = params.get("ids") ?? "";
  const [listings, setListings] = useState<ListingDetail[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!idsParam) return;
    apiRequest<CompareListingsResponse>(
      `/api/v1/listings/compare?ids=${encodeURIComponent(idsParam)}`,
      { auth: false }
    )
      .then((res) => setListings(res.listings))
      .catch((err) => setError(err instanceof Error ? err.message : "Could not compare listings."));
  }, [idsParam]);

  if (!idsParam) {
    return (
      <p className="text-sm text-slate-600">
        Select 2 to 4 listings from{" "}
        <Link href="/search" className="font-semibold text-indigo-600 underline">
          search results
        </Link>{" "}
        to compare.
      </p>
    );
  }

  return (
    <>
      {error && <div className="rounded-xl bg-red-50 p-4 text-sm text-red-700">{error}</div>}
      {listings.length > 0 && (
        <div className="overflow-x-auto rounded-2xl border border-slate-200 bg-white shadow-sm">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 bg-slate-50">
              <tr>
                <th className="p-4 font-semibold text-slate-600">Attribute</th>
                {listings.map((l) => (
                  <th key={l.id} className="p-4 font-semibold text-slate-900">
                    <Link href={`/listings/${l.id}`} className="hover:text-indigo-600">
                      {l.title}
                    </Link>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              <tr>
                <td className="p-4 font-medium text-slate-600">Rent</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4 font-semibold">
                    {formatMoneyMinor(l.rentMinor, l.currency)} / {l.billingPeriod.toLowerCase()}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Deposit</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4">
                    {l.depositMinor != null
                      ? formatMoneyMinor(l.depositMinor, l.depositCurrency ?? l.currency)
                      : "—"}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Location</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4">
                    {[l.location.localityName, l.location.cityName].filter(Boolean).join(", ")}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Category / Occupancy</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4">
                    {l.listingType.replace("_", " ")} {l.occupancyType ? `• ${l.occupancyType}` : ""}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Furnishing</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4">
                    {l.furnishing ?? "—"}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Amenities</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4 text-xs text-slate-600">
                    {l.amenities.join(", ") || "—"}
                  </td>
                ))}
              </tr>
              <tr>
                <td className="p-4 font-medium text-slate-600">Source &amp; Freshness</td>
                {listings.map((l) => (
                  <td key={l.id} className="p-4 text-xs text-slate-500">
                    {l.sourceType}
                    {l.lastConfirmedAt
                      ? ` • Confirmed ${new Date(l.lastConfirmedAt).toLocaleDateString("en-IN")}`
                      : ""}
                  </td>
                ))}
              </tr>
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}

export default function ComparePage() {
  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <h1 className="mb-6 text-2xl font-bold text-slate-900">Compare Listings</h1>
        <Suspense fallback={<p className="text-sm text-slate-600">Loading comparison...</p>}>
          <CompareContent />
        </Suspense>
      </main>
    </div>
  );
}
