import { test, expect } from '@playwright/test';
import { ACCOUNTS, E2E_PASSWORD } from './support/accounts.js';
import { queryE2eDb } from './support/e2e-db.js';
import {
  borrowFor,
  copyRow,
  createBook,
  csrfToken,
  expandBook,
  giveBack,
  openSession,
  searchCatalogFor,
} from './support/lifecycle-fixtures.js';
import { signIn } from './support/sign-in.js';

const CLARA_EMAIL = ACCOUNTS.user.email;
const BOB_EMAIL = ACCOUNTS.librarian.email;
const ALICE_EMAIL = ACCOUNTS.admin.email;
const DANIEL_EMAIL = 'daniel.smith@example.com';
const EMMA_EMAIL = 'emma.wilson@example.com';

const INVALID_CREDENTIALS = 'Email or password is incorrect.';
const SESSION_EXPIRED =
  'Your session has expired. Sign in again to carry on where you left off.';
const OWN_ACCOUNT_MESSAGE = 'You cannot deactivate your own account.';

const ids = {};

test.beforeAll(() => {
  const idOf = email =>
    Number(queryE2eDb(`SELECT id FROM users WHERE email = '${email}'`));
  ids.clara = idOf(CLARA_EMAIL);
  ids.bob = idOf(BOB_EMAIL);
  ids.alice = idOf(ALICE_EMAIL);
  ids.daniel = idOf(DANIEL_EMAIL);
  ids.emma = idOf(EMMA_EMAIL);
});

// archive-view.spec.js runs first and leaves loans of Clara's in progress.
test.beforeEach(() => {
  queryE2eDb(
    `UPDATE borrowing SET status = 'returned' WHERE user_id = ${ids.clara} AND status IN ('borrowed', 'overdue'); UPDATE hold SET status = 'expired' WHERE user_id = ${ids.clara} AND status IN ('pending', 'active')`,
  );
});

// A deactivated fixture account breaks every spec file that runs after this one.
test.afterEach(() => {
  queryE2eDb(
    `UPDATE users SET is_active = true WHERE id IN (${ids.clara}, ${ids.bob}, ${ids.daniel})`,
  );
});

const deactivateModal = page => page.locator('deactivate-modal-bks');
const reactivateModal = page => page.locator('reactivate-modal-bks');
const deactivateHeading = page =>
  page.getByRole('heading', {
    level: 2,
    name: 'Deactivate account',
    exact: true,
  });
const reactivateHeading = page =>
  page.getByRole('heading', {
    level: 2,
    name: 'Reactivate account',
    exact: true,
  });
const modalButton = (modal, name) =>
  modal.getByRole('button', { name, exact: true });
const menuItem = (page, name) =>
  page.getByRole('menuitem', { name, exact: true });
const searchBox = page =>
  page.getByRole('searchbox', { name: 'Search by name or email' });
const statusFilter = page =>
  page.getByRole('combobox', { name: 'Status', exact: true });
const archiveLink = page =>
  page.getByRole('link', { name: 'Archive', exact: true });
const accountRows = (page, email) =>
  page.locator('users-view').locator('tr:has(td)').filter({ hasText: email });
const statusCell = row => row.locator('td').nth(3);

const isActive = id =>
  queryE2eDb(`SELECT is_active FROM users WHERE id = ${id}`);
const holdsOf = id =>
  queryE2eDb(
    `SELECT string_agg(id || ':' || status || ':' || coalesce(copy_id::text, '-'), ',' ORDER BY id) FROM hold WHERE user_id = ${id}`,
  );
const endDateOf = borrowingId =>
  queryE2eDb(`SELECT end_date FROM borrowing WHERE id = ${borrowingId}`);

function formatDueDate(isoDate) {
  const [year, month, day] = isoDate.split('-').map(Number);
  return new Date(year, month - 1, day).toLocaleDateString('en-US', {
    month: 'short',
    day: '2-digit',
    year: 'numeric',
  });
}

function deactivateInDb(id) {
  queryE2eDb(`UPDATE users SET is_active = false WHERE id = ${id}`);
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

async function openDeactivateFor(page, email) {
  await openRowMenu(page, email);
  await menuItem(page, 'Deactivate').click();
  await expect(deactivateHeading(page)).toBeVisible();
}

async function placeHold(page, userId, copyId) {
  const response = await page.request.fetch('/api/v1/holds', {
    method: 'POST',
    headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
    data: { userId, copyId },
  });
  expect(response.status()).toBe(201);
  return response.json();
}

async function pendingHoldForClara(page, title) {
  const book = await createBook(page, title);
  await borrowFor(page, ids.emma, book.copyId);
  await placeHold(page, ids.clara, book.copyId);
  return book;
}

async function activeHoldForClara(page, title) {
  const book = await createBook(page, title);
  const emmaLoan = await borrowFor(page, ids.emma, book.copyId);
  await placeHold(page, ids.clara, book.copyId);
  await giveBack(page, emmaLoan.id);
  return book;
}

async function attemptSignIn(page, email) {
  await page.goto('/login');
  await page.locator('#email').fill(email);
  await page.locator('#password').fill(E2E_PASSWORD);
  await page.getByRole('button', { name: 'Sign in' }).click();
}

async function expectSessionClosed(page) {
  await archiveLink(page).click();
  await expect(page).toHaveURL(url => url.pathname === '/login');
  await expect(page.getByText(SESSION_EXPIRED)).toBeVisible();
}

async function openCopyMenu(page, book) {
  await searchCatalogFor(page, book.title);
  await expandBook(page, book.title);
  await copyRow(page, book.code)
    .getByRole('button', { name: 'More actions' })
    .click();
}

async function searchStudent(page, placeholder, query) {
  const searched = page.waitForResponse(response =>
    response.url().includes('/api/v1/users/search'),
  );
  await page.getByPlaceholder(placeholder, { exact: true }).fill(query);
  await searched;
}

async function searchInLoanModal(page, book, query) {
  await openCopyMenu(page, book);
  await menuItem(page, 'Borrow book').click();
  await page.getByRole('button', { name: 'Yes', exact: true }).click();
  await searchStudent(page, 'Search a student...', query);
}

async function searchInHoldModal(page, book, query) {
  await openCopyMenu(page, book);
  await menuItem(page, 'Hold a book').click();
  await searchStudent(
    page,
    'Search a student by name, surname or email...',
    query,
  );
}

const studentRow = (page, email) =>
  page.getByRole('row').filter({ hasText: email });

test('feat-09: the confirmation announces what the deactivation triggers', async ({
  page,
}) => {
  await signIn(page, ACCOUNTS.admin);
  await pendingHoldForClara(page, 'US-05 Pending');
  await activeHoldForClara(page, 'US-05 Active');
  await page.goto('/users');

  await openDeactivateFor(page, CLARA_EMAIL);

  const modal = deactivateModal(page);
  await expect(
    modal.getByText(
      'Clara Dupont will be signed out and will no longer be able to sign in.',
    ),
  ).toBeVisible();
  await expect(modal.getByText('Holds that will expire: 2.')).toBeVisible();
  await expect(modalButton(modal, 'Cancel')).toBeVisible();
  await expect(modalButton(modal, 'Deactivate')).toBeVisible();
});

test('feat-09: an account with loans in progress cannot be deactivated', async ({
  page,
}) => {
  await signIn(page, ACCOUNTS.admin);
  const hobbit = await createBook(page, 'US-05 The Hobbit');
  const matilda = await createBook(page, 'US-05 Matilda');
  const hobbitLoan = await borrowFor(page, ids.clara, hobbit.copyId);
  const matildaLoan = await borrowFor(page, ids.clara, matilda.copyId);
  queryE2eDb(
    `UPDATE borrowing SET status = 'overdue', start_date = current_date - 10, end_date = current_date - 3 WHERE id = ${matildaLoan.id}`,
  );
  await page.goto('/users');

  await openDeactivateFor(page, CLARA_EMAIL);

  const modal = deactivateModal(page);
  await expect(
    modal.getByText(
      'Clara Dupont cannot be deactivated while this account has loans in progress. Each book must be returned, or its loan marked as lost, first.',
    ),
  ).toBeVisible();
  const loanLine = title =>
    modal
      .getByRole('listitem')
      .or(modal.getByRole('row'))
      .filter({ hasText: title });
  const hobbitLine = loanLine(hobbit.title);
  await expect(hobbitLine).toContainText(hobbit.code);
  await expect(hobbitLine).toContainText(
    formatDueDate(endDateOf(hobbitLoan.id)),
  );
  await expect(hobbitLine).not.toContainText('Late');
  const matildaLine = loanLine(matilda.title);
  await expect(matildaLine).toContainText(matilda.code);
  await expect(matildaLine).toContainText(
    formatDueDate(endDateOf(matildaLoan.id)),
  );
  await expect(matildaLine).toContainText('Late');
  await expect(modalButton(modal, 'Close')).toBeVisible();
  await expect(modalButton(modal, 'Deactivate')).toHaveCount(0);
  await expect(modalButton(modal, 'Cancel')).toHaveCount(0);

  await modalButton(modal, 'Close').click();
  await expect(deactivateHeading(page)).toBeHidden();
  await expect(statusCell(accountRows(page, CLARA_EMAIL))).toHaveText('Active');
  expect(isActive(ids.clara)).toBe('t');
});

test('feat-09: the administrator deactivates a student', async ({ page }) => {
  await openUsersAsAdmin(page);
  await openDeactivateFor(page, CLARA_EMAIL);

  await modalButton(deactivateModal(page), 'Deactivate').click();

  await expect(deactivateHeading(page)).toBeHidden();
  await expect(statusFilter(page).locator('option:checked')).toHaveText(
    'Active',
  );
  await expect(accountRows(page, CLARA_EMAIL)).toHaveCount(0);
  await statusFilter(page).selectOption({ label: 'Deactivated' });
  await expect(statusCell(accountRows(page, CLARA_EMAIL))).toHaveText(
    'Deactivated',
  );
});

test('feat-09: a deactivated account can no longer sign in', async ({ page }) => {
  deactivateInDb(ids.clara);

  await attemptSignIn(page, CLARA_EMAIL);

  await expect(page.getByText(INVALID_CREDENTIALS)).toBeVisible();
});

test('feat-09: an open session is closed on deactivation', async ({
  page,
  browser,
}) => {
  const bob = await openSession(browser, ACCOUNTS.librarian);

  try {
    await openUsersAsAdmin(page);
    await openDeactivateFor(page, BOB_EMAIL);
    await modalButton(deactivateModal(page), 'Deactivate').click();
    await expect(deactivateHeading(page)).toBeHidden();

    await expectSessionClosed(bob.page);
    const me = await bob.page.request.get('/api/v1/auth/me');
    expect(me.status()).toBe(401);
  } finally {
    await bob.context.close();
  }
});

test('feat-09: a deactivated account is no longer offered at the counter', async ({
  page,
}) => {
  await signIn(page, ACCOUNTS.librarian);
  const available = await createBook(page, 'US-05 Counter loan');
  const out = await createBook(page, 'US-05 Counter hold');
  await borrowFor(page, ids.emma, out.copyId);
  deactivateInDb(ids.clara);
  // An active "Dupont" whose row proves the results have rendered before Clara's absence is read.
  queryE2eDb(`UPDATE users SET last_name = 'Dupont' WHERE id = ${ids.daniel}`);

  try {
    await searchInLoanModal(page, available, 'Dupont');
    await expect(studentRow(page, DANIEL_EMAIL)).toBeVisible();
    await expect(studentRow(page, CLARA_EMAIL)).toHaveCount(0);

    await searchInHoldModal(page, out, 'Dupont');
    await expect(studentRow(page, DANIEL_EMAIL)).toBeVisible();
    await expect(studentRow(page, CLARA_EMAIL)).toHaveCount(0);
  } finally {
    queryE2eDb(`UPDATE users SET last_name = 'Smith' WHERE id = ${ids.daniel}`);
  }
});

test('feat-09: reactivating an account', async ({ page, browser }) => {
  deactivateInDb(ids.clara);
  await openUsersAsAdmin(page);
  await statusFilter(page).selectOption({ label: 'Deactivated' });

  await openRowMenu(page, CLARA_EMAIL);
  await menuItem(page, 'Reactivate').click();

  await expect(reactivateHeading(page)).toBeVisible();
  const modal = reactivateModal(page);
  await expect(
    modal.getByText(
      'Clara Dupont will be able to sign in again. Expired holds are not restored.',
    ),
  ).toBeVisible();

  await modalButton(modal, 'Reactivate').click();

  await expect(reactivateHeading(page)).toBeHidden();
  await statusFilter(page).selectOption({ label: 'Active' });
  await expect(statusCell(accountRows(page, CLARA_EMAIL))).toHaveText('Active');

  const clara = await openSession(browser, ACCOUNTS.user);
  await clara.context.close();

  const bob = await openSession(browser, ACCOUNTS.librarian);
  try {
    const book = await createBook(bob.page, 'US-05 Reactivated');
    await searchInLoanModal(bob.page, book, 'Dupont');
    await expect(studentRow(bob.page, CLARA_EMAIL)).toBeVisible();
  } finally {
    await bob.context.close();
  }
});

test('feat-09: the menu offers the action that matches the status', async ({
  page,
}) => {
  deactivateInDb(ids.daniel);
  await openUsersAsAdmin(page);
  await statusFilter(page).selectOption({ label: 'All statuses' });

  await openRowMenu(page, CLARA_EMAIL);
  await expect(menuItem(page, 'Deactivate')).toBeVisible();
  await expect(menuItem(page, 'Reactivate')).toHaveCount(0);

  await openRowMenu(page, DANIEL_EMAIL);
  await expect(menuItem(page, 'Reactivate')).toBeVisible();
  await expect(menuItem(page, 'Deactivate')).toHaveCount(0);
});

test('feat-09: abandoning the deactivation', async ({ page }) => {
  await signIn(page, ACCOUNTS.admin);
  await pendingHoldForClara(page, 'US-05 Abandon');
  const holdsBefore = holdsOf(ids.clara);
  await page.goto('/users');
  await openDeactivateFor(page, CLARA_EMAIL);

  await modalButton(deactivateModal(page), 'Cancel').click();

  await expect(deactivateHeading(page)).toBeHidden();
  await expect(statusCell(accountRows(page, CLARA_EMAIL))).toHaveText('Active');
  expect(isActive(ids.clara)).toBe('t');
  expect(holdsOf(ids.clara)).toBe(holdsBefore);
});

test('feat-09: the administrator cannot deactivate themselves', async ({
  page,
}) => {
  await openUsersAsAdmin(page);

  await openRowMenu(page, ALICE_EMAIL);
  await expect(menuItem(page, 'Edit')).toBeVisible();
  await expect(menuItem(page, 'Deactivate')).toHaveCount(0);

  const response = await page.request.fetch(
    `/api/v1/users/${ids.alice}/deactivate`,
    {
      method: 'POST',
      headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
    },
  );
  expect(response.status()).toBe(403);
  expect((await response.json()).message).toBe(OWN_ACCOUNT_MESSAGE);
  expect(isActive(ids.alice)).toBe('t');
});
