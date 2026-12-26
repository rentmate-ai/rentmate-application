import { expect, test } from "@playwright/test";

test.describe("RentMate AI Critical Journeys", () => {
  test("home page renders India search, navigation, and AI assistant CTA", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("heading", { name: "RentMate AI" })).toBeVisible();
    await expect(page.getByLabel("Location search")).toBeVisible();
    await expect(page.getByRole("link", { name: "Ask AI Assistant" })).toBeVisible();
  });

  test("search page, replacements page, and AI page render cleanly", async ({ page }) => {
    await page.goto("/search");
    await expect(page.getByRole("button", { name: "Search" })).toBeVisible();

    await page.goto("/replacements");
    await expect(
      page.getByRole("heading", { name: /Replacement & Flatmate Matching/i })
    ).toBeVisible();

    await page.goto("/ai");
    await expect(page.getByRole("heading", { name: "Ask RentMate AI" })).toBeVisible();
  });

  test("auth signup and login pages are accessible", async ({ page }) => {
    await page.goto("/auth/signup");
    await expect(page.getByRole("heading", { name: "Create your account" })).toBeVisible();

    await page.goto("/auth/login");
    await expect(page.getByRole("heading", { name: "Sign in to RentMate AI" })).toBeVisible();
  });
});
