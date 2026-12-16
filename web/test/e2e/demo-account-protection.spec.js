import { test, expect } from '@playwright/test';
import { queryE2eDb } from './support/e2e-db.js';
import { DEMO_E2E_DATABASE, DEMO_FRONTEND_PORT } from './support/harness.js';

const ADMIN_EMAIL = 'admin@example.com';
const LIBRARIAN_EMAIL = 'librarian@example.com';
const LIBRARIAN_PASSWORD = 'booksnap-librarian';
const REFUSAL = 'Demo accounts cannot be changed.';

const demoDb = sql => queryE2eDb(sql, DEMO_E2E_DATABASE);

const ids = {};
const saved = {};

test.beforeAll(() => {
  const idOf = email => Number(demoDb(`SELECT id FROM users WHERE email = '${email}'`));
  ids.admin = idOf(ADMIN_EMAIL);
  ids.librarian = idOf(LIBRARIAN_EMAIL);
});

test.beforeEach(() => {
  saved.librarianLastLogin = demoDb(
    `SELECT coalesce(last_login::text, '') FROM users WHERE id = ${ids.librarian}`,
  );
  saved.librarianPasswordHash = demoDb(
    `SELECT password_hash FROM auth_identity WHERE user_id = ${ids.librarian} AND provider = 'local'`,
  );
});

// booksnap_e2e_demo is shared with demo-sign-in.spec.js: put the demo accounts back, recreating
// Demo Librarian if needed, even when the protection is missing.
test.afterEach(() => {
  const lastLogin = saved.librarianLastLogin ? `'${saved.librarianLastLogin}'` : 'NULL';
  demoDb(
    `INSERT INTO users (id, first_name, last_name, email, genre, role) OVERRIDING SYSTEM VALUE SELECT ${ids.librarian}, 'Demo', 'Librarian', '${LIBRARIAN_EMAIL}', 'male', 'librarian' WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = ${ids.librarian}); INSERT INTO auth_identity (user_id, provider, password_hash) SELECT ${ids.librarian}, 'local', '${saved.librarianPasswordHash}' WHERE NOT EXISTS (SELECT 1 FROM auth_identity WHERE user_id = ${ids.librarian}); UPDATE auth_identity SET password_hash = '${saved.librarianPasswordHash}' WHERE user_id = ${ids.librarian} AND provider = 'local'; UPDATE users SET email = '${LIBRARIAN_EMAIL}', first_name = 'Demo', last_name = 'Librarian', role = 'librarian', is_active = true, last_login = ${lastLogin} WHERE id = ${ids.librarian}; UPDATE users SET email = '${ADMIN_EMAIL}', first_name = 'Demo', last_name = 'Administrator', role = 'admin', is_active = true WHERE id = ${ids.admin}`,
  );
});

const userName = page => page.locator('nav span.user-name');
const searchBox = page => page.getByRole('searchbox', { name: 'Search by name or email' });
const accountRows = (page, email) =>
  page.locator('users-view').locator('tr:has(td)').filter({ hasText: email });
const statusCell = row => row.locator('td').nth(3);
const menuItem = (page, name) => page.getByRole('menuitem', { name, exact: true });
const modalButton = (modal, name) => modal.getByRole('button', { name, exact: true });
const modalError = modal => modal.locator('error-message-bks.form-error').getByRole('alert');

const accountModal = page => page.locator('account-modal-bks');
const roleModal = page => page.locator('role-modal-bks');
const deactivateModal = page => page.locator('deactivate-modal-bks');
const deleteModal = page => page.locator('delete-account-modal-bks');

async function signInAs(page, label) {
  await page.goto('/login');
  await page.getByRole('button', { name: `Sign in as ${label}` }).click();
  await page.waitForURL(url => url.pathname !== '/login');
}

async function signOut(page) {
  await page.getByRole('button', { name: 'Sign out' }).click();
  await page.waitForURL(url => url.pathname === '/login');
}

async function openUsersAsDemoAdmin(page) {
  await signInAs(page, 'Administrator');
  await page.goto('/users');
}

async function findAccountRow(page, email) {
  await searchBox(page).fill(email);
  const row = accountRows(page, email);
  await expect(row).toHaveCount(1);
  return row;
}

async function openRowMenu(page, email) {
  const row = await findAccountRow(page, email);
  await row.getByRole('button', { name: 'More actions' }).click();
  return row;
}

async function chooseRowAction(page, email, action) {
  await openRowMenu(page, email);
  await menuItem(page, action).click();
}

async function expectSignedInAsDemoLibrarian(page) {
  await signInAs(page, 'Librarian');
  await expect(page).toHaveURL(url => url.pathname === '/');
  await expect(userName(page)).toHaveText('Demo Librarian');
}

test.describe('demo mode', () => {
  test.use({ baseURL: `http://127.0.0.1:${DEMO_FRONTEND_PORT}` });

  test('feat-12: in demo mode, a demo account cannot change its password', async ({ page }) => {
    await signInAs(page, 'Librarian');
    await page.goto('/account');

    const replacement = 'a-brand-new-password';
    await page.locator('#currentPassword').fill(LIBRARIAN_PASSWORD);
    await page.locator('#newPassword').fill(replacement);
    await page.locator('#confirmPassword').fill(replacement);
    await page.getByRole('button', { name: 'Change password', exact: true }).click();

    await expect(
      page.locator('account-view error-message-bks.error').getByRole('alert'),
    ).toHaveText(REFUSAL);

    await signOut(page);
    await expectSignedInAsDemoLibrarian(page);
  });

  test('feat-12: in demo mode, an administrator cannot edit a demo account', async ({ page }) => {
    await openUsersAsDemoAdmin(page);
    await chooseRowAction(page, LIBRARIAN_EMAIL, 'Edit');

    const modal = accountModal(page);
    await modal.getByLabel('Email', { exact: true }).fill('someone@example.com');
    await modalButton(modal, 'Save').click();

    await expect(modalError(modal)).toHaveText(REFUSAL);
    expect(demoDb(`SELECT email FROM users WHERE id = ${ids.librarian}`)).toBe(LIBRARIAN_EMAIL);
  });

  test('feat-12: in demo mode, the demo administrator cannot edit their own account', async ({
    page,
  }) => {
    await openUsersAsDemoAdmin(page);
    await chooseRowAction(page, ADMIN_EMAIL, 'Edit');

    const modal = accountModal(page);
    await modal.getByLabel('First name', { exact: true }).fill('Visitor');
    await modalButton(modal, 'Save').click();

    await expect(modalError(modal)).toHaveText(REFUSAL);
    expect(demoDb(`SELECT first_name || ' ' || last_name FROM users WHERE id = ${ids.admin}`)).toBe(
      'Demo Administrator',
    );
    await page.reload();
    const row = await findAccountRow(page, ADMIN_EMAIL);
    await expect(row.locator('td').nth(0)).toHaveText('Demo Administrator');
  });

  test("feat-12: in demo mode, a demo account's role cannot be changed", async ({ page }) => {
    await openUsersAsDemoAdmin(page);
    await chooseRowAction(page, LIBRARIAN_EMAIL, 'Change role');

    const modal = roleModal(page);
    await modal.getByLabel('Role', { exact: true }).selectOption({ label: 'Admin' });
    await modalButton(modal, 'Change role').click();

    await expect(modalError(modal)).toHaveText(REFUSAL);
    expect(demoDb(`SELECT role FROM users WHERE id = ${ids.librarian}`)).toBe('librarian');
  });

  test('feat-12: in demo mode, a demo account cannot be deactivated', async ({ page }) => {
    await openUsersAsDemoAdmin(page);
    await chooseRowAction(page, LIBRARIAN_EMAIL, 'Deactivate');

    const modal = deactivateModal(page);
    await modalButton(modal, 'Deactivate').click();

    await expect(modalError(modal)).toHaveText(REFUSAL);
    await page.reload();
    const row = await findAccountRow(page, LIBRARIAN_EMAIL);
    await expect(statusCell(row)).toHaveText('Active');

    await signOut(page);
    await expectSignedInAsDemoLibrarian(page);
  });

  test('feat-12: in demo mode, a demo account that has never signed in cannot be deleted', async ({
    page,
  }) => {
    // Other demo-mode specs sign in as Demo Librarian; "Delete" is only offered on an unused account.
    demoDb(`UPDATE users SET last_login = NULL WHERE id = ${ids.librarian}`);

    await openUsersAsDemoAdmin(page);
    await openRowMenu(page, LIBRARIAN_EMAIL);
    await expect(menuItem(page, 'Delete')).toBeVisible();
    await menuItem(page, 'Delete').click();

    const modal = deleteModal(page);
    await modalButton(modal, 'Delete').click();

    await expect(modalError(modal)).toHaveText(REFUSAL);
    expect(demoDb(`SELECT count(*) FROM users WHERE email = '${LIBRARIAN_EMAIL}'`)).toBe('1');
  });
});
