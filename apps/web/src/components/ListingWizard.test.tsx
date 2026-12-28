import { describe, expect, it, vi, beforeEach } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { ListingWizard } from "./ListingWizard";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

describe("ListingWizard", () => {
  beforeEach(() => {
    cleanup();
    vi.restoreAllMocks();
    window.sessionStorage.clear();
  });

  it("renders step 1 category and India location fields", () => {
    render(<ListingWizard />);
    expect(screen.getByText("Category, Property & Location")).toBeDefined();
    expect(
      screen.getByPlaceholderText("e.g. Furnished single room in Koramangala 4th Block")
    ).toBeDefined();
    expect(screen.getByPlaceholderText("e.g. Bengaluru, Hyderabad, Pune")).toBeDefined();
  });

  it("auto-fills fields including setup cost, maid, and custom attributes via AI Quick-Post", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          listingType: "REPLACEMENT",
          propertyType: "APARTMENT",
          title: "Furnished Replacement for 2BHK Private Room in Koramangala, Bengaluru",
          description: "Available replacement tenant needed in Koramangala, Bengaluru.",
          cityName: "Bengaluru",
          localityName: "Koramangala",
          stateName: "Karnataka",
          postalCode: "560034",
          publicAddress: "near Sony Signal",
          buildingName: "Prestige High Fields",
          locationUrl: "https://maps.google.com/?q=17.419,78.347",
          rentMajor: 21666,
          depositMajor: 32000,
          billingPeriod: "MONTHLY",
          brokerageType: "NO_BROKERAGE",
          availableFrom: null,
          furnishing: "FURNISHED",
          occupancyType: "SINGLE",
          bhk: "3.5BHK",
          amenities: ["WIFI", "AC"],
          setupCostMajor: 8000,
          maintenanceMonthlyMajor: 0,
          maidAvailable: true,
          maidCostMonthlyMajor: 1500,
          cookAvailable: true,
          cookCostMonthlyMajor: 2000,
          otherMonthlyCostsNote: "Electricity split equally",
          tenantPreference: "BACHELORS",
          dietPreference: "VEG_ONLY",
          houseRules: ["No smoking"],
          customAttributes: [{ label: "Electricity", value: "Split equally" }],
          missingFields: [],
          highlights: [
            "Replacement Tenant Needed",
            "Koramangala, Bengaluru",
            "₹21,666/monthly",
            "Setup ₹8,000",
            "Maid ₹1,500/mo",
          ],
          fallbackUsed: false,
          modelUsed: "gemini:gemini-2.0-flash",
        },
        meta: { requestId: "req-ai-1" },
      }),
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<ListingWizard />);

    const promptInput = screen.getByLabelText("Describe your listing for AI");
    fireEvent.change(promptInput, {
      target: {
        value:
          "Leaving furnished room in Koramangala Bengaluru rent 16k setup cost 8k maid is there 1500 wifi ac",
      },
    });
    fireEvent.click(screen.getByRole("button", { name: /Auto-Fill with AI/i }));

    await waitFor(() => {
      expect(
        (screen.getByPlaceholderText("e.g. Furnished single room in Koramangala 4th Block") as HTMLInputElement).value
      ).toContain("Koramangala");
      expect(
        (screen.getByPlaceholderText("e.g. Bengaluru, Hyderabad, Pune") as HTMLInputElement).value
      ).toBe("Bengaluru");
      expect(
        (screen.getByPlaceholderText("e.g. Prestige High Fields, Golf Edge") as HTMLInputElement).value
      ).toBe("Prestige High Fields");
      expect(
        (
          screen.getByPlaceholderText(
            "https://maps.google.com/... or Google Maps share link"
          ) as HTMLInputElement
        ).value
      ).toBe("https://maps.google.com/?q=17.419,78.347");
      expect(screen.getAllByText(/Setup ₹8,000/i).length).toBeGreaterThan(0);
      expect(screen.getAllByText(/Maid ₹1,500/i).length).toBeGreaterThan(0);
      expect(screen.getByRole("button", { name: /Save & Add Photos/i })).toBeDefined();
    });

    // Navigate to Step 2 and verify populated setup cost, maid, BHK, and custom attribute inputs
    fireEvent.click(screen.getByRole("button", { name: /Rent & Amenities/i }));
    await waitFor(() => {
      expect((screen.getByPlaceholderText("e.g. 2BHK, 3BHK") as HTMLInputElement).value).toBe("3.5BHK");
      expect((screen.getByLabelText("Flatmate or tenant type") as HTMLSelectElement).value).toBe("BACHELORS");
      expect((screen.getByPlaceholderText("e.g. 8000") as HTMLInputElement).value).toBe("8000");
      expect((screen.getByLabelText("Maid available") as HTMLSelectElement).value).toBe("YES");
      expect((screen.getByPlaceholderText("e.g. 1500") as HTMLInputElement).value).toBe("1500");
      expect(screen.getByText(/Electricity:/i)).toBeDefined();
    });
  });

  it("disallows past dates in Available From on form and submit", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);

    render(<ListingWizard />);

    fireEvent.change(screen.getByPlaceholderText("e.g. Furnished single room in Koramangala 4th Block"), {
      target: { value: "Furnished room in Indiranagar" },
    });
    fireEvent.change(screen.getByPlaceholderText("e.g. Bengaluru, Hyderabad, Pune"), {
      target: { value: "Bengaluru" },
    });

    fireEvent.click(screen.getByRole("button", { name: /Rent & Amenities/i }));

    const rentInput = document.querySelector('input[type="number"]') as HTMLInputElement;
    fireEvent.change(rentInput, { target: { value: "16000" } });

    const dateInput = document.querySelector('input[type="date"]') as HTMLInputElement;
    expect(dateInput).not.toBeNull();
    expect(dateInput.min).toMatch(/^\d{4}-\d{2}-\d{2}$/);

    fireEvent.change(dateInput, { target: { value: "2020-01-01" } });
    expect(screen.getByText(/Past dates are not allowed/i)).toBeDefined();

    fireEvent.click(screen.getByRole("button", { name: /Save & Continue/i }));
    await waitFor(() => {
      expect(screen.getByText(/Available from date cannot be in the past\./i)).toBeDefined();
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("handles long AI Quick-Post text over 2000 characters and auto-fills the form", async () => {
    const longFiller = "Quiet gated society near metro station, parks, and supermarkets. ".repeat(40);
    const longPrompt = `Replacement for furnished 2BHK in Indiranagar Bengaluru. ${longFiller} Rent 22000, deposit 44000, setup cost 7500.`;
    expect(longPrompt.length).toBeGreaterThan(2200);

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () =>
        JSON.stringify({
          data: {
            listingType: "REPLACEMENT",
            propertyType: "APARTMENT",
            title: "Furnished Replacement Room in Indiranagar, Bengaluru",
            description: "Furnished replacement room in Indiranagar, Bengaluru.",
            cityName: "Bengaluru",
            localityName: "Indiranagar",
            stateName: "Karnataka",
            postalCode: null,
            publicAddress: null,
            buildingName: null,
            locationUrl: null,
            rentMajor: 22000,
            depositMajor: 44000,
            billingPeriod: "MONTHLY",
            brokerageType: "NO_BROKERAGE",
            availableFrom: null,
            furnishing: "FURNISHED",
            occupancyType: "SINGLE",
            bhk: "2BHK",
            amenities: ["WIFI"],
            setupCostMajor: 7500,
            maintenanceMonthlyMajor: null,
            maidAvailable: null,
            maidCostMonthlyMajor: null,
            cookAvailable: null,
            cookCostMonthlyMajor: null,
            otherMonthlyCostsNote: null,
            tenantPreference: "ANY",
            dietPreference: null,
            houseRules: [],
            customAttributes: [],
            missingFields: [],
            highlights: ["Replacement Tenant Needed", "Indiranagar, Bengaluru", "₹22,000/monthly"],
            fallbackUsed: false,
            modelUsed: "gemini:gemini-2.0-flash",
          },
          meta: { requestId: "req-long-ai" },
        }),
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<ListingWizard />);

    fireEvent.change(screen.getByLabelText("Describe your listing for AI"), {
      target: { value: longPrompt },
    });
    expect(screen.getByText(/\/ 12,000/)).toBeDefined();

    fireEvent.click(screen.getByRole("button", { name: /Auto-Fill with AI/i }));

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledTimes(1);
      expect(
        (
          screen.getByPlaceholderText(
            "e.g. Furnished single room in Koramangala 4th Block"
          ) as HTMLInputElement
        ).value
      ).toContain("Indiranagar");
      expect(
        (screen.getByPlaceholderText("e.g. Bengaluru, Hyderabad, Pune") as HTMLInputElement).value
      ).toBe("Bengaluru");
    });

    const bodySent = JSON.parse((fetchMock.mock.calls[0][1] as RequestInit).body as string);
    expect(bodySent.prompt.length).toBeGreaterThan(2200);
  });
});
