"use client";

import { useEffect, useState } from "react";
import { ApiClientError, apiRequest, getStoredUser } from "@/lib/api";
import type { FavoriteItem } from "@/lib/types";

export function useFavorites() {
  const [savedIds, setSavedIds] = useState<Record<string, boolean>>({});
  const [feedback, setFeedback] = useState<string | null>(null);

  useEffect(() => {
    if (!getStoredUser()) return;
    apiRequest<FavoriteItem[]>("/api/v1/favorites")
      .then((items) => {
        const map: Record<string, boolean> = {};
        for (const fav of items) {
          map[fav.listingId] = true;
        }
        setSavedIds(map);
      })
      .catch(() => {
        // Ignore silent favorites preload failure
      });
  }, []);

  async function toggleFavorite(listingId: string) {
    if (!getStoredUser()) {
      setFeedback("Sign in to save posts to your shortlist.");
      return;
    }
    const currentlySaved = Boolean(savedIds[listingId]);
    try {
      if (currentlySaved) {
        await apiRequest(`/api/v1/favorites/${listingId}`, { method: "DELETE" });
        setSavedIds((prev) => {
          const next = { ...prev };
          delete next[listingId];
          return next;
        });
        setFeedback("Removed from Saved Posts.");
      } else {
        await apiRequest(`/api/v1/favorites/${listingId}`, { method: "POST" });
        setSavedIds((prev) => ({ ...prev, [listingId]: true }));
        setFeedback("Saved! View all in Saved Posts.");
      }
    } catch (err) {
      setFeedback(err instanceof ApiClientError ? err.message : "Could not update saved posts.");
    }
  }

  return {
    savedIds,
    toggleFavorite,
    feedback,
    clearFeedback: () => setFeedback(null),
  };
}
