import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import LoginPage from "./page";

const pushMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: pushMock }),
}));

describe("LoginPage Google Sign-In", () => {
  beforeEach(() => {
    window.localStorage.clear();
    pushMock.mockReset();
  });

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    delete window.google;
  });

  it("initializes Google Sign-In when configured and exchanges Google credential for RentMate session", async () => {
    let capturedCallback: ((res: { credential?: string }) => void) | null = null;
    window.google = {
      accounts: {
        id: {
          initialize: vi.fn((cfg) => {
            capturedCallback = cfg.callback;
          }),
          renderButton: vi.fn((el) => {
            el.innerHTML = "<button type='button'>Google Button</button>";
          }),
        },
      },
    };

    const fetchSpy = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.includes("/api/v1/auth/google/config")) {
        return new Response(
          JSON.stringify({
            data: { enabled: true, clientId: "google-test-client.apps.googleusercontent.com" },
            meta: { requestId: "r-cfg" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url.includes("/api/v1/auth/google")) {
        return new Response(
          JSON.stringify({
            data: {
              accessToken: "jwt-acc",
              refreshToken: "ref-tok",
              tokenType: "Bearer",
              expiresInSeconds: 900,
              user: {
                id: "u-g1",
                email: "priya@gmail.com",
                displayName: "Priya",
                status: "ACTIVE",
                roles: ["SEEKER"],
                emailVerified: true,
                countryCode: "IN",
              },
            },
            meta: { requestId: "r-g" },
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      return new Response(JSON.stringify({ data: {} }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    });

    render(<LoginPage />);

    await waitFor(() => {
      expect(capturedCallback).not.toBeNull();
      expect(
        screen.getByRole("button", { name: /Popup blocked\? Continue with Google in this tab/i })
      ).toBeDefined();
      expect(
        screen.getByRole("link", { name: /Forgot password\?/i }).getAttribute("href")
      ).toBe("/auth/forgot-password");
    });

    capturedCallback!({ credential: "google-id-token-xyz" });

    await waitFor(() => {
      expect(pushMock).toHaveBeenCalledWith("/my-listings");
    });

    const postCall = fetchSpy.mock.calls.find(
      ([u, init]) =>
        typeof u === "string" && u.endsWith("/api/v1/auth/google") && init?.method === "POST"
    );
    expect(postCall).toBeDefined();
    expect(window.localStorage.getItem("rentmate_access_token")).toBe("jwt-acc");
  });
});
