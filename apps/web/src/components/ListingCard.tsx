"use client";

import Link from "next/link";
import { formatMoneyMinor } from "@/lib/api";
import type { ListingSummary, ListingType } from "@/lib/types";

const TYPE_STYLES: Record<ListingType, { label: string; badge: string; placeholderBg: string }> = {
  ENTIRE_PROPERTY: {
    label: "Entire Home",
    badge: "bg-indigo-50 text-indigo-700 border-indigo-100",
    placeholderBg: "from-indigo-50 via-slate-50 to-sky-50",
  },
  PRIVATE_ROOM: {
    label: "Private Room",
    badge: "bg-violet-50 text-violet-700 border-violet-100",
    placeholderBg: "from-violet-50 via-slate-50 to-indigo-50",
  },
  SHARED_ROOM: {
    label: "Shared Room",
    badge: "bg-sky-50 text-sky-700 border-sky-100",
    placeholderBg: "from-sky-50 via-slate-50 to-cyan-50",
  },
  REPLACEMENT: {
    label: "Replacement",
    badge: "bg-emerald-50 text-emerald-700 border-emerald-100",
    placeholderBg: "from-emerald-50 via-slate-50 to-teal-50",
  },
  ROOMMATE_WANTED: {
    label: "Flatmate Wanted",
    badge: "bg-amber-50 text-amber-800 border-amber-100",
    placeholderBg: "from-amber-50 via-slate-50 to-orange-50",
  },
};

interface ListingCardProps {
  listing: ListingSummary;
  saved?: boolean;
  onToggleSave?: (id: string) => void;
  compareChecked?: boolean;
  onToggleCompare?: (id: string) => void;
  matchScore?: number;
  matchReasons?: string[];
}

export function ListingCard({
  listing,
  saved = false,
  onToggleSave,
  compareChecked = false,
  onToggleCompare,
  matchScore,
  matchReasons,
}: ListingCardProps) {
  const style = TYPE_STYLES[listing.listingType] ?? TYPE_STYLES.PRIVATE_ROOM;
  const locationLine = [listing.localityName, listing.cityName].filter(Boolean).join(", ");

  return (
    <div className="group flex flex-col overflow-hidden rounded-2xl border border-slate-200/90 bg-white shadow-xs transition duration-200 hover:-translate-y-0.5 hover:border-indigo-200 hover:shadow-md">
      <div className="relative">
        <Link href={`/listings/${listing.id}`} className="block overflow-hidden">
          {listing.primaryImageUrl ? (
            <img
              src={listing.primaryImageUrl}
              alt={listing.title}
              className="h-44 w-full object-cover transition duration-300 group-hover:scale-[1.03]"
            />
          ) : (
            <div
              className={`flex h-44 flex-col items-center justify-center bg-gradient-to-br ${style.placeholderBg} px-4 text-center`}
            >
              <span className="rounded-full bg-white/90 px-3 py-1 text-xs font-semibold text-slate-700 shadow-xs">
                {style.label}
              </span>
              <span className="mt-2 text-xs text-slate-500">
                {locationLine || "Verified Listing across India"}
              </span>
            </div>
          )}
        </Link>

        <div className="pointer-events-none absolute left-3 top-3 flex flex-wrap items-center gap-1.5">
          <span className={`rounded-full border px-2.5 py-0.5 text-[11px] font-semibold backdrop-blur-xs ${style.badge}`}>
            {style.label}
          </span>
          {matchScore != null && (
            <span className="rounded-full bg-emerald-600 px-2.5 py-0.5 text-[11px] font-bold text-white shadow-xs">
              {Math.round(matchScore)}% Match
            </span>
          )}
        </div>

        {onToggleSave && (
          <button
            type="button"
            onClick={() => onToggleSave(listing.id)}
            aria-label={saved ? "Saved listing" : "Save listing"}
            className={`absolute right-3 top-3 rounded-full px-2.5 py-1 text-xs font-semibold shadow-xs backdrop-blur-xs transition ${
              saved
                ? "bg-rose-600 text-white"
                : "bg-white/90 text-slate-700 hover:bg-white hover:text-rose-600"
            }`}
          >
            {saved ? "♥ Saved" : "♡ Save"}
          </button>
        )}
      </div>

      <div className="flex flex-1 flex-col p-4">
        <div className="flex items-baseline justify-between gap-2">
          <p className="text-lg font-bold text-slate-900">
            {formatMoneyMinor(listing.rentMinor, listing.currency)}
            <span className="text-xs font-normal text-slate-500">
              {" "}
              / {listing.billingPeriod.toLowerCase()}
            </span>
          </p>
          {listing.lastConfirmedAt && (
            <span className="rounded-md bg-emerald-50 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-700">
              Confirmed
            </span>
          )}
        </div>

        <Link
          href={`/listings/${listing.id}`}
          className="mt-1.5 line-clamp-1 text-base font-semibold text-slate-900 transition hover:text-indigo-600"
        >
          {listing.title}
        </Link>

        <p className="mt-1 text-xs text-slate-500">
          {locationLine || "India"}
        </p>

        <div className="mt-3 flex flex-wrap gap-1.5 text-[11px] font-medium text-slate-600">
          {listing.furnishing && (
            <span className="rounded-md bg-slate-100 px-2 py-0.5">
              {listing.furnishing.replace("_", " ")}
            </span>
          )}
          {listing.occupancyType && (
            <span className="rounded-md bg-slate-100 px-2 py-0.5">
              {listing.occupancyType}
            </span>
          )}
          {listing.availableFrom && (
            <span className="rounded-md bg-slate-100 px-2 py-0.5">
              From {listing.availableFrom}
            </span>
          )}
        </div>

        {matchReasons && matchReasons.length > 0 && (
          <ul className="mt-3 space-y-1 border-t border-slate-100 pt-2.5 text-xs text-emerald-700">
            {matchReasons.slice(0, 3).map((reason) => (
              <li key={reason} className="truncate">
                ✓ {reason}
              </li>
            ))}
          </ul>
        )}

        <div className="mt-auto flex items-center justify-between border-t border-slate-100 pt-3 mt-4 text-xs">
          {onToggleCompare ? (
            <label className="flex cursor-pointer items-center gap-1.5 text-slate-600 hover:text-slate-900">
              <input
                type="checkbox"
                checked={compareChecked}
                onChange={() => onToggleCompare(listing.id)}
                className="rounded border-slate-300 text-indigo-600"
              />
              Compare
            </label>
          ) : (
            <span className="text-[11px] text-slate-400">
              {listing.sourceType.replace("_", " ")}
            </span>
          )}
          <div className="flex items-center gap-3">
            {listing.sourceAttribution?.sourceUrl && (
              <a
                href={listing.sourceAttribution.sourceUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="font-medium text-slate-500 hover:text-indigo-600"
              >
                Original Post ↗
              </a>
            )}
            <Link
              href={`/listings/${listing.id}`}
              className="font-semibold text-indigo-600 hover:text-indigo-700"
            >
              View details →
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}

export function ListingCardSkeleton() {
  return (
    <div className="animate-pulse overflow-hidden rounded-2xl border border-slate-200 bg-white">
      <div className="h-44 bg-slate-200" />
      <div className="space-y-3 p-4">
        <div className="h-5 w-1/3 rounded bg-slate-200" />
        <div className="h-4 w-5/6 rounded bg-slate-200" />
        <div className="h-3 w-1/2 rounded bg-slate-200" />
        <div className="flex gap-2 pt-2">
          <div className="h-5 w-16 rounded bg-slate-100" />
          <div className="h-5 w-16 rounded bg-slate-100" />
        </div>
      </div>
    </div>
  );
}
