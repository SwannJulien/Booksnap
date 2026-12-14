import { randomUUID } from 'crypto';
import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import {
  createLibrary,
  createUser,
  insertBorrowing,
  insertCopy,
} from './support/dashboard-fixtures.js';
import { queryE2eDb } from './support/e2e-db.js';
import {
  borrowFor,
  copyRow,
  createBook,
  expandBook,
  giveBack,
  markLost,
  openBookHistoryFromCatalog,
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

function insertPendingHold(book, student, hoursAgo = 1) {
  const id = queryE2eDb(
    `INSERT INTO hold (book_id, library_id, user_id, status, created_date) VALUES (${book.bookId}, 1, ${student.id}, 'pending', now() - interval '${hoursAgo} hours') RETURNING id`,
  );
  return Number(id.split('\n')[0]);
}

const holdStatus = holdId =>
  queryE2eDb(`SELECT status FROM hold WHERE id = ${holdId}`);

async function openMarkAsLostModalAfterPreview(page, student) {
  await openLoanMenu(page, student);
  const preview = page.waitForResponse(r => r.url().includes('/lost-preview'));
  await page.getByRole('menuitem', { name: 'Mark as lost' }).click();
  await preview;
  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeVisible();
}

const cancellationNotice = (page, book, names) =>
  page.getByText(
    `No copy of "${book.title}" is left at Preschool: ${names} will be cancelled.`,
    { exact: true },
  );

const confirmButton = page =>
  page.getByRole('button', { name: 'Mark as lost', exact: true });

const copyStatus = copyId =>
  queryE2eDb(`SELECT status FROM copy WHERE id = ${copyId}`);

test.beforeEach(async ({ page }) => {
  await signIn(page, ACCOUNTS.librarian);
});

test('feat-10: the menu of a loan in progress offers Mark as lost', async ({
  page,
}) => {
  const { student } = await createLoan(page);

  await openLoanMenu(page, student);

  await expect(page.getByRole('menuitem', { name: 'Return' })).toBeVisible();
  await expect(
    page.getByRole('menuitem', { name: 'Mark as lost' }),
  ).toBeVisible();
});

test('feat-10: the confirmation says what is going to happen', async ({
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

test('feat-10: the librarian marks a loan as lost', async ({ page }) => {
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

test("feat-10: the copy's history says it was lost", async ({ page }) => {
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

test('feat-10: giving up', async ({ page }) => {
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

test('feat-10: the loan was closed in the meantime', async ({ page }) => {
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

test('feat-10: the modal announces the cancellation of a hold', async ({
  page,
}) => {
  const { book, student } = await createLoan(page);
  const daniel = createStudent();
  insertPendingHold(book, daniel);

  await openMarkAsLostModalAfterPreview(page, student);

  await expect(
    cancellationNotice(page, book, `the hold of ${daniel.fullName}`),
  ).toBeVisible();
});

test('feat-10: the modal names every cancelled hold, in queue order', async ({
  page,
}) => {
  const { book, student } = await createLoan(page);
  const daniel = createStudent();
  const emma = createStudent();
  const frank = createStudent();
  insertPendingHold(book, frank, 1);
  insertPendingHold(book, daniel, 3);
  insertPendingHold(book, emma, 2);

  await openMarkAsLostModalAfterPreview(page, student);

  await expect(
    cancellationNotice(
      page,
      book,
      `the holds of ${daniel.fullName}, ${emma.fullName} and ${frank.fullName}`,
    ),
  ).toBeVisible();
});

test('feat-10: confirming cancels the holds', async ({ page }) => {
  const { book, student } = await createLoan(page);
  const daniel = createStudent();
  insertPendingHold(book, daniel);
  await openMarkAsLostModalAfterPreview(page, student);

  await confirmButton(page).click();
  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeHidden();

  await page.getByRole('tab', { name: 'On Hold', exact: true }).click();
  await page.locator('input[name="search"]').fill(daniel.firstName);
  await page.getByRole('button', { name: 'Cancelled', exact: true }).click();
  await expect(
    loanRow(page, daniel).getByText('Cancelled', { exact: true }),
  ).toBeVisible();
  await page.getByRole('button', { name: 'All Holds', exact: true }).click();
  await expect(page.getByText('No holds found')).toBeVisible();
  await expect(loanRow(page, daniel)).toHaveCount(0);
  await page.getByRole('button', { name: 'Waiting', exact: true }).click();
  await expect(page.getByText('No holds found')).toBeVisible();
  await expect(loanRow(page, daniel)).toHaveCount(0);
});

test('feat-10: the book history says the hold was cancelled', async ({
  page,
}) => {
  const { book, student, borrowing } = await createLoan(page);
  const daniel = createStudent();
  insertPendingHold(book, daniel);
  await markLost(page, borrowing.id);

  await openBookHistoryFromCatalog(page, book.title);

  const rows = page.locator('history-modal-bks').locator('tbody tr');
  const lost = `Lost while borrowed by ${student.fullName}`;
  const cancelled = `Hold cancelled: ${daniel.fullName}`;
  await expect(rows.filter({ hasText: lost })).toHaveCount(1);
  await expect(rows.filter({ hasText: cancelled })).toHaveCount(1);
  await expect(
    rows.filter({ hasText: `Hold expired: ${daniel.fullName}` }),
  ).toHaveCount(0);
  const texts = await rows.allTextContents();
  expect(texts.findIndex(text => text.includes(lost))).toBeLessThan(
    texts.findIndex(text => text.includes(cancelled)),
  );
});

test('feat-10: without a hold, the modal announces nothing', async ({ page }) => {
  const { book, student } = await createLoan(page);

  await openMarkAsLostModalAfterPreview(page, student);

  await expect(
    page.getByText(
      `"${book.title}" (${book.code}), borrowed by ${student.fullName}, will be recorded as lost. The loan is closed and students will no longer see this copy in the catalogue.`,
      { exact: true },
    ),
  ).toBeVisible();
  await expect(page.getByText('will be cancelled')).toHaveCount(0);
});

test('feat-10: giving up leaves the holds alone', async ({ page }) => {
  const { book, student } = await createLoan(page);
  const daniel = createStudent();
  const holdId = insertPendingHold(book, daniel);
  await openMarkAsLostModalAfterPreview(page, student);
  await expect(
    cancellationNotice(page, book, `the hold of ${daniel.fullName}`),
  ).toBeVisible();

  await page.getByRole('button', { name: 'Cancel', exact: true }).click();

  await expect(
    page.getByRole('heading', { name: 'Mark as lost?', exact: true }),
  ).toBeHidden();
  expect(holdStatus(holdId)).toBe('pending');
});

test('mark as lost waits for the hold check, and says when it failed', async ({
  page,
}) => {
  const { student } = await createLoan(page);
  let answer;
  const answered = new Promise(resolve => {
    answer = resolve;
  });
  await page.route('**/lost-preview', async route => {
    await answered;
    await route.fulfill({ status: 500, body: '{}' });
  });

  await openMarkAsLostModal(page, student);
  await expect(confirmButton(page)).toBeDisabled();

  answer();
  await expect(
    page.getByText(
      'The holds on this book could not be checked: marking it as lost may cancel some of them.',
      { exact: true },
    ),
  ).toBeVisible();
  await expect(confirmButton(page)).toBeEnabled();
});

const overdueLink = page =>
  page.getByRole('link', { name: 'See all overdue loans in Borrowings' });

const pressedChip = (page, name) =>
  page.getByRole('button', { name, exact: true, pressed: true });

const isPlainBorrowings = url =>
  url.pathname === '/borrowings' && url.search === '';

function insertLoanInTestLibrary(status, userId) {
  const options =
    status === 'overdue'
      ? { startDate: 'current_date - 20', endDate: 'current_date - 6' }
      : {};
  insertBorrowing(insertCopy(createLibrary('Dashboard First')), status, {
    ...options,
    ...(userId ? { userId } : {}),
  });
}

async function openBorrowingsFromOverdueLink(page) {
  await page.goto('/');
  await overdueLink(page).click();
  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?status=overdue',
  );
  await expect(pressedChip(page, 'Late')).toBeVisible();
}

test('feat-11: choosing another filter removes "Late" from the Borrowings address', async ({
  page,
}) => {
  insertLoanInTestLibrary('overdue');

  await openBorrowingsFromOverdueLink(page);
  await page.getByRole('button', { name: 'All Loans', exact: true }).click();
  await expect(page).toHaveURL(isPlainBorrowings);

  await page.goBack();
  await expect(page).toHaveURL(url => url.pathname === '/');
  await expect(
    page.getByRole('heading', { level: 1, name: 'Library overview' }),
  ).toBeVisible();

  await openBorrowingsFromOverdueLink(page);
  await page.getByRole('button', { name: 'All Loans', exact: true }).click();
  await expect(page).toHaveURL(isPlainBorrowings);
  await page.reload();
  await expect(pressedChip(page, 'All Loans')).toBeVisible();
});

test('feat-11: switching tabs removes "Late" from the Borrowings address', async ({
  page,
}) => {
  insertLoanInTestLibrary('overdue');

  await openBorrowingsFromOverdueLink(page);
  await page.getByRole('tab', { name: 'On Hold' }).click();

  await expect(page).toHaveURL(isPlainBorrowings);
});

test('feat-11: a Borrowings address with an unknown filter falls back to "All Loans"', async ({
  page,
}) => {
  const token = `Mix${randomUUID().slice(0, 8)}`;
  const onTime = createUser({ firstName: `${token}a`, lastName: LAST_NAME });
  const late = createUser({ firstName: `${token}b`, lastName: LAST_NAME });
  insertLoanInTestLibrary('borrowed', onTime);
  insertLoanInTestLibrary('overdue', late);

  await page.goto('/borrowings?status=bogus');

  await expect(pressedChip(page, 'All Loans')).toBeVisible();
  await page.locator('input[name="search"]').fill(token);
  await expect(page.getByRole('row').filter({ hasText: token })).toHaveCount(2);
});

test('feat-11: Borrowings opened from the menu does not change', async ({
  page,
}) => {
  await page.goto('/');
  await page
    .getByRole('navigation')
    .getByRole('link', { name: 'Borrowings', exact: true })
    .click();

  await expect(pressedChip(page, 'All Loans')).toBeVisible();
  await page.getByRole('button', { name: 'Late', exact: true }).click();
  await expect(pressedChip(page, 'Late')).toBeVisible();
  await expect(page).toHaveURL(isPlainBorrowings);
});
