import { expect, test, type Locator, type Page } from "@playwright/test";
import { setupApi } from "./support/mockApi";

const ADMIN_USERNAME = process.env.E2E_ADMIN_USERNAME || "admin";
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD || "admin123";

function fieldByLabel(container: Locator, label: string): Locator {
  return container
    .locator("label", { hasText: new RegExp(`^${label}$`) })
    .locator("..")
    .locator("input, select");
}

async function openLoginPage(page: Page): Promise<void> {
  await page.goto("/login", { waitUntil: "domcontentloaded" });
  await page.waitForFunction(() => {
    const form = document.querySelector("form");
    return Boolean(form && Object.keys(form).some((key) => key.startsWith("__reactProps")));
  });
}

async function signInAsAdmin(page: Page): Promise<void> {
  await openLoginPage(page);
  await page.getByPlaceholder("Enter username").fill(ADMIN_USERNAME);
  await page.getByPlaceholder("Enter password").fill(ADMIN_PASSWORD);
  await page.getByRole("button", { name: "Sign In" }).click();
  await expect(page).toHaveURL("/");
  await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible();
  await expect(page.getByRole("link", { name: /Total Products/ })).not.toContainText("—");
}

test.describe("Inventory Manager E2E Flows", () => {
  test.beforeEach(async ({ page }) => {
    await setupApi(page);
  });

  test("login: rejects invalid credentials and signs in valid user to dashboard", async ({ page }) => {
    await openLoginPage(page);
    await page.getByPlaceholder("Enter username").fill(ADMIN_USERNAME);
    await page.getByPlaceholder("Enter password").fill("wrong-password");
    await page.getByRole("button", { name: "Sign In" }).click();

    await expect(page.getByText("Invalid username or password")).toBeVisible();
    await expect(page).toHaveURL("/login");

    await page.getByPlaceholder("Enter password").fill(ADMIN_PASSWORD);
    await page.getByRole("button", { name: "Sign In" }).click();

    await expect(page).toHaveURL("/");
    await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible();
    await expect(page.getByText("Total Products")).toBeVisible();
  });

  test("product creation: creates a new product via modal and shows it in the table", async ({ page }) => {
    await signInAsAdmin(page);

    await page.getByRole("navigation").getByRole("link", { name: "Products", exact: true }).click();
    await expect(page).toHaveURL("/products");
    await expect(page.getByRole("heading", { name: "Products" })).toBeVisible();

    await page.getByRole("button", { name: "New Product" }).click();
    const modal = page.locator("div.fixed").filter({ hasText: "Create Product" });
    await expect(modal).toBeVisible();

    const uniqueSuffix = Date.now().toString().slice(-5);
    const productName = `USB-C Hub ${uniqueSuffix}`;
    const productSku = `SKU-HUB-${uniqueSuffix}`;

    await fieldByLabel(modal, "Name").fill(productName);
    await fieldByLabel(modal, "SKU").fill(productSku);
    await fieldByLabel(modal, "Price").fill("89.50");
    await fieldByLabel(modal, "Stock").fill("14");
    await fieldByLabel(modal, "Category").selectOption({ index: 1 });

    await modal.getByRole("button", { name: "Save" }).click();
    await expect(modal).toBeHidden();

    const row = page.locator("tbody tr", { hasText: productSku });
    await expect(row).toBeVisible();
    await expect(row).toContainText(productName);
    await expect(row).toContainText("$89.50");
    await expect(row).toContainText("14");
  });

  test("order placement: places a new order and updates estimated total and product stock", async ({ page }) => {
    await signInAsAdmin(page);

    await page.getByRole("navigation").getByRole("link", { name: "Orders", exact: true }).click();
    await expect(page).toHaveURL("/orders");

    await page.getByRole("button", { name: "Place Order" }).click();
    const modal = page.locator("div.fixed").filter({ hasText: "Place New Order" });
    await expect(modal).toBeVisible();

    const firstOptionText = await modal.locator("select option").nth(1).textContent();
    expect(firstOptionText).toContain("Mechanical Keyboard");
    await modal.locator("select").selectOption({ index: 1 });
    await modal.locator('input[type="number"]').fill("3");
    await expect(modal.getByText("Estimated Total: $360.00")).toBeVisible();

    await modal.getByRole("button", { name: "Submit Order" }).click();
    await expect(modal).toBeHidden();

    const orderCard = page.locator("div.rounded-xl.border", { hasText: "Mechanical Keyboard" }).first();
    await expect(orderCard).toBeVisible();
    await expect(orderCard).toContainText("PENDING");
    await expect(orderCard).toContainText("$360.00");
    await expect(orderCard).toContainText("SKU-KB-001");

    // Re-opening Place Order modal immediately reflects updated stock without reloading
    await page.getByRole("button", { name: "Place Order" }).click();
    await expect(modal.locator("select option").nth(1)).toContainText("stock: 7");
    await modal.getByRole("button", { name: "Cancel" }).click();

    await page.getByRole("navigation").getByRole("link", { name: "Products", exact: true }).click();
    await expect(page).toHaveURL("/products");
    await expect(page.getByRole("heading", { name: "Products" })).toBeVisible();
    const productRow = page
      .locator("tbody tr")
      .filter({ hasText: "SKU-KB-001" })
      .filter({ visible: true });
    await expect(productRow).toContainText("7");
  });

  test("order cancellation: cancels a PENDING order and restores product stock", async ({ page }) => {
    await signInAsAdmin(page);

    await page.getByRole("navigation").getByRole("link", { name: "Orders", exact: true }).click();
    await expect(page).toHaveURL("/orders");

    await page.getByRole("button", { name: "Place Order" }).click();
    const modal = page.locator("div.fixed").filter({ hasText: "Place New Order" });
    await modal.locator("select").selectOption({ index: 1 });
    await modal.locator('input[type="number"]').fill("2");
    await modal.getByRole("button", { name: "Submit Order" }).click();
    await expect(modal).toBeHidden();

    const orderCard = page.locator("div.rounded-xl.border", { hasText: "Mechanical Keyboard" }).first();
    await expect(orderCard).toContainText("PENDING");
    await expect(orderCard).toContainText("$240.00");

    page.once("dialog", (dialog) => dialog.accept());
    await orderCard.getByRole("button", { name: "Cancel" }).click();

    await expect(orderCard).toContainText("CANCELLED");
    await expect(orderCard.getByRole("button", { name: "Cancel" })).toBeHidden();

    await page.getByRole("navigation").getByRole("link", { name: "Products", exact: true }).click();
    await expect(page).toHaveURL("/products");
    await expect(page.getByRole("heading", { name: "Products" })).toBeVisible();
    const productRow = page
      .locator("tbody tr")
      .filter({ hasText: "SKU-KB-001" })
      .filter({ visible: true });
    await expect(productRow).toContainText("10");
  });

  test("dashboard analytics: updates revenue trend, status breakdown, and top products after placing order", async ({ page }) => {
    await signInAsAdmin(page);

    await expect(page.getByText("Inventory Value")).toBeVisible();
    await expect(page.getByText("$1,460.00")).toBeVisible();

    // Place an order for 2 Mechanical Keyboards ($240.00)
    await page.getByRole("navigation").getByRole("link", { name: "Orders", exact: true }).click();
    await expect(page).toHaveURL("/orders");
    await page.getByRole("button", { name: "Place Order" }).click();
    const modal = page.locator("div.fixed").filter({ hasText: "Place New Order" });
    await modal.locator("select").selectOption({ index: 1 });
    await modal.locator('input[type="number"]').fill("2");
    await modal.getByRole("button", { name: "Submit Order" }).click();
    await expect(modal).toBeHidden();

    // Return to Dashboard and verify live analytics & 7D/30D window switcher
    await page.getByRole("navigation").getByRole("link", { name: "Dashboard", exact: true }).click();
    await expect(page).toHaveURL("/");
    await expect(page.getByRole("heading", { name: "Revenue Trend (Last 14 Days)" })).toBeVisible();
    await expect(page.getByRole("link", { name: /Net Revenue/ })).toContainText("$240.00");
    await expect(page.getByText("Top-Selling Products")).toBeVisible();
    await expect(page.getByText("2 units")).toBeVisible();

    await page.getByRole("group", { name: "Analytics time window" }).getByRole("button", { name: "7D" }).click();
    await expect(page.getByRole("heading", { name: "Revenue Trend (Last 7 Days)" })).toBeVisible();
  });

  test("product image upload: uploads PNG thumbnail, renders it in products and orders, and removes it on edit", async ({
    page,
  }) => {
    await signInAsAdmin(page);

    await page.getByRole("navigation").getByRole("link", { name: "Products", exact: true }).click();
    await expect(page).toHaveURL("/products");

    await page.getByRole("button", { name: "New Product" }).click();
    const createModal = page.locator("div.fixed").filter({ hasText: "Create Product" });
    await expect(createModal).toBeVisible();

    const pngBuffer = Buffer.from(
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
      "base64"
    );
    await createModal.getByLabel("Product image file").setInputFiles({
      name: "webcam-thumb.png",
      mimeType: "image/png",
      buffer: pngBuffer,
    });
    await expect(createModal.getByText(/webcam-thumb\.png/)).toBeVisible();

    await fieldByLabel(createModal, "Name").fill("4K Studio Webcam");
    await fieldByLabel(createModal, "SKU").fill("SKU-CAM-4K");
    await fieldByLabel(createModal, "Price").fill("149.00");
    await fieldByLabel(createModal, "Stock").fill("12");
    await fieldByLabel(createModal, "Category").selectOption({ index: 1 });

    await createModal.getByRole("button", { name: "Save" }).click();
    await expect(createModal).toBeHidden();

    const productRow = page
      .locator("tbody tr")
      .filter({ hasText: "SKU-CAM-4K" })
      .filter({ visible: true });
    const rowImg = productRow.locator("img");
    await expect(rowImg).toBeVisible();
    await expect
      .poll(async () => rowImg.evaluate((el: HTMLImageElement) => el.naturalWidth))
      .toBeGreaterThan(0);

    // Place an order for the new product and verify thumbnail appears in order items
    await page.getByRole("navigation").getByRole("link", { name: "Orders", exact: true }).click();
    await expect(page).toHaveURL("/orders");
    await page.getByRole("button", { name: "Place Order" }).click();
    const orderModal = page.locator("div.fixed").filter({ hasText: "Place New Order" });
    await orderModal.locator("select").selectOption({ label: "4K Studio Webcam ($149.00 — stock: 12)" });
    await orderModal.locator('input[type="number"]').fill("1");
    await orderModal.getByRole("button", { name: "Submit Order" }).click();
    await expect(orderModal).toBeHidden();

    const orderCard = page.locator("div.rounded-xl.border", { hasText: "4K Studio Webcam" }).first();
    await expect(orderCard.locator("img")).toBeVisible();

    // Remove the product image from Edit Product modal
    await page.getByRole("navigation").getByRole("link", { name: "Products", exact: true }).click();
    await expect(page).toHaveURL("/products");
    const updatedRow = page
      .locator("tbody tr")
      .filter({ hasText: "SKU-CAM-4K" })
      .filter({ visible: true });
    await updatedRow.getByTitle("Edit").click();

    const editModal = page.locator("div.fixed").filter({ hasText: "Edit Product" });
    await expect(editModal).toBeVisible();
    await editModal.getByRole("button", { name: "Remove Image" }).click();
    await editModal.getByRole("button", { name: "Save" }).click();
    await expect(editModal).toBeHidden();

    await expect(updatedRow.locator("img")).toHaveCount(0);
  });

  test("low-stock alerts: records alert when order crosses threshold and sends test alert from /alerts", async ({
    page,
  }) => {
    await signInAsAdmin(page);

    // Order 6 Mechanical Keyboards (10 -> 4, crossing default threshold 5)
    await page.getByRole("navigation").getByRole("link", { name: "Orders", exact: true }).click();
    await expect(page).toHaveURL("/orders");
    await page.getByRole("button", { name: "Place Order" }).click();
    const orderModal = page.locator("div.fixed").filter({ hasText: "Place New Order" });
    await orderModal.locator("select").selectOption({ index: 1 });
    await orderModal.locator('input[type="number"]').fill("6");
    await orderModal.getByRole("button", { name: "Submit Order" }).click();
    await expect(orderModal).toBeHidden();

    // Verify alert appears on /alerts
    await page.getByRole("navigation").getByRole("link", { name: "Alerts", exact: true }).click();
    await expect(page).toHaveURL("/alerts");
    await expect(page.getByRole("heading", { name: "Low-Stock Alerts & Webhooks" })).toBeVisible();

    const saleAlertRow = page.locator("tbody tr", { hasText: "SKU-KB-001" }).filter({ visible: true });
    await expect(saleAlertRow).toContainText("SALE");
    await expect(saleAlertRow).toContainText("LOGGED");

    // Trigger test alert
    await page.getByRole("button", { name: "Send Test Alert" }).click();
    await expect(page.getByText(/Test alert recorded/)).toBeVisible();
    const testRow = page.locator("tbody tr", { hasText: "SKU-ALERT-TEST" }).filter({ visible: true });
    await expect(testRow).toBeVisible();
    await expect(testRow).toContainText("SKIPPED");

    // Update email recipient scope & save a webhook URL (verifying raw secret token is masked and input clears)
    await page.getByPlaceholder("https://discord.com/api/webhooks/...").fill(
      "https://discord.com/api/webhooks/100/TOP_SECRET_TOKEN_7890"
    );
    await page.getByLabel("Email Recipients").selectOption("STAFF");
    await page.getByRole("button", { name: "Save Settings" }).click();
    await expect(page.getByText("Low-stock alert settings saved.")).toBeVisible();
    await expect(page.getByText(/2 recipients/)).toBeVisible();
    await expect(page.getByText("Webhook Active (https://discord.com/••••7890)")).toBeVisible();
    await expect(page.locator('input[type="password"]')).toHaveValue("");
  });
});
