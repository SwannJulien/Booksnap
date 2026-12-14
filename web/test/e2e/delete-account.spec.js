import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { queryE2eDb } from './support/e2e-db.js';
import {
  borrowAndReturn,
  createBook,
  csrfToken,
} from './support/lifecycle-fixtures.js';
import { signIn } from './support/sign-in.js';

const LEA_EMAIL = 'lea.moreau@example.com';
const PAUL_EMAIL = 'paul.girard@example.com';
const CREATED_EMAILS = [LEA_EMAIL, PAUL_EMAIL];
const BOB_EMAIL = ACCOUNTS.librarian.email;
const CLARA_EMAIL = ACCOUNTS.user.email;
const DANIEL_EMAIL = 'daniel.smith@example.com';

const INVALID_CREDENTIALS = 'Email or password is incorrect.';
const LEA_NEVER_USED =
  'Léa Moreau has never been used. The account will be removed for good.';

const fixture = {};

test.beforeAll(() => {
  fixture.bobId = Number(
    queryE2eDb(`SELECT id FROM users WHERE email = '${BOB_EMAIL}'`),
  );
  fixture.danielId = Number(
    queryE2eDb(`SELECT id FROM users WHERE email = '${DANIEL_EMAIL}'`),
  );
});

test.beforeEach(() => {
  fixture.bobLastLogin = queryE2eDb(
    `SELECT coalesce(last_login::text, '') FROM users WHERE id = ${fixture.bobId}`,
  );
  fixture.danielHoldId = null;
});

test.afterEach(() => {
  const emails = CREATED_EMAILS.map(email => `'${email}'`).join(', ');
  queryE2eDb(
    `DELETE FROM auth_identity WHERE user_id IN (SELECT id FROM users WHERE email IN (${emails})); DELETE FROM users WHERE email IN (${emails})`,
  );
  const bobLastLogin = fixture.bobLastLogin
    ? `'${fixture.bobLastLogin}'`
    : 'NULL';
  queryE2eDb(
    `UPDATE users SET last_login = ${bobLastLogin} WHERE id = ${fixture.bobId}`,
  );
  if (fixture.danielHoldId) {
    queryE2eDb(`DELETE FROM hold WHERE id = ${fixture.danielHoldId}`);
  }
});

const deleteModal = page => page.locator('delete-account-modal-bks');
const deleteHeading = page =>
  page.getByRole('heading', { level: 2, name: 'Delete account', exact: true });
const modalButton = (modal, name) =>
  modal.getByRole('button', { name, exact: true });
const menuItem = (page, name) =>
  page.getByRole('menuitem', { name, exact: true });
const searchBox = page =>
  page.getByRole('searchbox', { name: 'Search by name or email' });
const statusFilter = page =>
  page.getByRole('combobox', { name: 'Status', exact: true });
const accountRows = (page, email) =>
  page.locator('users-view').locator('tr:has(td)').filter({ hasText: email });
const field = (page, label) => page.getByLabel(label, { exact: true });
// The Users view has its own "Role" filter behind the modal; only the filter offers "All roles".
const roleSelect = page =>
  field(page, 'Role').filter({
    hasNot: page.locator('option', { hasText: 'All roles' }),
  });
const newAccountHeading = page =>
  page.getByRole('heading', { level: 2, name: 'New account', exact: true });

const accountsWithEmail = email =>
  Number(queryE2eDb(`SELECT count(*) FROM users WHERE email = '${email}'`));

const inSequence = (items, step) =>
  items.reduce(async (previous, item) => {
    await previous;
    await step(item);
  }, Promise.resolve());

function insertLea({ active = true } = {}) {
  queryE2eDb(
    `INSERT INTO users (first_name, last_name, email, key_stage, is_active) VALUES ('Léa', 'Moreau', '${LEA_EMAIL}', 'ks_2', ${active})`,
  );
}

async function createLeaThroughTheApi(page) {
  const response = await page.request.fetch('/api/v1/users', {
    method: 'POST',
    headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
    data: {
      role: 'user',
      firstName: 'Léa',
      lastName: 'Moreau',
      email: LEA_EMAIL,
      keyStage: 'ks_2',
    },
  });
  expect(response.status()).toBe(201);
}

async function openUsersAsAdmin(page) {
  await signIn(page, ACCOUNTS.admin);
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

async function openDeleteFor(page, email) {
  await openRowMenu(page, email);
  await menuItem(page, 'Delete').click();
  await expect(deleteHeading(page)).toBeVisible();
}

async function showStatus(page, label) {
  const listed = page.waitForResponse(
    response =>
      new URL(response.url()).pathname === '/api/v1/users' &&
      response.request().method() === 'GET',
  );
  await statusFilter(page).selectOption({ label });
  await listed;
}

async function createLibrarianPaul(page) {
  await page.getByRole('button', { name: 'New account', exact: true }).click();
  await expect(newAccountHeading(page)).toBeVisible();
  await roleSelect(page).selectOption({ label: 'Librarian' });
  await field(page, 'First name').fill('Paul');
  await field(page, 'Last name').fill('Girard');
  await field(page, 'Email').fill(PAUL_EMAIL);
  await page.getByRole('button', { name: 'Create', exact: true }).click();
  await expect(page.getByText('Account created.')).toBeVisible();
  const password = (await page.locator('code').innerText()).trim();
  await page.getByRole('button', { name: 'Done', exact: true }).click();
  await expect(newAccountHeading(page)).toBeHidden();
  return password;
}

test('feat-09: the administrator deletes an account created by mistake', async ({
  page,
}) => {
  await signIn(page, ACCOUNTS.admin);
  await createLeaThroughTheApi(page);
  await page.goto('/users');

  await openDeleteFor(page, LEA_EMAIL);

  const modal = deleteModal(page);
  await expect(modal.getByText(LEA_NEVER_USED, { exact: true })).toBeVisible();

  await modalButton(modal, 'Delete').click();

  await expect(deleteHeading(page)).toBeHidden();
  await expect(statusFilter(page).locator('option:checked')).toHaveText(
    'Active',
  );
  await expect(accountRows(page, LEA_EMAIL)).toHaveCount(0);
  await inSequence(['Deactivated', 'All statuses'], async status => {
    await showStatus(page, status);
    await expect(accountRows(page, LEA_EMAIL)).toHaveCount(0);
  });
  expect(accountsWithEmail(LEA_EMAIL)).toBe(0);
});

test('feat-09: a staff member who never signed in can be deleted, with their password', async ({
  page,
  browser,
}) => {
  await openUsersAsAdmin(page);
  const password = await createLibrarianPaul(page);
  const paulId = Number(
    queryE2eDb(`SELECT id FROM users WHERE email = '${PAUL_EMAIL}'`),
  );

  await openDeleteFor(page, PAUL_EMAIL);
  await modalButton(deleteModal(page), 'Delete').click();
  await expect(deleteHeading(page)).toBeHidden();

  expect(accountsWithEmail(PAUL_EMAIL)).toBe(0);
  expect(
    queryE2eDb(`SELECT count(*) FROM auth_identity WHERE user_id = ${paulId}`),
  ).toBe('0');

  const context = await browser.newContext();
  try {
    const visitor = await context.newPage();
    await visitor.goto('/login');
    await visitor.locator('#email').fill(PAUL_EMAIL);
    await visitor.locator('#password').fill(password);
    await visitor.getByRole('button', { name: 'Sign in' }).click();

    await expect(visitor.getByText(INVALID_CREDENTIALS)).toBeVisible();
  } finally {
    await context.close();
  }
});

test('feat-09: "Delete" is only offered for an account that has never been used', async ({
  page,
}) => {
  insertLea();
  queryE2eDb(`UPDATE users SET last_login = now() WHERE id = ${fixture.bobId}`);
  fixture.danielHoldId = Number(
    queryE2eDb(
      `WITH inserted AS (INSERT INTO hold (book_id, library_id, user_id, status) VALUES ((SELECT min(id) FROM book), (SELECT id FROM library WHERE name = 'Preschool'), ${fixture.danielId}, 'expired') RETURNING id) SELECT id FROM inserted`,
    ),
  );
  await signIn(page, ACCOUNTS.admin);
  const book = await createBook(page, 'US-06');
  await borrowAndReturn(page, book.copyId);
  await page.goto('/users');

  await openRowMenu(page, LEA_EMAIL);
  await expect(menuItem(page, 'Delete')).toBeVisible();

  await inSequence([BOB_EMAIL, CLARA_EMAIL, DANIEL_EMAIL], async email => {
    await openRowMenu(page, email);
    await expect(menuItem(page, 'Edit')).toBeVisible();
    await expect(menuItem(page, 'Delete')).toHaveCount(0);
  });
});

test('feat-09: a deactivated account that has never been used can be deleted', async ({
  page,
}) => {
  insertLea({ active: false });
  await openUsersAsAdmin(page);
  await showStatus(page, 'Deactivated');

  await openDeleteFor(page, LEA_EMAIL);
  await modalButton(deleteModal(page), 'Delete').click();

  await expect(deleteHeading(page)).toBeHidden();
  await expect(accountRows(page, LEA_EMAIL)).toHaveCount(0);
  expect(accountsWithEmail(LEA_EMAIL)).toBe(0);
});

test('feat-09: abandoning the deletion', async ({ page }) => {
  insertLea();
  await openUsersAsAdmin(page);
  await openDeleteFor(page, LEA_EMAIL);

  await modalButton(deleteModal(page), 'Cancel').click();

  await expect(deleteHeading(page)).toBeHidden();
  await expect(accountRows(page, LEA_EMAIL)).toHaveCount(1);
  expect(accountsWithEmail(LEA_EMAIL)).toBe(1);
});
