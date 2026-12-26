import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import SavedSearchesPage from "./page";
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

describe("SavedSearchesPage", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("drafts and creates a custom search alert from natural language words", async () => {
    saveAuthSession(MOCK_SESSION);

    const savedAlert = {
      id: "ss-new",
      name: "Prestige Replacement ≤ ₹25,000",
      customPrompt: "Male replacement in Prestige High Fields Hyderabad under 25k",
      filters: {
        countryCode: "IN",
        city: "Hyderabad",
        localities: ["Financial District"],
        q: "Prestige High Fields male",
        listingTypes: ["REPLACEMENT"],
        currency: "INR",
        maxRentMinor: 2500000,
      },
      notificationEnabled: true,
      lastMatchedAt: null,
      createdAt: "2026-12-26T12:00:00Z",
      updatedAt: "2026-12-26T12:00:00Z",
    };

    const fetchMock = vi
      .spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ data: [], meta: { requestId: "r1" } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        })
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            data: {
              name: "Prestige Replacement ≤ ₹25,000",
              filters: {
                countryCode: "IN",
                city: "Hyderabad",
                localities: ["Financial District"],
                q: "Prestige High Fields male",
                listingTypes: ["REPLACEMENT"],
                currency: "INR",
                maxRentMinor: 2500000,
                furnishing: ["FURNISHED"],
                occupancy: [],
                amenities: ["ATTACHED_BATHROOM"],
                sort: "NEWEST",
              },
              summaryTags: ["City: Hyderabad", "Max Rent: ₹25,000/mo", "Keywords: Prestige High Fields male"],
              customPrompt: "Male replacement in Prestige High Fields Hyderabad under 25k",
              notificationEnabled: true,
              fallbackUsed: false,
              modelUsed: "gemini:gemini-2.0-flash",
            },
            meta: { requestId: "r2" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        )
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ data: savedAlert, meta: { requestId: "r3" } }), {
          status: 201,
          headers: { "Content-Type": "application/json" },
        })
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ data: [savedAlert], meta: { requestId: "r4" } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        })
      );

    render(<SavedSearchesPage />);

    const textarea = screen.getByLabelText("Describe your search alert in your own words");
    fireEvent.change(textarea, {
      target: { value: "Male replacement in Prestige High Fields Hyderabad under 25k" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Understand & Preview/i }));

    await waitFor(() => {
      expect(screen.getByLabelText("Alert name")).toBeDefined();
      expect((screen.getByLabelText("Alert name") as HTMLInputElement).value).toBe(
        "Prestige Replacement ≤ ₹25,000"
      );
      expect((screen.getByLabelText("Custom keywords") as HTMLInputElement).value).toBe(
        "Prestige High Fields male"
      );
    });

    fireEvent.click(screen.getByRole("button", { name: /Save Search Alert/i }));

    await waitFor(() => {
      expect(screen.getByText("Prestige Replacement ≤ ₹25,000")).toBeDefined();
      expect(screen.getByText(/Your words:/i)).toBeDefined();
      expect(screen.getByText(/Keywords: "Prestige High Fields male"/i)).toBeDefined();
    });

    const postCall = fetchMock.mock.calls.find(
      ([url, init]) =>
        typeof url === "string" &&
        url.endsWith("/api/v1/saved-searches") &&
        init?.method === "POST"
    );
    expect(postCall).toBeDefined();
  });
});
