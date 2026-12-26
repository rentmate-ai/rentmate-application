import React from "react";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import AppFeedbackPage from "./page";

const apiRequestMock = vi.fn();

vi.mock("next/link", () => ({
  default: ({ href, children, ...props }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));

vi.mock("@/components/Navbar", () => ({
  Navbar: () => <nav data-testid="navbar" />,
}));

vi.mock("@/lib/api", () => ({
  ApiClientError: class ApiClientError extends Error {},
  apiRequest: (...args: unknown[]) => apiRequestMock(...args),
  getStoredUser: () => ({
    id: "u-1",
    email: "user@example.com",
    displayName: "Aditi",
    status: "ACTIVE",
    roles: ["SEEKER"],
    emailVerified: true,
    countryCode: "IN",
  }),
}));

afterEach(() => {
  cleanup();
  apiRequestMock.mockReset();
});

describe("AppFeedbackPage", () => {
  it("renders RentMate app reviews and submits new feedback", async () => {
    apiRequestMock.mockImplementation(async (path: string, init?: RequestInit) => {
      if (path.startsWith("/api/v1/app-feedback") && (!init || !init.method)) {
        return {
          averageRating: 4.8,
          totalRatings: 2,
          totalFeedback: 1,
          items: [
            {
              id: "fb-1",
              authorUserId: "u-2",
              authorDisplayName: "Rohan",
              rating: 5,
              category: "SEARCH_AI",
              title: "Accurate landmark search",
              comment: "Found flats near AMB Mall quickly.",
              createdAt: "2026-12-26T00:00:00Z",
            },
          ],
        };
      }
      if (path === "/api/v1/app-feedback" && init?.method === "POST") {
        return { id: "fb-2" };
      }
      return {};
    });

    render(<AppFeedbackPage />);

    await waitFor(() => {
      expect(screen.getByText("Accurate landmark search")).toBeTruthy();
    });

    fireEvent.change(screen.getByLabelText("Feedback category"), {
      target: { value: "UI_UX" },
    });
    fireEvent.change(
      screen.getByPlaceholderText(/Tell us what you love/i),
      { target: { value: "Clean interface and helpful AI quick-post!" } }
    );
    fireEvent.click(screen.getByRole("button", { name: "Submit App Feedback" }));

    await waitFor(() => {
      expect(apiRequestMock).toHaveBeenCalledWith(
        "/api/v1/app-feedback",
        expect.objectContaining({ method: "POST" })
      );
    });
  });
});
