import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import SavedFavoritesPage from "./page";
import { saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse } from "@/lib/types";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

const MOCK_SESSION: AuthTokenResponse = {
  accessToken: "valid-token",
  refreshToken: "refresh-token",
  tokenType: "Bearer",
  expiresInSeconds: 900,
  user: {
    id: "u1",
    email: "test@gmail.com",
    displayName: "test",
    status: "ACTIVE",
    roles: ["SEEKER"],
    emailVerified: true,
    countryCode: "IN",
  },
};

describe("SavedFavoritesPage", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("prompts to sign in when no auth tokens exist", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch");
    render(<SavedFavoritesPage />);

    await waitFor(() => {
      expect(screen.getByText(/Sign in to view your saved posts\./i)).toBeDefined();
    });
    expect(screen.getAllByRole("link", { name: "Sign in" }).length).toBeGreaterThan(0);
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it("shows connection retry error instead of sign-in prompt when signed-in request fails with network error", async () => {
    saveAuthSession(MOCK_SESSION);
    vi.spyOn(globalThis, "fetch").mockRejectedValue(new TypeError("Failed to fetch"));

    render(<SavedFavoritesPage />);

    await waitFor(() => {
      expect(screen.getByText(/Could not connect to the RentMate API/i)).toBeDefined();
    });
    expect(screen.getByRole("button", { name: "Retry" })).toBeDefined();
    expect(screen.queryByRole("link", { name: "Sign in" })).toBeNull();
    expect(screen.getByText("test")).toBeDefined();
  });

  it("clears Navbar user when refresh fails after a 401", async () => {
    saveAuthSession(MOCK_SESSION);

    vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            error: { code: "UNAUTHORIZED", message: "Authentication required.", requestId: "r1" },
          }),
          { status: 401, headers: { "Content-Type": "application/json" } }
        )
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            error: { code: "UNAUTHORIZED", message: "Invalid refresh token.", requestId: "r2" },
          }),
          { status: 401, headers: { "Content-Type": "application/json" } }
        )
      );

    render(<SavedFavoritesPage />);

    await waitFor(() => {
      expect(screen.getByText(/Your session expired\./i)).toBeDefined();
    });
    expect(screen.queryByText("test")).toBeNull();
    expect(screen.getAllByRole("link", { name: "Sign in" }).length).toBeGreaterThan(0);
  });
});
