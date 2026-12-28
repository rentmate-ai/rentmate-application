import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, render, screen } from "@testing-library/react";
import { LiveNotificationsClient, SOUND_ALERTS_STORAGE_KEY } from "./LiveNotificationsClient";

describe("LiveNotificationsClient", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    window.localStorage.clear();
    window.sessionStorage.clear();
    window.localStorage.setItem(
      "rentmate_user",
      JSON.stringify({
        id: "owner-1",
        email: "owner@example.com",
        displayName: "Owner Raj",
        status: "ACTIVE",
        roles: ["OWNER"],
        emailVerified: true,
      })
    );
    window.localStorage.setItem("rentmate_access_token", "tok-1");
    window.localStorage.setItem(SOUND_ALERTS_STORAGE_KEY, "true");
  });

  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("shows live push toast and plays chime sound when a new message notification arrives", async () => {
    const oscStartSpy = vi.fn();
    const fakeCtx = {
      state: "running",
      currentTime: 0,
      destination: {},
      resume: vi.fn().mockResolvedValue(undefined),
      createOscillator: vi.fn(() => ({
        type: "sine",
        frequency: { setValueAtTime: vi.fn() },
        connect: vi.fn(),
        start: oscStartSpy,
        stop: vi.fn(),
      })),
      createGain: vi.fn(() => ({
        gain: {
          setValueAtTime: vi.fn(),
          exponentialRampToValueAtTime: vi.fn(),
        },
        connect: vi.fn(),
      })),
    };
    vi.stubGlobal("AudioContext", vi.fn(function () {
      return fakeCtx;
    }));

    const notifCtorSpy = vi.fn();
    Object.defineProperty(window, "Notification", {
      writable: true,
      configurable: true,
      value: Object.assign(notifCtorSpy, {
        permission: "granted",
        requestPermission: vi.fn().mockResolvedValue("granted"),
      }),
    });

    let pollNum = 0;
    vi.spyOn(globalThis, "fetch").mockImplementation(async () => {
      pollNum += 1;
      const items =
        pollNum === 1
          ? []
          : [
              {
                id: "notif-new-1",
                notificationType: "CHAT_MESSAGE_RECEIVED",
                status: "UNREAD",
                payload: {
                  listingId: "l1",
                  listingTitle: "Furnished 3BHK Golf Edge",
                  senderName: "Priya",
                  messagePreview: "Hi, is the room still open?",
                },
                createdAt: "2026-12-28T10:00:00Z",
              },
            ];
      return new Response(
        JSON.stringify({
          data: {
            unreadNotifications: items.length,
            unreadChats: items.length,
            recentUnread: items,
          },
          meta: { requestId: `r-${pollNum}` },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    });

    render(<LiveNotificationsClient />);

    // First poll after 1.2s seeds initial state
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1300);
    });
    expect(pollNum).toBe(1);
    expect(screen.queryByRole("status")).toBeNull();

    // Second poll after 12s receives new live message -> toast + chime + browser Notification
    await act(async () => {
      await vi.advanceTimersByTimeAsync(12100);
    });

    expect(pollNum).toBeGreaterThanOrEqual(2);
    expect(screen.getByRole("status")).toBeDefined();
    expect(screen.getByText(/Priya • Furnished 3BHK Golf Edge/)).toBeDefined();
    expect(screen.getByText(/Hi, is the room still open\?/)).toBeDefined();
    expect(oscStartSpy).toHaveBeenCalledTimes(2);
    expect(notifCtorSpy).toHaveBeenCalledWith(
      "Priya • Furnished 3BHK Golf Edge",
      expect.objectContaining({ body: "Hi, is the room still open?" })
    );
  });
});
