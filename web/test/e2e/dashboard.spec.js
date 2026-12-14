import { randomUUID } from 'crypto';
import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import {
  bookIdByTitle,
  bookTitle,
  copyCode,
  createLibrary,
  createUser,
  deleteCopyRow,
  insertBorrowing,
  insertCopy,
  insertHold,
  insertOverdueLoans,
  userIdByEmail,
} from './support/dashboard-fixtures.js';
import { signIn } from './support/sign-in.js';

const CARDS = [
  'Copies',
  'On loan now',
  'Overdue',
  'Holds in queue',
  'Ready for pickup',
];

const overviewHeading = page =>
  page.getByRole('heading', { level: 1, name: 'Library overview' });

const librarySelector = page => page.getByLabel('Library', { exact: true });

const selectedLibrary = page => librarySelector(page).locator('option:checked');

const card = (page, title) =>
  page.getByRole('region', { name: title, exact: true });

const counter = (page, title) => card(page, title).locator('.counter-value');

const copiesSubtitle = page =>
  card(page, 'Copies').locator('.counter-subtitle');

async function openDashboardAsBob(page) {
  await signIn(page, ACCOUNTS.librarian);
  await page.goto('/');
  await expect(overviewHeading(page)).toBeVisible();
}

async function chooseLibrary(page, name) {
  await librarySelector(page).selectOption({ label: name });
  await expect(selectedLibrary(page)).toHaveText(name);
}

async function expectFiveCards(page) {
  await Promise.all(
    CARDS.map(title => expect(card(page, title)).toBeVisible()),
  );
}

async function expectNoCard(page) {
  await Promise.all(
    CARDS.map(title => expect(card(page, title)).toHaveCount(0)),
  );
}

test('US-01: a librarian arrives on the dashboard', async ({ page }) => {
  await signIn(page, ACCOUNTS.librarian);

  await expect(page).toHaveURL(url => url.pathname === '/');
  await expect(overviewHeading(page)).toBeVisible();
  await expect(librarySelector(page)).toBeVisible();
  await expect(selectedLibrary(page)).toHaveText('All libraries');
  await expectFiveCards(page);
  await expect(page.getByText('Welcome to BookSnap')).toHaveCount(0);
});

test('US-01: an administrator sees the same dashboard', async ({ page }) => {
  await signIn(page, ACCOUNTS.admin);
  await page.goto('/');

  await expect(overviewHeading(page)).toBeVisible();
  await expectFiveCards(page);
});

test('US-01: a student keeps the current home screen', async ({ page }) => {
  await signIn(page, ACCOUNTS.user);
  await page.goto('/');

  await expect(page.getByText('Welcome to BookSnap')).toBeVisible();
  await expect(overviewHeading(page)).toHaveCount(0);
  await expect(librarySelector(page)).toHaveCount(0);
  await expectNoCard(page);
});

test('US-01: "Copies" counts only owned copies, and "on the shelf" only borrowable ones', async ({
  page,
}) => {
  const primary = createLibrary('Dashboard Second');
  [
    'available',
    'available',
    'borrowed',
    'on_hold',
    'damaged',
    'lost',
    'removed',
  ].forEach(status => insertCopy(primary, status));
  deleteCopyRow(insertCopy(primary, 'available'));

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(counter(page, 'Copies')).toHaveText('5');
  await expect(copiesSubtitle(page)).toHaveText('3 on the shelf');
});

test('US-01: "On loan now" counts loans in progress, on time or overdue', async ({
  page,
}) => {
  const primary = createLibrary('Dashboard Second');
  insertBorrowing(insertCopy(primary), 'borrowed');
  insertBorrowing(insertCopy(primary), 'borrowed');
  insertBorrowing(insertCopy(primary), 'overdue', {
    startDate: 'current_date - 20',
    endDate: 'current_date - 6',
  });
  const closedCopy = insertCopy(primary);
  ['returned', 'returned', 'returned', 'lost'].forEach(status =>
    insertBorrowing(closedCopy, status, {
      startDate: 'current_date - 40',
      endDate: 'current_date - 26',
    }),
  );

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(counter(page, 'On loan now')).toHaveText('3');
});

test('US-01: "Overdue" counts only overdue loans', async ({ page }) => {
  const primary = createLibrary('Dashboard Second');
  insertBorrowing(insertCopy(primary), 'borrowed');
  insertBorrowing(insertCopy(primary), 'borrowed', {
    startDate: 'current_date - 14',
    endDate: 'current_date',
  });
  insertBorrowing(insertCopy(primary), 'overdue', {
    startDate: 'current_date - 20',
    endDate: 'current_date - 6',
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(counter(page, 'Overdue')).toHaveText('1');
});

async function warningRed(page) {
  return page.evaluate(() => {
    const probe = document.createElement('span');
    probe.style.color = 'var(--clr-warning)';
    document.body.append(probe);
    const { color } = getComputedStyle(probe);
    probe.remove();
    return color;
  });
}

test('US-01: the "Overdue" card turns red when there are overdue loans', async ({
  page,
}) => {
  const primary = createLibrary('Dashboard Second');
  const preschool = createLibrary('Dashboard First');
  insertBorrowing(insertCopy(primary), 'overdue', {
    startDate: 'current_date - 20',
    endDate: 'current_date - 6',
  });

  await openDashboardAsBob(page);
  const red = await warningRed(page);
  const overdue = counter(page, 'Overdue');

  await chooseLibrary(page, primary.name);
  await expect(overdue).toHaveText('1');
  await expect(overdue).toHaveCSS('color', red);

  await chooseLibrary(page, preschool.name);
  await expect(overdue).toHaveText('0');
  const onLoan = counter(page, 'On loan now');
  await expect(onLoan).toHaveText('0');
  const regularColor = await onLoan.evaluate(
    element => getComputedStyle(element).color,
  );
  await expect(overdue).toHaveCSS('color', regularColor);
});

test('US-01: the hold cards count holds in the queue and ready for pickup', async ({
  page,
}) => {
  const primary = createLibrary('Dashboard Second');
  insertHold(primary, 'pending');
  insertHold(primary, 'pending');
  insertHold(primary, 'active', { copyId: insertCopy(primary) });
  insertHold(primary, 'expired', { copyId: insertCopy(primary) });
  insertHold(primary, 'fulfilled', { copyId: insertCopy(primary) });
  insertHold(primary, 'cancelled');

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(counter(page, 'Holds in queue')).toHaveText('2');
  await expect(counter(page, 'Ready for pickup')).toHaveText('1');
});

test('US-01: the selector offers every library after "All libraries"', async ({
  page,
}) => {
  await openDashboardAsBob(page);
  const response = await page.request.get('/api/v1/libraries');
  expect(response.ok()).toBe(true);
  const libraryNames = (await response.json()).map(library => library.name);

  const options = librarySelector(page).locator('option');
  await expect(options).toHaveCount(libraryNames.length + 1);
  const labels = (await options.allTextContents()).map(label => label.trim());

  expect(labels[0]).toBe('All libraries');
  expect(labels.indexOf('Preschool')).toBeGreaterThan(0);
  expect(labels.indexOf('Preschool')).toBeLessThan(labels.indexOf('Primary'));
  expect(labels.slice(1)).toEqual(libraryNames);
});

test('US-01: choosing a library shows only its figures', async ({ page }) => {
  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  insertBorrowing(insertCopy(preschool), 'borrowed');
  insertHold(preschool, 'pending');
  insertBorrowing(insertCopy(primary), 'borrowed');
  insertBorrowing(insertCopy(primary), 'borrowed');

  await openDashboardAsBob(page);

  await chooseLibrary(page, preschool.name);
  await expect(counter(page, 'On loan now')).toHaveText('1');
  await expect(counter(page, 'Holds in queue')).toHaveText('1');

  await chooseLibrary(page, primary.name);
  await expect(counter(page, 'On loan now')).toHaveText('2');
  await expect(counter(page, 'Holds in queue')).toHaveText('0');
});

test('US-01: "All libraries" adds up every library', async ({ page }) => {
  await openDashboardAsBob(page);
  await expect(selectedLibrary(page)).toHaveText('All libraries');
  const onLoan = counter(page, 'On loan now');
  await expect(onLoan).toHaveText(/^\d+$/);
  const before = Number(await onLoan.textContent());

  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  insertBorrowing(insertCopy(preschool), 'borrowed');
  insertBorrowing(insertCopy(primary), 'borrowed');
  insertBorrowing(insertCopy(primary), 'borrowed');
  await page.reload();

  await expect(selectedLibrary(page)).toHaveText('All libraries');
  await expect(onLoan).toHaveText(String(before + 3));
});

test('US-01: a library with no activity shows zeros', async ({ page }) => {
  const annex = createLibrary('Dashboard Empty');

  await openDashboardAsBob(page);
  await chooseLibrary(page, annex.name);

  await Promise.all(
    CARDS.map(title => expect(counter(page, title)).toHaveText('0')),
  );
  await expect(copiesSubtitle(page)).toHaveText('0 on the shelf');
});

test('US-01: the library choice is not remembered', async ({ page }) => {
  await openDashboardAsBob(page);
  await chooseLibrary(page, 'Primary');

  await page.reload();

  await expect(overviewHeading(page)).toBeVisible();
  await expect(selectedLibrary(page)).toHaveText('All libraries');
});

test('US-01: the figures cannot be loaded', async ({ page }) => {
  await page.route('**/api/v1/dashboard/counters*', route =>
    route.fulfill({ status: 500, body: '{}' }),
  );

  await signIn(page, ACCOUNTS.librarian);
  await page.goto('/');

  await expect(page.getByRole('alert')).toHaveText(
    'Could not load the overview. Try again later.',
  );
  await expectNoCard(page);
});

const overdueLoans = page =>
  page.getByRole('region', { name: /^Overdue loans \(\d+\)$/ });

const overdueTitle = page =>
  overdueLoans(page).getByRole('heading', { level: 2 });

const overdueRows = page => overdueLoans(page).locator('tbody tr');

const overdueLink = page =>
  page.getByRole('link', { name: 'See all overdue loans in Borrowings' });

const lateChip = page =>
  page.getByRole('button', { name: 'Late', exact: true, pressed: true });

const clara = () => userIdByEmail('clara.dupont@example.com');
const daniel = () => userIdByEmail('daniel.smith@example.com');
const henry = () => userIdByEmail('henry.anderson@example.com');

function insertOverdue(library, userId, endDate = 'current_date - 6') {
  const copyId = insertCopy(library);
  insertBorrowing(copyId, 'overdue', {
    startDate: `${endDate} - 14`,
    endDate,
    userId,
  });
  return copyId;
}

async function expectRow(row, [name, details, book, copy, due, daysLate]) {
  const cells = row.locator('td');
  await expect(cells.nth(0).locator('.borrower-name')).toHaveText(name);
  await expect(cells.nth(0).locator('.borrower-details')).toHaveText(details);
  await expect(cells.nth(1)).toHaveText(book);
  await expect(cells.nth(2)).toHaveText(copy);
  await expect(cells.nth(3)).toHaveText(due);
  await expect(cells.nth(4)).toHaveText(daysLate);
}

test('US-02: overdue loans are listed from the oldest to the most recent', async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date('2026-12-13T12:00:00'));
  const library = createLibrary('Dashboard First');
  const hobbitId = bookIdByTitle('The Hobbit');
  const sapiensId = bookIdByTitle('Sapiens');
  const hobbitCopy = insertCopy(library, 'available', hobbitId);
  insertBorrowing(hobbitCopy, 'overdue', {
    startDate: "'2026-11-06'",
    endDate: "'2026-11-20'",
    userId: clara(),
  });
  const sapiensCopy = insertCopy(library, 'available', sapiensId);
  insertBorrowing(sapiensCopy, 'overdue', {
    startDate: "'2026-11-26'",
    endDate: "'2026-12-10'",
    userId: daniel(),
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (2)');
  await expect(overdueLoans(page).getByRole('columnheader')).toHaveText([
    'Student',
    'Book',
    'Copy',
    'Due',
    'Days late',
  ]);
  await expect(overdueRows(page)).toHaveCount(2);
  await expectRow(overdueRows(page).nth(0), [
    'Clara Dupont',
    'KS-1 · Picasso',
    bookTitle(hobbitId),
    copyCode(hobbitCopy),
    'Nov 20, 2026',
    '23',
  ]);
  await expectRow(overdueRows(page).nth(1), [
    'Daniel Smith',
    'KS-4 · Dali',
    bookTitle(sapiensId),
    copyCode(sapiensCopy),
    'Dec 10, 2026',
    '3',
  ]);
});

test('US-02: overdue loans with the same due date are sorted by borrower name', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  insertOverdue(library, clara(), 'current_date - 13');
  insertOverdue(library, henry(), 'current_date - 13');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (2)');
  await expect(overdueRows(page).locator('.borrower-name')).toHaveText([
    'Henry Anderson',
    'Clara Dupont',
  ]);
});

test('US-02: beyond 10 overdue loans, only the 10 oldest are shown', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  const codesByDaysLate = insertOverdueLoans(
    library,
    clara(),
    Array.from({ length: 12 }, (_, index) => index + 1),
  );

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (12)');
  await expect(overdueRows(page)).toHaveCount(10);
  await expect(
    overdueRows(page).filter({ hasText: codesByDaysLate.get(1) }),
  ).toHaveCount(0);
  await expect(
    overdueRows(page).filter({ hasText: codesByDaysLate.get(2) }),
  ).toHaveCount(0);
});

test('US-02: a loan on time is not among the overdue loans', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  insertBorrowing(insertCopy(library), 'borrowed', {
    startDate: 'current_date - 14',
    endDate: 'current_date',
    userId: clara(),
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (0)');
  await expect(
    overdueLoans(page).getByText('Clara Dupont', { exact: true }),
  ).toHaveCount(0);
});

test('US-02: a returned or lost loan is not among the overdue loans', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  ['returned', 'lost'].forEach(status =>
    insertBorrowing(insertCopy(library), status, {
      startDate: 'current_date - 34',
      endDate: 'current_date - 20',
      userId: clara(),
    }),
  );

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (0)');
  await expect(
    overdueLoans(page).getByText('Clara Dupont', { exact: true }),
  ).toHaveCount(0);
});

test('US-02: a borrower with no key stage or house has no second line', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  const paul = createUser({
    firstName: 'Paul',
    lastName: 'Durand',
    role: 'librarian',
  });
  insertOverdue(library, paul);

  await signIn(page, ACCOUNTS.admin);
  await page.goto('/');
  await chooseLibrary(page, library.name);

  const row = overdueRows(page).filter({ hasText: 'Paul Durand' });
  await expect(row).toHaveCount(1);
  await expect(row.locator('.borrower-name')).toHaveText('Paul Durand');
  await expect(row.locator('.borrower-details')).toHaveCount(0);
});

test('US-02: with no overdue loan, the section says so', async ({ page }) => {
  const library = createLibrary('Dashboard First');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(
    overdueLoans(page).getByText('No overdue loans.', { exact: true }),
  ).toBeVisible();
  await expect(overdueLoans(page).locator('table')).toHaveCount(0);
  await expect(overdueLink(page)).toHaveCount(0);
});

test('US-02: choosing a library filters the overdue loans', async ({
  page,
}) => {
  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  insertOverdue(preschool, clara());
  insertOverdue(primary, daniel());

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans (1)');
  await expect(overdueRows(page)).toHaveCount(1);
  await expect(overdueRows(page).locator('.borrower-name')).toHaveText(
    'Daniel Smith',
  );
});

test('US-02: the link opens Borrowings on the "Late" filter', async ({
  page,
}) => {
  insertOverdue(createLibrary('Dashboard First'), clara());

  await openDashboardAsBob(page);
  await overdueLink(page).click();

  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?status=overdue',
  );
  await expect(lateChip(page)).toBeVisible();
  const pills = page.locator('tbody .status-pill');
  await expect(pills.first()).toBeVisible();
  await expect(
    pills.filter({ hasNotText: /^\s*Late \(\d+ days\)\s*$/ }),
  ).toHaveCount(0);

  await page.reload();
  await expect(lateChip(page)).toBeVisible();
});

async function expectLateLoanOf(page, student) {
  await page.locator('input[name="search"]').fill(student.firstName);
  await expect(
    page.getByRole('row').filter({ hasText: student.firstName }),
  ).toBeVisible();
  await expect(lateChip(page)).toBeVisible();
}

test('US-02: the link to Borrowings ignores the chosen library', async ({
  page,
}) => {
  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  const students = ['First', 'Second'].map(suffix => {
    const firstName = `Late${randomUUID().slice(0, 8)}`;
    return {
      firstName,
      id: createUser({ firstName, lastName: `Reader ${suffix}` }),
    };
  });
  insertOverdue(preschool, students[0].id);
  insertOverdue(primary, students[1].id);

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);
  await overdueLink(page).click();
  await expect(lateChip(page)).toBeVisible();

  await expectLateLoanOf(page, students[0]);
  await expectLateLoanOf(page, students[1]);
});
