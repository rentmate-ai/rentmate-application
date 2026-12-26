import { beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AiChatWorkspace } from "./AiChatWorkspace";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

describe("AiChatWorkspace", () => {
  beforeEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("renders conversational search prompt and sample Indian rental queries", () => {
    render(<AiChatWorkspace />);
    expect(screen.getByRole("heading", { name: "Ask RentMate AI" })).toBeDefined();
    expect(screen.getByLabelText("AI search message")).toBeDefined();
    expect(
      screen.getByText("Gachibowli me 2bhk chahiye 25k ke andar no brokerage")
    ).toBeDefined();
  });

  it("renders markdown replies with bold labels and clickable listing and source links", async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          conversationId: "preview",
          message:
            "Here is the active replacement listing found in Hyderabad based on your search:\n\n" +
            "* **Location:** Financial District, Hyderabad\n" +
            "* **Title:** [Furnished Room with Attached Bath in 3BHK Golf Edge](/listings/lst-123)\n" +
            "* **Rent:** ₹26,073 per month\n" +
            "* **Furnishing:** Furnished\n" +
            "* **Available From:** January 1, 2025",
          appliedFilters: { countryCode: "IN", city: "Hyderabad" },
          listings: [
            {
              id: "lst-123",
              listingType: "REPLACEMENT",
              title: "Furnished Room with Attached Bath in 3BHK Golf Edge",
              status: "ACTIVE",
              sourceType: "USER_POSTED",
              rentMinor: 2607300,
              currency: "INR",
              billingPeriod: "MONTHLY",
              cityName: "Hyderabad",
              localityName: "Financial District",
              sourceAttribution: {
                providerName: "Reddit",
                sourceUrl: "https://reddit.com/r/hyderabad/comments/abc",
              },
            },
          ],
          totalMatching: 1,
          toolUsed: "search_listings",
          fallbackUsed: false,
        },
        meta: { requestId: "req-1" },
      }),
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<AiChatWorkspace />);
    const input = screen.getByLabelText("AI search message");
    fireEvent.change(input, { target: { value: "Replacement in Hyderabad" } });
    fireEvent.submit(input.closest("form")!);

    await waitFor(() => {
      // Raw markdown asterisks should not be shown literally
      expect(screen.queryByText(/\* \*\*Location:\*\*/)).toBeNull();
      // Bold label rendered cleanly
      expect(screen.getByText("Location:")).toBeDefined();
      // Clickable listing link inside message and card
      const postLinks = screen.getAllByRole("link", {
        name: /Furnished Room with Attached Bath in 3BHK Golf Edge/i,
      });
      expect(postLinks.some((a) => a.getAttribute("href") === "/listings/lst-123")).toBe(true);
      const openPostLink = screen.getByRole("link", { name: /Open Post/i });
      expect(openPostLink.getAttribute("href")).toBe("/listings/lst-123");
      const sourceLink = screen.getByRole("link", { name: /Source/i });
      expect(sourceLink.getAttribute("href")).toBe("https://reddit.com/r/hyderabad/comments/abc");
    });
  });
});
