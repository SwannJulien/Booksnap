import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';

const BAR_ENTRIES = ['Home', 'Catalog', 'Add Book', 'Scan QR Code', 'Borrowings'];
const MENU_ENTRIES = ['Archive', 'Users', 'Settings', 'Account'];

const accountToggle = page => page.getByRole('button', { name: 'Account menu', exact: true });
const navLink = (page, name) =>
  page.getByRole('navigation').getByRole('link', { name, exact: true });

test.describe('phone navigation', () => {
  test.use({ viewport: { width: 360, height: 740 } });

  test('the bar keeps the daily entries and gathers the rest behind the account menu', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.admin);

    await Promise.all(BAR_ENTRIES.map(name => expect(navLink(page, name)).toBeVisible()));
    await Promise.all(MENU_ENTRIES.map(name => expect(navLink(page, name)).toBeHidden()));
    await expect(page.getByRole('button', { name: 'Sign out' })).toBeHidden();
    await expect(accountToggle(page)).toHaveAttribute('aria-expanded', 'false');

    await accountToggle(page).click();

    await expect(accountToggle(page)).toHaveAttribute('aria-expanded', 'true');
    await expect(page.locator('nav .user-name')).toHaveText(ACCOUNTS.admin.fullName);
    await expect(page.locator('nav .user-email')).toHaveText(ACCOUNTS.admin.email);
    await Promise.all(MENU_ENTRIES.map(name => expect(navLink(page, name)).toBeInViewport()));
    await expect(page.getByRole('button', { name: 'Sign out' })).toBeInViewport();
  });

  test('choosing an entry of the account menu opens it and closes the menu', async ({ page }) => {
    await signIn(page, ACCOUNTS.librarian);

    await accountToggle(page).click();
    await navLink(page, 'Settings').click();

    await expect(page).toHaveURL(url => url.pathname === '/settings');
    await expect(navLink(page, 'Settings')).toBeHidden();
    await expect(accountToggle(page)).toHaveAttribute('aria-expanded', 'false');
  });

  test('Escape and a tap outside close the account menu', async ({ page }) => {
    await signIn(page, ACCOUNTS.user);

    await accountToggle(page).click();
    await expect(navLink(page, 'Account')).toBeVisible();
    await expect(navLink(page, 'Archive')).toHaveCount(0);
    await page.keyboard.press('Escape');
    await expect(navLink(page, 'Account')).toBeHidden();
    await expect(accountToggle(page)).toBeFocused();

    await accountToggle(page).click();
    await page.mouse.click(180, 100);
    await expect(navLink(page, 'Account')).toBeHidden();
  });
});
