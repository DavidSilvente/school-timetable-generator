import { defineConfig, devices } from '@playwright/test';

const baseURL = 'http://localhost:18080';

export default defineConfig({
  testDir: 'tests',
  // Room for two solves of up to 10 s each.
  timeout: 120_000,
  expect: { timeout: 30_000 },
  forbidOnly: !!process.env.CI,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: { baseURL, trace: 'retain-on-failure' },
  // Tall enough for the whole week: a mouse drag cannot reach outside the viewport.
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 1200 } } }],
  webServer: {
    command: 'docker compose -p timetable-e2e -f ../docker-compose.yml -f compose.e2e.yaml up --build',
    url: baseURL,
    // The first run builds the image.
    timeout: 900_000,
    gracefulShutdown: { signal: 'SIGINT', timeout: 60_000 },
  },
});
