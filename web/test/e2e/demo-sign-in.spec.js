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

const SESSION_EXPIRED = 'Your session has expired. Sign in again to carry on where you left off.';
const WELCOME_TITLE = "You're in demo mode";
const WELCOME_TEXT =
  'A school library, ready to use: a catalog already on the shelves, students already borrowing, some of them late. Add a book, lend it, take it back, place a hold. The demo does almost everything Booksnap does.';
const WELCOME_PILLS = [
  'Preschool & Primary libraries',
  'A year of loans',
  'Overdue loans to chase',
  'Holds waiting',
];
const RESET_LINE =
  'The demo is reset regularly. Book covers and the demo accounts cannot be changed.';
const DEMO_CHOICES = [
  {
    label: 'Administrator',
    description: 'Everything, including students and staff',
    other: 'Librarian',
  },
  { label: 'Librarian', description: 'Catalog, loans, returns and holds', other: 'Administrator' },
];

const welcome = page => page.getByRole('region', { name: WELCOME_TITLE, exact: true });
const welcomeTitle = page =>
  welcome(page).getByRole('heading', { level: 1, name: WELCOME_TITLE, exact: true });
const welcomeText = page => welcome(page).getByText(WELCOME_TEXT, { exact: true });
const accountChoice = page => page.getByRole('region', { name: 'Sign in as', exact: true });
const accountButton = (page, label) =>
  page.getByRole('button', { name: `Sign in as ${label}`, exact: true });
const signInCard = page => page.getByRole('region', { name: 'Sign in', exact: true });
const overviewHeading = page => page.getByRole('heading', { level: 1, name: 'Library overview' });
const usersLink = page => page.getByRole('link', { name: 'Users', exact: true });
const userName = page => page.locator('nav span.user-name');
const signInError = page => page.locator('login-view').getByRole('alert');

test.describe('demo mode', () => {
  test.use({ baseURL: `http://127.0.0.1:${DEMO_FRONTEND_PORT}` });

  test('feat-14: in demo mode, the sign-in screen welcomes the visitor and offers only the demo accounts', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/login');

    await expect(welcome(page)).toBeVisible();
    await expect(welcomeTitle(page)).toBeVisible();
    await expect(welcomeText(page)).toBeVisible();
    await Promise.all(
      WELCOME_PILLS.map(pill =>
        expect(welcome(page).getByText(pill, { exact: true })).toBeVisible(),
      ),
    );
    await expect(welcome(page).getByText(RESET_LINE, { exact: true })).toBeVisible();

    await expect(accountChoice(page)).toBeVisible();
    await Promise.all(
      DEMO_CHOICES.map(async ({ label, description, other }) => {
        const button = accountButton(page, label);
        await expect(button).toBeVisible();
        await expect(button).toContainText('Sign in →');
        const choice = accountChoice(page)
          .locator('*')
          .filter({ hasText: label })
          .filter({ hasText: description })
          .filter({ has: button })
          .filter({ hasNot: accountButton(page, other) });
        await expect(choice.first()).toBeVisible();
      }),
    );

    const text = await welcomeText(page).boundingBox();
    const choice = await accountChoice(page).boundingBox();
    expect(choice.x).toBeGreaterThanOrEqual(text.x + text.width);

    await expect(page.locator('#email')).toHaveCount(0);
    await expect(page.locator('#password')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toHaveCount(0);
    await Promise.all(
      DEMO_CREDENTIALS.map(credential => expect(page.getByText(credential)).toHaveCount(0)),
    );
  });

  test('feat-14: on a narrow screen, the demo welcome sits above the account choice', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 375, height: 800 });
    await page.goto('/login');

    await expect(welcomeTitle(page)).toBeInViewport();
    await expect(accountChoice(page)).toBeVisible();
    const text = await welcomeText(page).boundingBox();
    const choice = await accountChoice(page).boundingBox();
    expect(choice.y).toBeGreaterThanOrEqual(text.y + text.height);

    const { scrollWidth, clientWidth } = await page.evaluate(() => ({
      scrollWidth: document.documentElement.scrollWidth,
      clientWidth: document.documentElement.clientWidth,
    }));
    expect(scrollWidth).toBeLessThanOrEqual(clientWidth);
  });

  test('feat-14: in demo mode, an expired session is announced on the welcome screen', async ({
    page,
  }) => {
    await page.goto('/login');
    await accountButton(page, 'Librarian').click();
    await expect(page).toHaveURL(url => url.pathname === '/');
    await expect(overviewHeading(page)).toBeVisible();

    await page.context().clearCookies();
    await page.getByRole('link', { name: 'Catalog', exact: true }).click();

    await expect(page).toHaveURL(url => url.pathname === '/login');
    await expect(welcome(page)).toBeVisible();
    await expect(page.getByText(SESSION_EXPIRED)).toBeVisible();
    await expect(accountButton(page, 'Administrator')).toBeVisible();
    await expect(accountButton(page, 'Librarian')).toBeVisible();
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
    await expect(welcome(page)).toHaveCount(0);
  });
});

test('feat-12: outside demo mode, the sign-in screen shows no account', async ({ page }) => {
  const demoModeRead = page.waitForResponse(response =>
    new URL(response.url()).pathname.endsWith('/api/v1/demo-mode'),
  );
  await page.goto('/login');
  await expect(page.locator('#email')).toBeVisible();
  await demoModeRead;

  await expect(welcome(page)).toHaveCount(0);
  await expect(page.getByText('admin@example.com')).toHaveCount(0);
  await expect(page.getByText('booksnap-admin')).toHaveCount(0);
});

test('feat-14: outside demo mode, the sign-in screen shows the form and no demo welcome', async ({
  page,
}) => {
  const demoModeRead = page.waitForResponse(response =>
    new URL(response.url()).pathname.endsWith('/api/v1/demo-mode'),
  );
  await page.goto('/login');
  await demoModeRead;

  await expect(signInCard(page)).toBeVisible();
  await expect(page.locator('#email')).toBeVisible();
  await expect(page.locator('#password')).toBeVisible();
  await expect(welcome(page)).toHaveCount(0);
  await expect(page.getByRole('button', { name: /^Sign in as / })).toHaveCount(0);
});
