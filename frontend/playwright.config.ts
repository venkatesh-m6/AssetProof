import { defineConfig, devices } from '@playwright/test';

// End-to-end tests run against a running stack (backend + database + frontend).
// Start it first (see README), then:  E2E_BASE_URL=http://localhost:5173 npm run e2e
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  retries: 0,
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5173',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'] } },
  ],
});
