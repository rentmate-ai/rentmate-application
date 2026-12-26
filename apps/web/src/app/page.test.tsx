import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import HomePage from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
}));

describe("HomePage", () => {
  it("renders India launch search input and brand heading", () => {
    render(<HomePage />);
    expect(screen.getByRole("heading", { name: "RentMate AI" })).toBeDefined();
    expect(screen.getByLabelText("Location search")).toBeDefined();
  });
});
