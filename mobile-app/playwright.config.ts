import { defineConfig } from '@playwright/test';
export default defineConfig({
  testDir: './e2e',
  use: { channel: process.env['PLAYWRIGHT_CHANNEL'] || 'chromium', trace: 'off' },
  expect: { timeout: 15000 },
  workers: 1,
  reporter: 'line',
});
