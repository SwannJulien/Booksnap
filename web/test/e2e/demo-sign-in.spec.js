import { test, expect } from '@playwright/test';
import { queryE2eDb } from './support/e2e-db.js';
import { DEMO_E2E_DATABASE, DEMO_FRONTEND_PORT } from './support/harness.js';

const INVALID_CREDENTIALS = 'Email or password is incorrect.';

const DEMO_CREDENTIALS = [
  'admin@example.com',
  'booksnap-admin',
  'librarian@example.com',
  'booksnap-librarian',
];

const demoCard = page => page.getByRole('region', { name: "You're in demo mode", exact: true });
const signInCard = page => page.getByRole('region', { name: 'Sign in', exact: true });
const demoAccount = (page, label) =>
  demoCard(page)
    .getByRole('listitem')
    .filter({ has: page.getByText(label, { exact: true }) });
const overviewHeading = page => page.getByRole('heading', { level: 1, name: 'Library overview' });
const usersLink = page => page.getByRole('link', { name: 'Users', exact: true });
const userName = page => page.locator('nav span.user-name');
const signInError = page => page.locator('login-view').getByRole('alert');

test.describe('demo mode', () => {
  test.use({ baseURL: `http://127.0.0.1:${DEMO_FRONTEND_PORT}` });

  test('feat-12: in demo mode, the sign-in screen shows both demo accounts in a card of its own', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/login');

    await expect(demoCard(page)).toBeVisible();
    await expect(signInCard(page)).toBeVisible();
    await expect(signInCard(page).getByRole('button', { name: /^Sign in as / })).toHaveCount(0);
    const signIn = await signInCard(page).boundingBox();
    const demo = await demoCard(page).boundingBox();
    expect(demo.x).toBeGreaterThanOrEqual(signIn.x + signIn.width);
    expect(demo.y).toBeLessThan(signIn.y + signIn.height);
    expect(signIn.y).toBeLessThan(demo.y + demo.height);

    await expect(demoCard(page)).toContainText('Choose the account to sign in with.');

    const admin = demoAccount(page, 'Administrator');
    await expect(admin).toHaveCount(1);
    await expect(admin.getByRole('button', { name: 'Sign in as Administrator' })).toBeVisible();

    const librarian = demoAccount(page, 'Librarian');
    await expect(librarian).toHaveCount(1);
    await expect(librarian.getByRole('button', { name: 'Sign in as Librarian' })).toBeVisible();

    const cardText = await demoCard(page).innerText();
    expect(DEMO_CREDENTIALS.filter(credential => cardText.includes(credential))).toEqual([]);
  });

  test('feat-12: on a narrow screen, the demo accounts card sits above the sign-in card', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    await page.goto('/login');

    await expect(demoCard(page)).toBeVisible();
    await expect(signInCard(page)).toBeVisible();
    await expect(demoCard(page)).toBeInViewport();
    const signIn = await signInCard(page).boundingBox();
    const demo = await demoCard(page).boundingBox();
    expect(demo.y + demo.height).toBeLessThan(signIn.y);
  });

  test("feat-12: a demo account's button signs the visitor in to that account", async ({
    page,
  }) => {
    await page.goto('/login');
    await page.getByRole('button', { name: 'Sign in as Librarian' }).click();

    await expect(page).toHaveURL(url => url.pathname === '/');
    await expect(overviewHeading(page)).toBeVisible();
    await expect(userName(page)).toHaveText('Demo Librarian');
    await expect(usersLink(page)).toHaveCount(0);
  });

  test("feat-12: the demo administrator's button signs in as an administrator", async ({
    page,
  }) => {
    await page.goto('/login');
    await page.getByRole('button', { name: 'Sign in as Administrator' }).click();

    await expect(page).toHaveURL(url => url.pathname === '/');
    await expect(overviewHeading(page)).toBeVisible();
    await expect(usersLink(page)).toBeVisible();
  });

  test('feat-12: a demo account missing from the database gives the usual sign-in error', async ({
    page,
  }) => {
    queryE2eDb(
      "UPDATE users SET email = 'absent-librarian@example.com' WHERE email = 'librarian@example.com'",
      DEMO_E2E_DATABASE,
    );
    try {
      await page.goto('/login');
      await page.getByRole('button', { name: 'Sign in as Librarian' }).click();

      await expect(signInError(page)).toHaveText(INVALID_CREDENTIALS);
      await expect(page).toHaveURL(url => url.pathname === '/login');
    } finally {
      queryE2eDb(
        "UPDATE users SET email = 'librarian@example.com' WHERE email = 'absent-librarian@example.com'",
        DEMO_E2E_DATABASE,
      );
    }
  });

  test('the sign-in screen shows no demo account when the demo mode cannot be read', async ({
    page,
  }) => {
    let demoModeAborted;
    const aborted = new Promise(resolve => {
      demoModeAborted = resolve;
    });
    await page.route('**/api/v1/demo-mode', async route => {
      await route.abort();
      demoModeAborted();
    });

    await page.goto('/login');
    await aborted;

    await expect(page.locator('#email')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
    await expect(demoCard(page)).toHaveCount(0);
  });
});

test('feat-12: outside demo mode, the sign-in screen shows no account', async ({ page }) => {
  const demoModeRead = page.waitForResponse(response =>
    new URL(response.url()).pathname.endsWith('/api/v1/demo-mode'),
  );
  await page.goto('/login');
  await expect(page.locator('#email')).toBeVisible();
  await demoModeRead;

  await expect(demoCard(page)).toHaveCount(0);
  await expect(page.getByText('admin@example.com')).toHaveCount(0);
  await expect(page.getByText('booksnap-admin')).toHaveCount(0);
});
