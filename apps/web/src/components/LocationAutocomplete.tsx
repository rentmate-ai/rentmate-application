"use client";

import { useEffect, useRef, useState } from "react";
import { apiRequest } from "@/lib/api";
import type { LocationSuggestion } from "@/lib/types";

interface LocationAutocompleteProps {
  value: string;
  onChange: (value: string) => void;
  onSelect: (suggestion: LocationSuggestion) => void;
  placeholder?: string;
}

export function LocationAutocomplete({
  value,
  onChange,
  onSelect,
  placeholder = "Search any Indian city, locality, or PIN code...",
}: LocationAutocompleteProps) {
  const [suggestions, setSuggestions] = useState<LocationSuggestion[]>([]);
  const [open, setOpen] = useState(false);
  const userTypingRef = useRef(false);

  useEffect(() => {
    const trimmed = value.trim();
    if (!userTypingRef.current || trimmed.length < 2) {
      if (trimmed.length < 2) {
        setSuggestions([]);
      }
      return;
    }
    const controller = new AbortController();
    const timer = setTimeout(() => {
      apiRequest<LocationSuggestion[]>(
        `/api/v1/search/suggestions?q=${encodeURIComponent(trimmed)}&country=IN&limit=6`,
        { auth: false, signal: controller.signal }
      )
        .then((res) => {
          setSuggestions(res);
          if (userTypingRef.current) {
            setOpen(true);
          }
        })
        .catch(() => {
          if (!controller.signal.aborted) {
            setSuggestions([]);
          }
        });
    }, 250);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [value]);

  return (
    <div className="relative flex-1">
      <input
        type="text"
        value={value}
        onChange={(e) => {
          userTypingRef.current = true;
          onChange(e.target.value);
        }}
        onFocus={() => userTypingRef.current && suggestions.length > 0 && setOpen(true)}
        onBlur={() =>
          setTimeout(() => {
            userTypingRef.current = false;
            setOpen(false);
          }, 180)
        }
        placeholder={placeholder}
        aria-label="Location search"
        className="w-full rounded-xl border border-slate-300 px-4 py-2.5 text-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200"
      />
      {open && suggestions.length > 0 && (
        <ul className="absolute z-30 mt-1 w-full rounded-xl border border-slate-200 bg-white py-1 shadow-lg">
          {suggestions.map((s) => (
            <li key={`${s.id}-${s.label}`}>
              <button
                type="button"
                onMouseDown={() => {
                  userTypingRef.current = false;
                  onSelect(s);
                  setOpen(false);
                }}
                className="flex w-full items-center justify-between px-4 py-2 text-left text-sm hover:bg-indigo-50"
              >
                <span className="font-medium text-slate-800">{s.label}</span>
                <span className="rounded bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-500">
                  {s.type.replace("_", " ")}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
