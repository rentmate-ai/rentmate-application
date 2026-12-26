import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import HomePage from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("HomePage", () => {
  it("renders India launch search input and brand heading", () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(JSON.stringify({ data: [], meta: { requestId: "r-home" } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      })
    );
    render(<HomePage />);
    expect(screen.getByRole("heading", { name: "RentMate AI" })).toBeDefined();
    expect(screen.getByLabelText("Location search")).toBeDefined();
  });

  it("supports Search with AI directly on Home, applies filters, and displays matching listings", async () => {
    const matchedProperty = {
      id: "home-ai-1",
      listingType: "PRIVATE_ROOM",
      title: "Furnished Private Room in Kondapur",
      status: "ACTIVE",
      sourceType: "USER_POSTED",
      rentMinor: 1800000,
      currency: "INR",
      billingPeriod: "MONTHLY",
      countryCode: "IN",
      cityName: "Hyderabad",
      localityName: "Kondapur",
      furnishing: "FURNISHED",
      occupancyType: "SINGLE",
    };

    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/listings?limit=6")) {
        return new Response(JSON.stringify({ data: [], meta: { requestId: "r-init" } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      if (url.includes("/api/v1/ai/alerts/draft-from-text")) {
        return new Response(
          JSON.stringify({
            data: {
              name: "Hyderabad Private Room",
              filters: {
                city: "Hyderabad",
                localities: ["Kondapur"],
                listingTypes: ["PRIVATE_ROOM"],
                maxRentMinor: 2000000,
                furnishing: ["FURNISHED"],
                brokerageType: "NO_BROKERAGE",
              },
              summaryTags: ["Hyderabad", "Private Room", "Max ₹20,000", "Zero Brokerage"],
              notificationEnabled: true,
              fallbackUsed: false,
              modelUsed: "gemini",
            },
            meta: { requestId: "r-ai" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/listings")) {
        return new Response(
          JSON.stringify({
            data: { items: [matchedProperty], totalMatching: 1 },
            meta: { requestId: "r-search", nextCursor: null },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(JSON.stringify({ data: [], meta: { requestId: "r-other" } }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    });

    render(<HomePage />);

    fireEvent.click(screen.getByRole("button", { name: /Search with AI/i }));
    const aiInput = screen.getByLabelText("Search properties with AI");
    fireEvent.change(aiInput, {
      target: { value: "Furnished private room in Kondapur Hyderabad under 20k no brokerage" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Search with AI ✨" }));

    await waitFor(() => {
      expect(screen.getByText("Matching Properties (1)")).toBeDefined();
      expect(screen.getByText("Furnished Private Room in Kondapur")).toBeDefined();
    });

    expect((screen.getByLabelText("Home listing type filter") as HTMLSelectElement).value).toBe(
      "PRIVATE_ROOM"
    );
    expect((screen.getByLabelText("Home max rent INR") as HTMLInputElement).value).toBe("20000");

    const searchCall = fetchMock.mock.calls.find(
      ([u]) =>
        typeof u === "string" &&
        u.includes("/api/v1/search/listings") &&
        u.includes("city=Hyderabad") &&
        u.includes("maxRentMinor=2000000")
    );
    expect(searchCall).toBeDefined();
  });
});
