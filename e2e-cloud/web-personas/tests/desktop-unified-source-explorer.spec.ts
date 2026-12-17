// Persona: Alex — Desktop user comparing unified vs standalone Morphe sources (1440x900, en-US, dark)
import { test, expect, devices } from "@playwright/test";

test.use({
  ...devices["Desktop Chrome"],
  viewport: { width: 1440, height: 900 },
  locale: "en-US",
  colorScheme: "dark",
});

test("desktop-unified-source-explorer: exercises source mode selector, 101-patch catalog, preview modal, and install flow", async ({ page, baseURL }) => {
  const siteUrl = (baseURL || process.env.BASE_URL || "http://127.0.0.1:4173").replace(/\/?$/, "/");
  const pageErrors = [];
  const consoleErrors = [];
  page.on("pageerror", (err) => pageErrors.push(String(err)));
  page.on("console", (msg) => {
    if (msg.type() === "error") consoleErrors.push(msg.text());
  });

  await test.step("s1: Open unified showcase and verify hero, Morphe CTA, and brand images", async () => {
    await page.goto(siteUrl);
    await expect(page).toHaveTitle(/MJYOKE Morphe Patches/);
    await expect(page.getByRole("heading", { level: 1 })).toBeVisible();

    const cta = page.getByRole("link", { name: "Add unified source to Morphe" });
    await expect(cta).toBeVisible();
    await expect(cta).toHaveAttribute(
      "href",
      "https://morphe.software/add-source?github=mjyoke1111/mjyoke-morphe-patches&name=MJYOKE%20Morphe%20Patches"
    );

    const brokenImgs = await page.evaluate(() =>
      Array.from(document.querySelectorAll("img"))
        .filter((img) => img.complete && img.naturalWidth === 0)
        .map((img) => img.getAttribute("src"))
    );
    expect(brokenImgs, "All visible images should decode cleanly").toEqual([]);
  });

  await test.step("s2: Exercise Source mode selector across Unified (101), X Enhanced (79), and G Photos Ultimate (22)", async () => {
    const modeTabs = page.getByRole("tablist", { name: "Source mode selector" });
    const srcPath = page.locator("#src-path");
    const srcHome = page.locator("#src-home");

    await expect(srcPath).toContainText("github.com/mjyoke1111/mjyoke-morphe-patches");
    await expect(srcHome).toBeHidden();

    await modeTabs.getByRole("tab", { name: "X Enhanced standalone (79)" }).click();
    await expect(srcPath).toContainText("github.com/mjyoke1111/x-enhanced");
    await expect(srcHome).toBeVisible();

    await modeTabs.getByRole("tab", { name: "G Photos Ultimate standalone (22)" }).click();
    await expect(srcPath).toContainText("github.com/mjyoke1111/gphotos-ultimate");
    await expect(srcHome).toBeVisible();

    await modeTabs.getByRole("tab", { name: "Unified source (101)" }).click();
    await expect(srcPath).toContainText("github.com/mjyoke1111/mjyoke-morphe-patches");
    await expect(srcHome).toBeHidden();
  });

  await test.step("s3: Browse all 101 patches, filter app sets, test empty search state, and recover", async () => {
    const countEl = page.locator("#patch-count");
    await expect(countEl).toContainText("Showing 101 of 101 patches", { timeout: 15000 });

    const setTabs = page.getByRole("tablist", { name: "Patch set filter" });
    await setTabs.getByRole("tab", { name: "X Enhanced (79)" }).click();
    await expect(countEl).toContainText("Showing 79 of 101 patches");

    await setTabs.getByRole("tab", { name: "G Photos Ultimate (22)" }).click();
    await expect(countEl).toContainText("Showing 22 of 101 patches");

    await setTabs.getByRole("tab", { name: "All (101)" }).click();
    await expect(countEl).toContainText("Showing 101 of 101 patches");

    const search = page.locator("#patch-search");
    await search.fill("Storage Rescue");
    await expect(page.locator("#patch-list")).toContainText("Storage Rescue Planner");

    await search.fill("zzz-nonexistent-patch-query");
    await expect(countEl).toContainText("Showing 0 of 101 patches");
    await expect(page.getByText("No matching patches found.")).toBeVisible();

    await search.fill("");
    await expect(countEl).toContainText("Showing 101 of 101 patches");
  });

  await test.step("s4: Inspect architecture preview modal and close via button and Escape", async () => {
    await page.locator('[data-preview="poster"]').click();
    const modal = page.locator("#preview-modal");
    await expect(modal).toHaveAttribute("aria-hidden", "false");
    await expect(modal).toBeVisible();

    await page.locator("#modal-close").click();
    await expect(modal).toHaveAttribute("aria-hidden", "true");

    await page.locator('[data-preview="poster"]').click();
    await expect(modal).toHaveAttribute("aria-hidden", "false");
    await page.keyboard.press("Escape");
    await expect(modal).toHaveAttribute("aria-hidden", "true");
  });

  await test.step("s5: Verify release box hydration and copy-button feedback", async () => {
    const dlLink = page.locator("#rel-download");
    await expect(dlLink).toHaveAttribute("href", /patches-.*\.mpp$/);
    await expect(page.locator("#rel-tag")).toContainText(/^v\d+\.\d+\.\d+/);

    for (const id of ["#copy-stage-url", "#copy-url-btn", "#copy-verify-btn"]) {
      await page.locator(id).click();
      await expect(page.locator(id)).toContainText(/Copied|Copy manually/);
    }

    expect(pageErrors, "No uncaught page errors").toEqual([]);
    const nonExternalConsoleErrors = consoleErrors.filter(
      (e) => !e.includes("fonts.googleapis.com") && !e.includes("fonts.gstatic.com")
    );
    expect(nonExternalConsoleErrors, "No runtime console errors").toEqual([]);
  });
});
