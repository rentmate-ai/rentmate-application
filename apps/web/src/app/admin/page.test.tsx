import React from "react";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import AdminDashboardPage from "./page";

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
  formatMoneyMinor: (minor: number, currency = "INR") =>
    `${currency} ${(minor / 100).toFixed(0)}`,
}));

afterEach(() => {
  cleanup();
  apiRequestMock.mockReset();
});

describe("AdminDashboardPage", () => {
  it("loads users and posts and blocks a user and post", async () => {
    apiRequestMock.mockImplementation(async (path: string) => {
      if (path === "/api/v1/admin/overview") {
        return {
          totalUsers: 2,
          activeUsers: 1,
          blockedUsers: 0,
          totalListings: 1,
          activeListings: 1,
          blockedListings: 0,
          pendingReviewListings: 0,
          openReports: 0,
          totalReviews: 1,
          registeredSources: 0,
          todayUniqueVisitors: 18,
          totalPageViews: 47,
        };
      }
      if (path === "/api/v1/admin/analytics") {
        return {
          totalPageViews: 47,
          uniqueVisitors: 29,
          todayPageViews: 24,
          todayUniqueVisitors: 18,
          last7DaysPageViews: 42,
          last7DaysUniqueVisitors: 25,
          last30DaysUniqueVisitors: 29,
          signedInVisitors7d: 11,
          anonymousVisitors7d: 14,
          newUsersLast7Days: 6,
          newListingsLast7Days: 4,
          totalInquiries: 8,
          totalChatMessages: 19,
          activeChatThreads: 5,
          totalSavedFavorites: 12,
          totalSavedSearches: 7,
          averageAppRating: 4.8,
          totalAppFeedback: 5,
          dailyTraffic: [
            { date: "2026-12-26", pageViews: 23, uniqueVisitors: 11 },
            { date: "2026-12-27", pageViews: 24, uniqueVisitors: 18 },
          ],
          topPages: [{ label: "/search", count: 21 }],
          deviceBreakdown: [{ label: "MOBILE", count: 16 }],
          listingsByCity: [{ label: "Hyderabad", count: 9 }],
          listingsByCategory: [{ label: "REPLACEMENT", count: 5 }],
          listingsBySource: [{ label: "USER POSTED", count: 6 }],
        };
      }
      if (path.startsWith("/api/v1/admin/users?")) {
        return [];
      }
      if (path === "/api/v1/admin/users") {
        return [
          {
            id: "u-1",
            email: "broker@example.com",
            displayName: "Broker Account",
            phoneE164: "+919999999999",
            status: "ACTIVE",
            roles: ["SEEKER"],
            countryCode: "IN",
            city: "Hyderabad",
            emailVerified: true,
            createdAt: "2026-01-01T00:00:00Z",
            listingsCount: 1,
            activeListingsCount: 1,
            reportsAgainstCount: 2,
          },
        ];
      }
      if (path === "/api/v1/admin/listings") {
        return [
          {
            id: "l-1",
            title: "Shared Room in Kondapur",
            listingType: "SHARED_ROOM",
            status: "ACTIVE",
            moderationStatus: "APPROVED",
            sourceType: "USER_POSTED",
            rentMinor: 1500000,
            currency: "INR",
            cityName: "Hyderabad",
            localityName: "Kondapur",
            ownerUserId: "u-1",
            ownerDisplayName: "Broker Account",
            ownerEmail: "broker@example.com",
            ownerStatus: "ACTIVE",
            reportCount: 2,
            reviewCount: 0,
            createdAt: "2026-01-02T00:00:00Z",
            updatedAt: "2026-01-02T00:00:00Z",
          },
        ];
      }
      if (path === "/api/v1/admin/sources") {
        return [];
      }
      if (path === "/api/v1/admin/ingestion-runs") {
        return [];
      }
      return {};
    });

    render(<AdminDashboardPage />);

    await waitFor(() => {
      expect(screen.getByText("Broker Account")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Block User" }));
    fireEvent.change(
      screen.getByPlaceholderText("Reason for blocking (shown in audit log)..."),
      { target: { value: "Repeated spam" } }
    );
    fireEvent.click(screen.getByRole("button", { name: "Confirm Block User" }));

    await waitFor(() => {
      expect(apiRequestMock).toHaveBeenCalledWith(
        "/api/v1/admin/users/u-1/block",
        expect.objectContaining({ method: "POST" })
      );
    });

    fireEvent.click(screen.getByRole("button", { name: /All Posts/i }));

    await waitFor(() => {
      expect(screen.getByText("Shared Room in Kondapur")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Block Post" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm Block Post" }));

    await waitFor(() => {
      expect(apiRequestMock).toHaveBeenCalledWith(
        "/api/v1/admin/listings/l-1/block",
        expect.objectContaining({ method: "POST" })
      );
    });

    fireEvent.click(screen.getByRole("button", { name: /External Fetch Jobs/i }));

    await waitFor(() => {
      expect(screen.getByText(/Schedule Public Website/i)).toBeTruthy();
    });

    fireEvent.change(screen.getByPlaceholderText(/Hyderabad Public Flatmates Board/i), {
      target: { value: "Bengaluru Public Flats" },
    });
    fireEvent.change(screen.getByPlaceholderText("https://..."), {
      target: { value: "https://example.com/rentals" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create & Schedule Job" }));

    await waitFor(() => {
      expect(apiRequestMock).toHaveBeenCalledWith(
        "/api/v1/admin/sources",
        expect.objectContaining({ method: "POST" })
      );
    });

    fireEvent.click(screen.getByRole("button", { name: /Analytics & Visitors/i }));

    await waitFor(() => {
      expect(screen.getByText(/Visitor & Platform Analytics/i)).toBeTruthy();
      expect(screen.getByText("Today Unique Visitors")).toBeTruthy();
      expect(screen.getByText("/search")).toBeTruthy();
      expect(screen.getByText("Hyderabad")).toBeTruthy();
    });
  });
});
