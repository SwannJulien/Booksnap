import { defineConfig, devices } from '@playwright/test';
import {
  BACKEND_PORT,
  DEMO_BACKEND_PORT,
  DEMO_E2E_DATABASE,
  DEMO_FRONTEND_PORT,
  E2E_DATABASE,
  FRONTEND_PORT,
  OPEN_LIBRARY_STUB_PORT,
  SCRIPTS_DIR,
} from './test/e2e/support/harness.js';

const backendOrigin = `http://127.0.0.1:${BACKEND_PORT}`;
const frontendOrigin = `http://127.0.0.1:${FRONTEND_PORT}`;
const demoBackendOrigin = `http://127.0.0.1:${DEMO_BACKEND_PORT}`;
const demoFrontendOrigin = `http://127.0.0.1:${DEMO_FRONTEND_PORT}`;
const openLibraryOrigin = `http://127.0.0.1:${OPEN_LIBRARY_STUB_PORT}`;
// No test, front or back, may depend on openlibrary.org being up: both backends ask the stub.
const openLibraryArg = `--booksnap.open-library.url=${openLibraryOrigin}`;

export default defineConfig({
  testDir: './test/e2e',
  testMatch: '**/*.spec.js',
  retries: 0,
  workers: 1,
  forbidOnly: true,
  globalSetup: './test/e2e/support/global-setup.js',
  reporter: [['list'], ['html', { open: 'never' }]],
  use: { baseURL: frontendOrigin, trace: 'retain-on-failure' },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: [
    // First, so it is already listening when either backend starts.
    {
      command: 'node test/e2e/support/open-library-stub.js',
      url: `${openLibraryOrigin}/__control/health`,
      reuseExistingServer: false,
    },
    {
      command: `bash ${SCRIPTS_DIR}run-e2e-backend.sh --database ${E2E_DATABASE}`,
      url: `${backendOrigin}/actuator/health`,
      env: {
        BOOKSNAP_E2E_BACKEND_PORT: String(BACKEND_PORT),
        BOOKSNAP_E2E_BACKEND_ARGS: openLibraryArg,
      },
      reuseExistingServer: false,
      timeout: 300_000,
      gracefulShutdown: { signal: 'SIGTERM', timeout: 10_000 },
      stderr: 'pipe',
    },
    {
      command: `npx vite --port ${FRONTEND_PORT} --strictPort`,
      url: `${frontendOrigin}/`,
      env: { BOOKSNAP_API_ORIGIN: backendOrigin, VITE_API_BASE_URL: '' },
      reuseExistingServer: false,
    },
    // Demo mode changes what every visitor sees, so it gets an instance of its own rather
    // than switching the one the other specs share. Declared after the first backend:
    // Playwright starts web servers one at a time, and the second mvnw then finds target/
    // already compiled instead of racing the first one for it.
    {
      command: `bash ${SCRIPTS_DIR}run-e2e-backend.sh --database ${DEMO_E2E_DATABASE}`,
      url: `${demoBackendOrigin}/actuator/health`,
      env: {
        BOOKSNAP_E2E_BACKEND_PORT: String(DEMO_BACKEND_PORT),
        BOOKSNAP_E2E_BACKEND_ARGS: `--booksnap.demo.enabled=true ${openLibraryArg}`,
      },
      reuseExistingServer: false,
      timeout: 300_000,
      gracefulShutdown: { signal: 'SIGTERM', timeout: 10_000 },
      stderr: 'pipe',
    },
    {
      command: `npx vite --port ${DEMO_FRONTEND_PORT} --strictPort`,
      url: `${demoFrontendOrigin}/`,
      env: { BOOKSNAP_API_ORIGIN: demoBackendOrigin, VITE_API_BASE_URL: '' },
      reuseExistingServer: false,
    },
  ],
});
