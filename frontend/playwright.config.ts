import { defineConfig, devices } from "@playwright/test";

const port = Number(process.env.PLAYWRIGHT_PORT || 3000);
const baseURL = process.env.PLAYWRIGHT_BASE_URL || `http://127.0.0.1:${port}`;
const apiUrl =
  process.env.E2E_LIVE_BACKEND === "true"
    ? process.env.E2E_API_URL || process.env.NEXT_PUBLIC_API_URL || "http://127.0.0.1:8080"
    : baseURL;

const startCommand =
  process.env.PLAYWRIGHT_PREBUILT === "true"
    ? `npm run start -- --hostname 127.0.0.1 --port ${port}`
    : `npm run build && npm run start -- --hostname 127.0.0.1 --port ${port}`;

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: 1,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    baseURL,
    trace: "on-first-retry",
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
  webServer: process.env.PLAYWRIGHT_SKIP_WEBSERVER
    ? undefined
    : {
        command: startCommand,
        url: baseURL,
        reuseExistingServer: false,
        timeout: 120_000,
        env: {
          ...process.env,
          NEXT_PUBLIC_API_URL: apiUrl,
        },
      },
});
