import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import InquiriesPage from "./page";
import { saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse, ListingChatThread } from "@/lib/types";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

const MOCK_SESSION: AuthTokenResponse = {
  accessToken: "valid-token",
  refreshToken: "refresh-token",
  tokenType: "Bearer",
  expiresInSeconds: 900,
  user: {
    id: "seeker-1",
    email: "seeker@example.com",
    displayName: "Aarav",
    status: "ACTIVE",
    roles: ["SEEKER"],
    emailVerified: true,
    countryCode: "IN",
  },
};

const INITIAL_THREAD: ListingChatThread = {
  threadId: "listing-1:seeker-1:owner-1",
  listingId: "listing-1",
  listingTitle: "Sunny 2BHK in Indiranagar",
  ownerUserId: "owner-1",
  ownerDisplayName: "Rohan",
  seekerUserId: "seeker-1",
  seekerDisplayName: "Aarav",
  unreadCount: 1,
  lastMessageAt: "2026-12-26T10:00:00Z",
  lastMessagePreview: "Yes, room is available for visit tomorrow.",
  messages: [
    {
      id: "m1",
      threadId: "listing-1:seeker-1:owner-1",
      listingId: "listing-1",
      senderUserId: "owner-1",
      senderDisplayName: "Rohan",
      body: "Yes, room is available for visit tomorrow.",
      createdAt: "2026-12-26T10:00:00Z",
    },
  ],
};

describe("InquiriesPage", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it("renders owner/seeker chat threads and sends a reply", async () => {
    saveAuthSession(MOCK_SESSION);

    const updatedThread: ListingChatThread = {
      ...INITIAL_THREAD,
      lastMessagePreview: "Great, I will come at 5 PM.",
      messages: [
        ...INITIAL_THREAD.messages,
        {
          id: "m2",
          threadId: "listing-1:seeker-1:owner-1",
          listingId: "listing-1",
          senderUserId: "seeker-1",
          senderDisplayName: "Aarav",
          body: "Great, I will come at 5 PM.",
          createdAt: "2026-12-26T10:05:00Z",
        },
      ],
    };

    const fetchSpy = vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/users/me/chats")) {
        return new Response(JSON.stringify({ data: [INITIAL_THREAD] }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      if (url.includes("/api/v1/users/me/inquiries")) {
        return new Response(JSON.stringify({ data: { sent: [], received: [] } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      if (url.includes("/api/v1/listings/listing-1/chat") && init?.method === "POST") {
        return new Response(JSON.stringify({ data: updatedThread }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
      return new Response(JSON.stringify({ data: INITIAL_THREAD }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    });

    render(<InquiriesPage />);

    await waitFor(() => {
      expect(screen.getByText("Chat with Owner: Rohan")).toBeDefined();
    });
    expect(screen.getAllByText("Yes, room is available for visit tomorrow.").length).toBeGreaterThan(0);

    const input = screen.getByPlaceholderText("Write a reply...");
    fireEvent.change(input, { target: { value: "Great, I will come at 5 PM." } });
    fireEvent.click(screen.getByRole("button", { name: "Send" }));

    await waitFor(() => {
      expect(screen.getAllByText("Great, I will come at 5 PM.").length).toBeGreaterThan(0);
    });

    const postCall = fetchSpy.mock.calls.find(
      ([url, init]) =>
        typeof url === "string" &&
        url.includes("/api/v1/listings/listing-1/chat") &&
        init?.method === "POST"
    );
    expect(postCall).toBeDefined();

    // Verify zero-cost visit scheduler sends quick visit request & mobile back button exists
    expect(screen.getByRole("button", { name: /← All Chats/i })).toBeDefined();
    fireEvent.click(screen.getByRole("button", { name: /Schedule Visit/i }));
    fireEvent.click(screen.getByRole("button", { name: "Tomorrow at 11:00 AM" }));

    await waitFor(() => {
      const visitPost = fetchSpy.mock.calls.find(
        ([url, init]) =>
          typeof url === "string" &&
          url.includes("/api/v1/listings/listing-1/chat") &&
          init?.method === "POST" &&
          typeof init?.body === "string" &&
          init.body.includes("Tomorrow at 11:00 AM")
      );
      expect(visitPost).toBeDefined();
    });
  });
});
