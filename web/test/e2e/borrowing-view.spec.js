import { randomUUID } from 'crypto';
import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { queryE2eDb } from './support/e2e-db.js';
import {
  borrowFor,
  copyRow,
  createBook,
  expandBook,
  giveBack,
  markLost,
  searchCatalogFor,
} from './support/lifecycle-fixtures.js';
import { signIn } from './support/sign-in.js';

const LAST_NAME = 'Lender';

function createStudent() {
  const firstName = `Lost${randomUUID().slice(0, 8)}`;
  const id = queryE2eDb(
    `INSERT INTO users (first_name, last_name, email) VALUES ('${firstName}', '${LAST_NAME}', '${firstName.toLowerCase()}@example.com') RETURNING id`,
  );
  return {
    id: Number(id.split('\n')[0]),
    firstName,
    fullName: `${firstName} ${LAST_NAME}`,
  };
}

async function createLoan(page) {
  const book = await createBook(page, 'US-01 Hobbit');
  const student = createStudent();
  const borrowing = await borrowFor(page, student.id, book.copyId);
  return { book, student, borrowing };
}

const loanRow = (page, student) =>
  page.getByRole('row').filter({ hasText: student.firstName });

async function openLoans(page, student) {
  await page.goto('/borrowings');
  await page.locator('input[name="search"]').fill(student.firstName);
  await expect(loanRow(page, student)).toBeVisible();
}

async function openLoanMenu(page, student) {
  await openLoans(page, student);
  await loanRow(page, student)
    .getByRole('button', { name: 'More actions' })
    .click();
}

async function openMarkAsLostModal(page, student) {
  await openLoanMenu(page, student);
  await page.getByRole('menuitem', { name: 'Mark as lost' }).click();
  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeVisible();
}

async function expectAbsentUnderFilter(page, student, chip) {
  await page.getByRole('button', { name: chip, exact: true }).click();
  await expect(loanRow(page, student)).toHaveCount(0);
}

const confirmButton = page =>
  page.getByRole('button', { name: 'Mark as lost', exact: true });

const copyStatus = copyId =>
  queryE2eDb(`SELECT status FROM copy WHERE id = ${copyId}`);

test.beforeEach(async ({ page }) => {
  await signIn(page, ACCOUNTS.librarian);
});

test('US-01: the menu of a loan in progress offers Mark as lost', async ({
  page,
}) => {
  const { student } = await createLoan(page);

  await openLoanMenu(page, student);

  await expect(page.getByRole('menuitem', { name: 'Return' })).toBeVisible();
  await expect(
    page.getByRole('menuitem', { name: 'Mark as lost' }),
  ).toBeVisible();
});

test('US-01: the confirmation says what is going to happen', async ({
  page,
}) => {
  const { book, student } = await createLoan(page);

  await openMarkAsLostModal(page, student);

  await expect(
    page.getByText(
      `"${book.title}" (${book.code}), borrowed by ${student.fullName}, will be recorded as lost. The loan is closed and students will no longer see this copy in the catalogue.`,
      { exact: true },
    ),
  ).toBeVisible();
  await expect(confirmButton(page)).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Cancel', exact: true }),
  ).toBeVisible();
});

test('US-01: the librarian marks a loan as lost', async ({ page }) => {
  const { book, student } = await createLoan(page);
  await openMarkAsLostModal(page, student);

  await confirmButton(page).click();

  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeHidden();
  await expectAbsentUnderFilter(page, student, 'All Loans');
  await expectAbsentUnderFilter(page, student, 'Late');
  await expectAbsentUnderFilter(page, student, 'On-time');
  await searchCatalogFor(page, book.title);
  await expandBook(page, book.title);
  await expect(copyRow(page, book.code)).toContainText('Lost');
});

test("US-01: the copy's history says it was lost", async ({ page }) => {
  const { book, student, borrowing } = await createLoan(page);
  await markLost(page, borrowing.id);

  await searchCatalogFor(page, book.title);
  await expandBook(page, book.title);
  await copyRow(page, book.code)
    .getByRole('button', { name: 'More actions' })
    .click();
  await page.getByRole('menuitem', { name: 'View history' }).click();

  const rows = page.locator('history-modal-bks').locator('tbody tr');
  await expect(
    rows.filter({ hasText: `Lost while borrowed by ${student.fullName}` }),
  ).toHaveCount(1);
  await expect(rows.filter({ hasText: 'Status: Borrowed → Lost' })).toHaveCount(
    1,
  );
  await expect(
    rows.filter({ hasText: `Returned by ${student.fullName}` }),
  ).toHaveCount(0);
});

test('US-01: giving up', async ({ page }) => {
  const { book, student } = await createLoan(page);
  await openMarkAsLostModal(page, student);

  await page.getByRole('button', { name: 'Cancel', exact: true }).click();

  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeHidden();
  await expect(loanRow(page, student)).toBeVisible();
  await page.reload();
  await page.locator('input[name="search"]').fill(student.firstName);
  await expect(loanRow(page, student)).toBeVisible();
  expect(copyStatus(book.copyId)).toBe('borrowed');
});

test('US-01: the loan was closed in the meantime', async ({ page }) => {
  const { book, student, borrowing } = await createLoan(page);
  await openMarkAsLostModal(page, student);
  await giveBack(page, borrowing.id);

  await confirmButton(page).click();

  await expect(
    page.getByRole('heading', {
      name: `"${book.title}" is not out on loan.`,
      exact: true,
    }),
  ).toBeVisible();
  await expect(
    page.getByText(
      'Somebody has closed this loan already, so there is nothing to mark as lost.',
      { exact: true },
    ),
  ).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Close', exact: true }),
  ).toBeVisible();
  expect(copyStatus(book.copyId)).not.toBe('lost');
});
