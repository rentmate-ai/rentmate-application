import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import ForgotPasswordPage from "./page";
import ResetPasswordPage from "../reset-password/page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
  useSearchParams: () => new URLSearchParams("token=reset-token-abc"),
}));

describe("ForgotPasswordPage and ResetPasswordPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it("submits forgot-password request and shows confirmation", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          data: {
            message: "If an account exists for that email, we have sent password reset instructions.",
          },
          meta: { requestId: "req-fp" },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      )
    );

    render(<ForgotPasswordPage />);

    fireEvent.change(screen.getByLabelText("Email address"), {
      target: { value: "priya@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(
        screen.getByText(/If an account exists for that email, we have sent password reset instructions/i)
      ).toBeDefined();
    });
    expect(fetchSpy).toHaveBeenCalledTimes(1);
    const [url, init] = fetchSpy.mock.calls[0];
    expect(String(url)).toContain("/api/v1/auth/forgot-password");
    expect(JSON.parse(String(init?.body))).toEqual({ email: "priya@example.com" });
  });

  it("validates matching passwords and submits reset-password token", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          data: { message: "Password updated successfully. You can now sign in." },
          meta: { requestId: "req-rp" },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      )
    );

    render(<ResetPasswordPage />);

    fireEvent.change(screen.getByLabelText("New Password"), {
      target: { value: "StrongPass#2026" },
    });
    fireEvent.change(screen.getByLabelText("Confirm New Password"), {
      target: { value: "Mismatch#123" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Update Password/i }));

    await waitFor(() => {
      expect(screen.getByText(/Passwords do not match/i)).toBeDefined();
    });
    expect(fetchSpy).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("Confirm New Password"), {
      target: { value: "StrongPass#2026" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Update Password/i }));

    await waitFor(() => {
      expect(screen.getByText(/Password updated successfully/i)).toBeDefined();
    });
    const [url, init] = fetchSpy.mock.calls[0];
    expect(String(url)).toContain("/api/v1/auth/reset-password");
    expect(JSON.parse(String(init?.body))).toEqual({
      token: "reset-token-abc",
      newPassword: "StrongPass#2026",
    });
  });
});
