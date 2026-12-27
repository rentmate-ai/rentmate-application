import { useState } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { LocationAutocomplete } from "@/components/LocationAutocomplete";
import SearchPage from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
}));

describe("SearchPage", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("resolves landmark queries like 'near amb mall' into geo-radius nearby search", async () => {
    const mockListing = {
      id: "l-kondapur",
      listingType: "ENTIRE_PROPERTY",
      title: "2BHK near Sarath City Mall Kondapur",
      status: "ACTIVE",
      sourceType: "USER_POSTED",
      rentMinor: 2400000,
      currency: "INR",
      billingPeriod: "MONTHLY",
      countryCode: "IN",
      cityName: "Hyderabad",
      localityName: "Kondapur",
      furnishing: "FURNISHED",
      occupancyType: "ANY",
    };

    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/search/suggestions")) {
        return new Response(JSON.stringify({ data: [], meta: { requestId: "r-sug" } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      if (url.includes("/api/v1/ai/locations/resolve-nearby")) {
        return new Response(
          JSON.stringify({
            data: {
              landmarkLabel: "AMB Mall (Sarath City Capital Mall), Kondapur, Hyderabad",
              city: "Hyderabad",
              primaryLocality: "Kondapur",
              nearbyLocalities: ["Kondapur", "Gachibowli", "HITEC City"],
              latitude: 17.4581,
              longitude: 78.3728,
              suggestedRadiusKm: 5,
              fallbackUsed: false,
              modelUsed: "gemini:gemini-2.0-flash",
            },
            meta: { requestId: "r-geo" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/facets")) {
        return new Response(
          JSON.stringify({
            data: {
              totalActive: 1,
              listingTypes: [],
              furnishing: [],
              cities: [{ key: "Hyderabad", count: 1 }],
              brokerageTypes: [],
            },
            meta: { requestId: "r-fac" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("latitude=17.4581")) {
        return new Response(
          JSON.stringify({
            data: { items: [mockListing], totalMatching: 1 },
            meta: { requestId: "r-near", nextCursor: null },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(
        JSON.stringify({
          data: { items: [], totalMatching: 0 },
          meta: { requestId: "r-init", nextCursor: null },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    });

    render(<SearchPage />);

    const input = screen.getByLabelText("Location search");
    fireEvent.change(input, { target: { value: "near amb mall" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));

    await waitFor(() => {
      expect(screen.getByText(/AMB Mall \(Sarath City Capital Mall\), Kondapur, Hyderabad/i)).toBeDefined();
      expect(screen.getByText("2BHK near Sarath City Mall Kondapur")).toBeDefined();
    });

    const geoCall = fetchMock.mock.calls.find(
      ([u]) => typeof u === "string" && u.includes("latitude=17.4581") && u.includes("radiusKm=5")
    );
    expect(geoCall).toBeDefined();
  });

  it("parses Search with AI on Explore, applies filters visually, and shows matching listings", async () => {
    const aiMatchedListing = {
      id: "explore-ai-1",
      listingType: "ENTIRE_PROPERTY",
      title: "Furnished 2BHK in Financial District",
      status: "ACTIVE",
      sourceType: "USER_POSTED",
      rentMinor: 2800000,
      currency: "INR",
      billingPeriod: "MONTHLY",
      countryCode: "IN",
      cityName: "Hyderabad",
      localityName: "Financial District",
      furnishing: "FURNISHED",
      occupancyType: "ANY",
    };

    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/ai/alerts/draft-from-text")) {
        return new Response(
          JSON.stringify({
            data: {
              name: "Hyderabad 2BHK",
              filters: {
                city: "Hyderabad",
                localities: ["Financial District"],
                listingTypes: ["ENTIRE_PROPERTY"],
                maxRentMinor: 3000000,
                furnishing: ["FURNISHED"],
                brokerageType: "NO_BROKERAGE",
              },
              summaryTags: ["Hyderabad", "Entire Property", "Max ₹30,000"],
              notificationEnabled: true,
              fallbackUsed: false,
              modelUsed: "gemini",
            },
            meta: { requestId: "r-ai" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/facets")) {
        return new Response(
          JSON.stringify({
            data: {
              totalActive: 1,
              listingTypes: [],
              furnishing: [],
              cities: [{ key: "Hyderabad", count: 1 }],
              brokerageTypes: [],
            },
            meta: { requestId: "r-fac" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("city=Hyderabad") && url.includes("maxRentMinor=3000000")) {
        return new Response(
          JSON.stringify({
            data: { items: [aiMatchedListing], totalMatching: 1 },
            meta: { requestId: "r-match", nextCursor: null },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(
        JSON.stringify({
          data: { items: [], totalMatching: 0 },
          meta: { requestId: "r-init", nextCursor: null },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    });

    render(<SearchPage />);

    const aiInput = screen.getByLabelText("Search properties with AI");
    fireEvent.change(aiInput, {
      target: { value: "Furnished 2BHK in Financial District Hyderabad under 30k no brokerage" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Search with AI ✨" }));

    await waitFor(() => {
      expect(screen.getByText("Furnished 2BHK in Financial District")).toBeDefined();
    });

    expect((screen.getByLabelText("Furnishing filter") as HTMLSelectElement).value).toBe("FURNISHED");

    const filteredCall = fetchMock.mock.calls.find(
      ([u]) =>
        typeof u === "string" &&
        u.includes("/api/v1/search/listings") &&
        u.includes("city=Hyderabad") &&
        u.includes("listingType=ENTIRE_PROPERTY") &&
        u.includes("maxRentMinor=3000000")
    );
    expect(filteredCall).toBeDefined();
  });

  it("extracts tenantPreference=MALE and nearby Financial District for Amazon Hyderabad replacement search", async () => {
    const fdListing = {
      id: "fd-male-1",
      listingType: "REPLACEMENT",
      title: "Male replacement in Financial District near Amazon",
      status: "ACTIVE",
      sourceType: "USER_POSTED",
      rentMinor: 2100000,
      currency: "INR",
      billingPeriod: "MONTHLY",
      countryCode: "IN",
      cityName: "Hyderabad",
      localityName: "Financial District",
      furnishing: "FURNISHED",
      occupancyType: "SINGLE",
    };

    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/ai/alerts/draft-from-text")) {
        return new Response(
          JSON.stringify({
            data: {
              name: "Male Replacement in Hyderabad",
              filters: {
                city: "Hyderabad",
                localities: ["Financial District", "Nanakramguda"],
                listingTypes: ["REPLACEMENT"],
                tenantPreference: "MALE",
                latitude: 17.4192,
                longitude: 78.3425,
                radiusKm: 8,
              },
              summaryTags: ["City: Hyderabad", "For Male"],
              notificationEnabled: true,
              fallbackUsed: false,
              modelUsed: "deterministic-fallback",
            },
            meta: { requestId: "r-ai" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/facets")) {
        return new Response(
          JSON.stringify({
            data: { totalActive: 1, listingTypes: [], furnishing: [], cities: [], brokerageTypes: [] },
            meta: { requestId: "r-fac" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("tenantPreference=MALE") && url.includes("listingType=REPLACEMENT")) {
        return new Response(
          JSON.stringify({
            data: { items: [fdListing], totalMatching: 1 },
            meta: { requestId: "r-fd", nextCursor: null },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(
        JSON.stringify({ data: { items: [], totalMatching: 0 }, meta: { requestId: "r-init", nextCursor: null } }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    });

    render(<SearchPage />);
    fireEvent.change(screen.getByLabelText("Search properties with AI"), {
      target: { value: "find replacement male occupancy flat near amazon hyderabad office" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Search with AI ✨" }));

    await waitFor(() => {
      expect(screen.getByText("Male replacement in Financial District near Amazon")).toBeDefined();
    });

    expect((screen.getByLabelText("Tenant preference filter") as HTMLSelectElement).value).toBe("MALE");
    const call = fetchMock.mock.calls.find(
      ([u]) =>
        typeof u === "string" &&
        u.includes("/api/v1/search/listings") &&
        u.includes("tenantPreference=MALE") &&
        u.includes("localities=Financial")
    );
    expect(call).toBeDefined();

    // Toggle All-in Monthly Cost and Split Map view (OpenStreetMap)
    fireEvent.click(screen.getByRole("button", { name: /Show All-in Cost/i }));
    expect(screen.getByRole("button", { name: /All-in Monthly Cost/i })).toBeDefined();
    fireEvent.click(screen.getByRole("button", { name: /Split Map/i }));

    await waitFor(() => {
      expect(screen.getByText(/Interactive Map/i)).toBeDefined();
      const mapCall = fetchMock.mock.calls.find(
        ([u]) => typeof u === "string" && u.includes("/api/v1/search/map")
      );
      expect(mapCall).toBeDefined();
    });
  });

  it("does not auto-open LocationAutocomplete suggestions on mount from URL prefill", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          data: [{ id: "hyd-fd", label: "Financial District, Hyderabad", name: "Financial District", cityName: "Hyderabad", type: "LOCALITY", score: 1 }],
          meta: { requestId: "r1" },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      )
    );

    function ControlledAutocomplete() {
      const [val, setVal] = useState("Financial District, Hyderabad");
      return <LocationAutocomplete value={val} onChange={setVal} onSelect={vi.fn()} />;
    }

    render(<ControlledAutocomplete />);

    await new Promise((r) => setTimeout(r, 320));
    expect(fetchSpy).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("Location search"), {
      target: { value: "Financial" },
    });

    await waitFor(() => {
      expect(screen.getByText("Financial District, Hyderabad")).toBeDefined();
    });
  });

  it("auto-detects REPLACEMENT category for 'find replacement' without putting text into location or calling resolve-nearby", async () => {
    const repListing = {
      id: "rep-only-1",
      listingType: "REPLACEMENT",
      title: "Room in Prestige High Fields, Financial District",
      status: "ACTIVE",
      sourceType: "USER_POSTED",
      rentMinor: 1800000,
      currency: "INR",
      billingPeriod: "MONTHLY",
      countryCode: "IN",
      cityName: "Hyderabad",
      localityName: "Financial District",
    };

    const fetchMock = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/ai/alerts/draft-from-text")) {
        return new Response(
          JSON.stringify({
            data: {
              name: "Replacement Listings Alert",
              filters: {
                countryCode: "IN",
                q: "replacement",
                city: null,
                localities: [],
                listingTypes: ["REPLACEMENT"],
              },
              summaryTags: ["Type: Replacement"],
              notificationEnabled: true,
              fallbackUsed: false,
              modelUsed: "gemini",
            },
            meta: { requestId: "r-ai" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/facets")) {
        return new Response(
          JSON.stringify({
            data: { totalActive: 1, listingTypes: [], furnishing: [], cities: [], brokerageTypes: [] },
            meta: { requestId: "r-fac" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/search/listings") && url.includes("listingType=REPLACEMENT")) {
        return new Response(
          JSON.stringify({
            data: { items: [repListing], totalMatching: 1 },
            meta: { requestId: "r-rep", nextCursor: null },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(
        JSON.stringify({ data: { items: [], totalMatching: 0 }, meta: { requestId: "r-init", nextCursor: null } }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    });

    render(<SearchPage />);
    fireEvent.change(screen.getByLabelText("Search properties with AI"), {
      target: { value: "find replacement" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Search with AI ✨" }));

    await waitFor(() => {
      expect(screen.getByText("Room in Prestige High Fields, Financial District")).toBeDefined();
    });

    expect((screen.getByLabelText("Location search") as HTMLInputElement).value).toBe("");
    const nearbyCalled = fetchMock.mock.calls.some(
      ([u]) => typeof u === "string" && u.includes("resolve-nearby")
    );
    expect(nearbyCalled).toBe(false);

    const searchCall = fetchMock.mock.calls.find(
      ([u]) => typeof u === "string" && u.includes("/api/v1/search/listings") && u.includes("listingType=REPLACEMENT")
    );
    expect(searchCall).toBeDefined();
    expect(String(searchCall![0])).not.toContain("q=replacement");
  });
});
