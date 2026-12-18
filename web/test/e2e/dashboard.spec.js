import { randomUUID } from 'crypto';
import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import {
  bookIdByTitle,
  bookTitle,
  copyCode,
  createLibrary,
  createUser,
  deactivateUser,
  deleteCopyRow,
  insertBorrowing,
  insertCopy,
  insertHold,
  insertOverdueLoans,
  userIdByEmail,
} from './support/dashboard-fixtures.js';
import { signIn } from './support/sign-in.js';

const CARDS = ['Copies', 'On loan now', 'Overdue', 'Holds in queue', 'Ready for pickup'];

const overviewHeading = page => page.getByRole('heading', { level: 1, name: 'Library overview' });

const librarySelector = page => page.getByLabel('Library', { exact: true });

const selectedLibrary = page => librarySelector(page).locator('option:checked');

const card = (page, title) => page.getByRole('region', { name: title, exact: true });

const counter = (page, title) => card(page, title).locator('.counter-value');

const copiesSubtitle = page => card(page, 'Copies').locator('.counter-subtitle');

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
  await Promise.all(CARDS.map(title => expect(card(page, title)).toBeVisible()));
}

async function expectNoCard(page) {
  await Promise.all(CARDS.map(title => expect(card(page, title)).toHaveCount(0)));
}

test('feat-11: a librarian arrives on the dashboard', async ({ page }) => {
  await signIn(page, ACCOUNTS.librarian);

  await expect(page).toHaveURL(url => url.pathname === '/');
  await expect(overviewHeading(page)).toBeVisible();
  await expect(librarySelector(page)).toBeVisible();
  await expect(selectedLibrary(page)).toHaveText('All libraries');
  await expectFiveCards(page);
  await expect(page.getByText('Welcome to BookSnap')).toHaveCount(0);
});

test('feat-11: an administrator sees the same dashboard', async ({ page }) => {
  await signIn(page, ACCOUNTS.admin);
  await page.goto('/');

  await expect(overviewHeading(page)).toBeVisible();
  await expectFiveCards(page);
});

test('feat-11: a student keeps the current home screen', async ({ page }) => {
  await signIn(page, ACCOUNTS.user);
  await page.goto('/');

  await expect(page.getByText('Welcome to BookSnap')).toBeVisible();
  await expect(overviewHeading(page)).toHaveCount(0);
  await expect(librarySelector(page)).toHaveCount(0);
  await expectNoCard(page);
});

test('feat-11: "Copies" counts only owned copies, and "on the shelf" only borrowable ones', async ({
  page,
}) => {
  const primary = createLibrary('Dashboard Second');
  ['available', 'available', 'borrowed', 'on_hold', 'damaged', 'lost', 'removed'].forEach(status =>
    insertCopy(primary, status),
  );
  deleteCopyRow(insertCopy(primary, 'available'));

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(counter(page, 'Copies')).toHaveText('5');
  await expect(copiesSubtitle(page)).toHaveText('3 on the shelf');
});

test('feat-11: "On loan now" counts loans in progress, on time or overdue', async ({ page }) => {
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

test('feat-11: "Overdue" counts only overdue loans', async ({ page }) => {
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

test('feat-11: the "Overdue" card turns red when there are overdue loans', async ({ page }) => {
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
  const regularColor = await counter(page, 'Copies').evaluate(
    element => getComputedStyle(element).color,
  );
  await expect(overdue).toHaveCSS('color', regularColor);
});

test('feat-11: the hold cards count holds in the queue and ready for pickup', async ({ page }) => {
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

test('feat-11: the selector offers every library after "All libraries"', async ({ page }) => {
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

test('feat-11: choosing a library shows only its figures', async ({ page }) => {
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

test('feat-11: "All libraries" adds up every library', async ({ page }) => {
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

test('feat-11: a library with no activity shows zeros', async ({ page }) => {
  const annex = createLibrary('Dashboard Empty');

  await openDashboardAsBob(page);
  await chooseLibrary(page, annex.name);

  await Promise.all(CARDS.map(title => expect(counter(page, title)).toHaveText('0')));
  await expect(copiesSubtitle(page)).toHaveText('0 on the shelf');
});

test('feat-11: the library choice is not remembered', async ({ page }) => {
  await openDashboardAsBob(page);
  await chooseLibrary(page, 'Primary');

  await page.reload();

  await expect(overviewHeading(page)).toBeVisible();
  await expect(selectedLibrary(page)).toHaveText('All libraries');
});

test('feat-11: the figures cannot be loaded', async ({ page }) => {
  await page.route('**/api/v1/dashboard/counters*', route =>
    route.fulfill({ status: 500, body: '{}' }),
  );

  await signIn(page, ACCOUNTS.librarian);
  await page.goto('/');

  await expect(page.getByRole('alert')).toHaveText('Could not load the overview. Try again later.');
  await expectNoCard(page);
});

const overdueLoans = page => page.getByRole('region', { name: 'Overdue loans', exact: true });

const overdueTitle = page => overdueLoans(page).getByRole('heading', { level: 2 });

const overdueRows = page => overdueLoans(page).locator('tbody tr');

const overdueLink = page => page.getByRole('link', { name: 'See all overdue loans in Borrowings' });

const lateChip = page => page.getByRole('button', { name: 'Late', exact: true, pressed: true });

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

test('feat-11: overdue loans are listed from the oldest to the most recent', async ({ page }) => {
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

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('2');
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

test('feat-11: overdue loans with the same due date are sorted by borrower name', async ({
  page,
}) => {
  const library = createLibrary('Dashboard First');
  insertOverdue(library, clara(), 'current_date - 13');
  insertOverdue(library, henry(), 'current_date - 13');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('2');
  await expect(overdueRows(page).locator('.borrower-name')).toHaveText([
    'Henry Anderson',
    'Clara Dupont',
  ]);
});

test('feat-11: beyond 10 overdue loans, only the 10 oldest are shown', async ({ page }) => {
  const library = createLibrary('Dashboard First');
  const codesByDaysLate = insertOverdueLoans(
    library,
    clara(),
    Array.from({ length: 12 }, (_, index) => index + 1),
  );

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('12');
  await expect(overdueRows(page)).toHaveCount(10);
  await expect(overdueRows(page).filter({ hasText: codesByDaysLate.get(1) })).toHaveCount(0);
  await expect(overdueRows(page).filter({ hasText: codesByDaysLate.get(2) })).toHaveCount(0);
});

test('feat-11: a loan on time is not among the overdue loans', async ({ page }) => {
  const library = createLibrary('Dashboard First');
  insertBorrowing(insertCopy(library), 'borrowed', {
    startDate: 'current_date - 14',
    endDate: 'current_date',
    userId: clara(),
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('0');
  await expect(overdueLoans(page).getByText('Clara Dupont', { exact: true })).toHaveCount(0);
});

test('feat-11: a returned or lost loan is not among the overdue loans', async ({ page }) => {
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

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('0');
  await expect(overdueLoans(page).getByText('Clara Dupont', { exact: true })).toHaveCount(0);
});

test('feat-11: a borrower with no key stage or house has no second line', async ({ page }) => {
  const library = createLibrary('Dashboard First');
  const lastName = `Reader ${randomUUID().slice(0, 8)}`;
  const pablo = createUser({
    firstName: 'Pablo',
    lastName,
    role: 'librarian',
  });
  insertOverdue(library, pablo);

  await signIn(page, ACCOUNTS.admin);
  await page.goto('/');
  await chooseLibrary(page, library.name);

  const row = overdueRows(page).filter({ hasText: `Pablo ${lastName}` });
  await expect(row).toHaveCount(1);
  await expect(row.locator('.borrower-name')).toHaveText(`Pablo ${lastName}`);
  await expect(row.locator('.borrower-details')).toHaveCount(0);
});

test('feat-11: with no overdue loan, the section says so', async ({ page }) => {
  const library = createLibrary('Dashboard First');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(overdueLoans(page).getByText('No overdue loans.', { exact: true })).toBeVisible();
  await expect(overdueLoans(page).locator('table')).toHaveCount(0);
  await expect(overdueLink(page)).toHaveCount(0);
});

test('feat-11: choosing a library filters the overdue loans', async ({ page }) => {
  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  insertOverdue(preschool, clara());
  insertOverdue(primary, daniel());

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('1');
  await expect(overdueRows(page)).toHaveCount(1);
  await expect(overdueRows(page).locator('.borrower-name')).toHaveText('Daniel Smith');
});

test('feat-11: the link opens Borrowings on the "Late" filter', async ({ page }) => {
  insertOverdue(createLibrary('Dashboard First'), clara());

  await openDashboardAsBob(page);
  await overdueLink(page).click();

  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?status=overdue',
  );
  await expect(lateChip(page)).toBeVisible();
  const pills = page.locator('tbody .status-pill');
  await expect(pills.first()).toBeVisible();
  await expect(pills.filter({ hasNotText: /^\s*Late \(\d+ days\)\s*$/ })).toHaveCount(0);

  await page.reload();
  await expect(lateChip(page)).toBeVisible();
});

async function expectLateLoanOf(page, student) {
  await page.locator('input[name="search"]').fill(student.firstName);
  await expect(page.getByRole('row').filter({ hasText: student.firstName })).toBeVisible();
  await expect(lateChip(page)).toBeVisible();
}

test('feat-11: the link to Borrowings ignores the chosen library', async ({ page }) => {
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

const PERIODS = ['This week', 'This month', 'This quarter', 'School year'];

const FIXTURE_TITLES = [
  'Harry Potter',
  'Astrophysics for People in a Hurry',
  'Charlie and the Chocolate Factory',
  'Sapiens',
  'Murder on the Orient Express',
  'Leonardo da Vinci',
  'The Hobbit',
  'Seventeen Equations',
  'The Very Hungry Caterpillar',
  'Life on Earth',
];

const periodGroup = page => page.getByRole('group', { name: 'Period' });

const periodButton = (page, name) => periodGroup(page).getByRole('button', { name, exact: true });

const selectedPeriod = (page, name) =>
  page.getByRole('button', { name, exact: true, pressed: true });

const mostBorrowed = page => page.getByRole('region', { name: 'Most borrowed', exact: true });

const leastBorrowed = page => page.getByRole('region', { name: 'Least borrowed', exact: true });

const rankedBooks = region => region.getByRole('listitem');

async function choosePeriod(page, name) {
  await periodButton(page, name).click();
  await expect(selectedPeriod(page, name)).toBeVisible();
}

function borrowToday(copyId, times = 1) {
  for (let loan = 0; loan < times; loan += 1) {
    insertBorrowing(copyId, 'returned', {
      startDate: 'current_date',
      endDate: 'current_date',
    });
  }
}

function copiesOfEveryFixtureBook(library) {
  return new Map(
    FIXTURE_TITLES.map(title => [title, insertCopy(library, 'available', bookIdByTitle(title))]),
  );
}

test('feat-11: the default period is "This month"', async ({ page }) => {
  await openDashboardAsBob(page);

  await expect(periodGroup(page).getByRole('button')).toHaveText(PERIODS);
  await expect(selectedPeriod(page, 'This month')).toBeVisible();

  const title = page.getByRole('heading', {
    name: 'Most and least borrowed books',
    exact: true,
  });
  await expect(title).toBeVisible();
  await expect(
    mostBorrowed(page).getByRole('heading', {
      name: 'Most and least borrowed books',
    }),
  ).toHaveCount(0);
  await expect(
    leastBorrowed(page).getByRole('heading', {
      name: 'Most and least borrowed books',
    }),
  ).toHaveCount(0);

  const titleBox = await title.boundingBox();
  const groupBox = await periodGroup(page).boundingBox();
  expect(titleBox.y).toBeLessThan(groupBox.y + groupBox.height);
  expect(groupBox.y).toBeLessThan(titleBox.y + titleBox.height);
});

test("feat-11: the month's most borrowed books are ranked by number of loans", async ({ page }) => {
  const library = createLibrary('Dashboard Ranking');
  const [hobbit, sapiens, harryPotter] = ['The Hobbit', 'Sapiens', 'Harry Potter'].map(
    bookIdByTitle,
  );
  borrowToday(insertCopy(library, 'available', hobbit), 3);
  borrowToday(insertCopy(library, 'available', sapiens), 1);
  borrowToday(insertCopy(library, 'available', harryPotter), 2);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const rows = rankedBooks(mostBorrowed(page));
  await expect(rows.locator('.book-title')).toHaveText([
    bookTitle(hobbit),
    bookTitle(harryPotter),
    bookTitle(sapiens),
  ]);
  await expect(rows.locator('.loan-count')).toHaveText(['3', '2', '1']);
});

test('feat-11: changing the period recomputes the rankings', async ({ page }) => {
  const library = createLibrary('Dashboard Period');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);
  await choosePeriod(page, 'This week');

  await expect(mostBorrowed(page).getByText('No loans this week.', { exact: true })).toBeVisible();

  await choosePeriod(page, 'This quarter');
  await expect(
    mostBorrowed(page).getByText('No loans this quarter.', { exact: true }),
  ).toBeVisible();

  await choosePeriod(page, 'School year');
  await expect(
    mostBorrowed(page).getByText('No loans this school year.', {
      exact: true,
    }),
  ).toBeVisible();
});

test('feat-11: "Least borrowed" announces the number of books not borrowed and lists them first', async ({
  page,
}) => {
  const library = createLibrary('Dashboard Shelf');
  const copies = copiesOfEveryFixtureBook(library);
  borrowToday(copies.get('The Hobbit'), 3);
  borrowToday(copies.get('Sapiens'), 1);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const region = leastBorrowed(page);
  await expect(region.locator('.not-borrowed')).toHaveText('8 books not borrowed this month');
  const rows = rankedBooks(region);
  await expect(rows).toHaveCount(10);
  await expect(rows.locator('.loan-count')).toHaveText([...Array(8).fill('0'), '1', '3']);
  await expect(rows.nth(8).locator('.book-title')).toHaveText(bookTitle(bookIdByTitle('Sapiens')));
  await expect(rows.nth(9).locator('.book-title')).toHaveText(
    bookTitle(bookIdByTitle('The Hobbit')),
  );
});

test('feat-11: among books not borrowed, those asleep the longest come first', async ({ page }) => {
  const library = createLibrary('Dashboard Asleep');
  const [lifeOnEarth, sapiens, hobbit] = ['Life on Earth', 'Sapiens', 'The Hobbit'].map(
    bookIdByTitle,
  );
  insertCopy(library, 'available', lifeOnEarth);
  insertBorrowing(insertCopy(library, 'available', sapiens), 'returned', {
    startDate: "'2024-03-03'",
    endDate: "'2024-03-17'",
  });
  insertBorrowing(insertCopy(library, 'available', hobbit), 'returned', {
    startDate: "'2025-10-15'",
    endDate: "'2025-10-29'",
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const rows = rankedBooks(leastBorrowed(page));
  await expect(rows.locator('.book-title')).toHaveText([
    bookTitle(lifeOnEarth),
    bookTitle(sapiens),
    bookTitle(hobbit),
  ]);
  await expect(rows.locator('.last-borrowed')).toHaveText([
    'Never borrowed',
    'Last borrowed Mar 03, 2024',
    'Last borrowed Oct 15, 2025',
  ]);
});

test('feat-11: a single book not borrowed is announced in the singular', async ({ page }) => {
  const library = createLibrary('Dashboard Singular');
  copiesOfEveryFixtureBook(library).forEach((copyId, title) => {
    if (title !== 'Life on Earth') borrowToday(copyId);
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(leastBorrowed(page).locator('.not-borrowed')).toHaveText(
    '1 book not borrowed this month',
  );
});

test('feat-11: a library with no books says so', async ({ page }) => {
  const annex = createLibrary('Dashboard Annex');

  await openDashboardAsBob(page);
  await chooseLibrary(page, annex.name);

  await expect(mostBorrowed(page).getByText('No loans this month.', { exact: true })).toBeVisible();
  const region = leastBorrowed(page);
  await expect(region.getByText('No books in this library.', { exact: true })).toBeVisible();
  await expect(region.locator('.not-borrowed')).toHaveCount(0);
  await expect(region.getByText(/books? not borrowed/)).toHaveCount(0);
});

test('feat-11: changing the period changes neither the counters nor the overdue loans', async ({
  page,
}) => {
  const library = createLibrary('Dashboard Steady');
  insertBorrowing(insertCopy(library), 'borrowed');
  insertBorrowing(insertCopy(library), 'borrowed');
  insertOverdue(library, clara());

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);
  await expect(counter(page, 'On loan now')).toHaveText('3');
  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('1');

  const schoolYearStatistics = page.waitForResponse(
    response =>
      response.url().includes('/api/v1/dashboard/book-statistics') &&
      response.url().includes('period=school_year'),
  );
  await choosePeriod(page, 'School year');
  await schoolYearStatistics;

  await expect(counter(page, 'On loan now')).toHaveText('3');
  await expect(overdueTitle(page)).toHaveText('Overdue loans');
  await expect(counter(page, 'Overdue')).toHaveText('1');
});

test('feat-11: the period choice is not remembered', async ({ page }) => {
  await openDashboardAsBob(page);
  await choosePeriod(page, 'School year');

  await page.reload();

  await expect(selectedPeriod(page, 'This month')).toBeVisible();
});

const topReaders = page => page.getByRole('region', { name: 'Top readers', exact: true });

const housesSection = page => page.getByRole('region', { name: 'Houses', exact: true });

const keyStagesSection = page => page.getByRole('region', { name: 'Key stages', exact: true });

const readers = page => topReaders(page).getByRole('listitem');

const tableRows = region => region.locator('tbody tr');

const emma = () => userIdByEmail('emma.wilson@example.com');
const isla = () => userIdByEmail('isla.thomas@example.com');

function borrowTodayFor(library, userId, times) {
  const copyId = insertCopy(library);
  for (let loan = 0; loan < times; loan += 1) {
    insertBorrowing(copyId, 'returned', {
      startDate: 'current_date',
      endDate: 'current_date',
      userId,
    });
  }
}

async function expectTableRow(row, values) {
  const cells = row.locator('td');
  await Promise.all(values.map((value, index) => expect(cells.nth(index)).toHaveText(value)));
}

async function expectEveryLoanCountZero(region) {
  await expect(tableRows(region).first()).toBeVisible();
  await expect(
    tableRows(region)
      .locator('td:nth-child(2)')
      .filter({ hasNotText: /^\s*0\s*$/ }),
  ).toHaveCount(0);
}

test('feat-11: top readers are ranked by number of loans', async ({ page }) => {
  const library = createLibrary('Dashboard Readers');
  borrowTodayFor(library, clara(), 3);
  borrowTodayFor(library, daniel(), 5);
  borrowTodayFor(library, emma(), 1);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(readers(page).locator('.reader-name')).toHaveText([
    'Daniel Smith',
    'Clara Dupont',
    'Emma Wilson',
  ]);
  await expect(readers(page).locator('.reader-details')).toHaveText([
    'KS-4 · Dali',
    'KS-1 · Picasso',
    'Pre-school · Goya',
  ]);
  await expect(readers(page).locator('.loan-count')).toHaveText(['5', '3', '1']);
});

test('feat-11: houses are ranked by loans per student', async ({ page }) => {
  const library = createLibrary('Dashboard Houses');
  const tag = randomUUID().slice(0, 8);
  const house = name => `${name} ${tag}`;
  const students = [
    ['Clara', 'ks_1', 'Picasso', 2],
    ['Grace', 'ks_5', 'Picasso', 2],
    ['Daniel', 'ks_4', 'Dali', 5],
    ['Henry', 'ks_3', 'Dali', 0],
    ['Emma', 'pre_school', 'Goya', 1],
    ['Isla', 'ks_1', 'Goya', 1],
    ['Frank', 'ks_2', 'Velazquez', 3],
  ];
  students.forEach(([firstName, keyStage, houseName, times]) => {
    const userId = createUser({
      firstName,
      lastName: `Reader ${tag}`,
      keyStage,
      house: house(houseName),
    });
    if (times > 0) borrowTodayFor(library, userId, times);
  });

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const region = housesSection(page);
  await expect(region.getByRole('columnheader')).toHaveText([
    'House',
    'Loans',
    'Students',
    'Per student',
  ]);
  const rows = tableRows(region);
  await expectTableRow(rows.nth(0), [house('Velazquez'), '3', '1', '3.0']);
  await expectTableRow(rows.nth(1), [house('Dali'), '5', '2', '2.5']);
  await expectTableRow(rows.nth(2), [house('Picasso'), '4', '2', '2.0']);
  await expectTableRow(rows.nth(3), [house('Goya'), '2', '2', '1.0']);
});

test('feat-11: a student with no house does not appear in "Houses" but remains a reader', async ({
  page,
}) => {
  const library = createLibrary('Dashboard Houseless');
  const lastName = `Reader ${randomUUID().slice(0, 8)}`;
  const lionel = createUser({ firstName: 'Lionel', lastName });
  borrowTodayFor(library, lionel, 7);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const first = readers(page).first();
  await expect(first.locator('.reader-name')).toHaveText(`Lionel ${lastName}`);
  await expect(first.locator('.reader-details')).toHaveCount(0);
  await expectEveryLoanCountZero(housesSection(page));
  await expectEveryLoanCountZero(keyStagesSection(page));
});

test('feat-11: key stages follow the same rule as houses', async ({ page }) => {
  const library = createLibrary('Dashboard Stages');
  borrowTodayFor(library, clara(), 1);
  borrowTodayFor(library, isla(), 1);
  borrowTodayFor(library, daniel(), 4);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const region = keyStagesSection(page);
  await expect(region.getByRole('columnheader')).toHaveText([
    'Key stage',
    'Loans',
    'Students',
    'Per student',
  ]);
  const rows = tableRows(region);
  await expectTableRow(rows.nth(0), ['KS-4', '4']);
  await expectTableRow(rows.nth(1), ['KS-1', '2']);
});

test('feat-11: changing the period recomputes the three rankings', async ({ page }) => {
  const library = createLibrary('Dashboard Weekly');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);
  await choosePeriod(page, 'This week');

  await expect(topReaders(page).getByText('No loans this week.', { exact: true })).toBeVisible();
});

test('feat-11: with no loans in the period, "Top readers" says so', async ({ page }) => {
  const library = createLibrary('Dashboard Quiet');

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(topReaders(page).getByText('No loans this month.', { exact: true })).toBeVisible();
  await expectEveryLoanCountZero(housesSection(page));
  await expect(
    tableRows(housesSection(page))
      .locator('td:nth-child(4)')
      .filter({ hasNotText: /^\s*0\.0\s*$/ }),
  ).toHaveCount(0);
});

test('feat-11: with no active student in a house, the section says so', async ({ page }) => {
  await page.route('**/api/v1/dashboard/reader-statistics*', route =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ topReaders: [], houses: [], keyStages: [] }),
    }),
  );

  await openDashboardAsBob(page);

  await expect(housesSection(page).getByText('No houses yet.', { exact: true })).toBeVisible();
  await expect(housesSection(page).locator('table')).toHaveCount(0);
  await expect(
    keyStagesSection(page).getByText('No key stages yet.', { exact: true }),
  ).toBeVisible();
  await expect(keyStagesSection(page).locator('table')).toHaveCount(0);
});

const houseRow = (page, name) => tableRows(housesSection(page)).filter({ hasText: name });

const uniqueHouse = name => `${name} ${randomUUID().slice(0, 8)}`;

test('feat-11: a deactivated student stays in the rankings but not in the headcount', async ({
  page,
}) => {
  const library = createLibrary('Dashboard Deactivated');
  const goya = uniqueHouse('Goya');
  const lastName = `Reader ${randomUUID().slice(0, 8)}`;
  const deactivated = createUser({
    firstName: 'Ines',
    lastName,
    keyStage: 'ks_1',
    house: goya,
  });
  const stillActive = createUser({
    firstName: 'Eva',
    lastName,
    keyStage: 'pre_school',
    house: goya,
  });
  borrowTodayFor(library, deactivated, 4);
  deactivateUser(deactivated);
  borrowTodayFor(library, stillActive, 2);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  const inesRow = readers(page).filter({ hasText: `Ines ${lastName}` });
  await expect(inesRow.locator('.loan-count')).toHaveText('4');
  await expect(houseRow(page, goya)).toHaveCount(1);
  await expectTableRow(houseRow(page, goya), [goya, '6', '1', '6.0']);
});

test('feat-11: a house with no loans in the period is listed at zero', async ({ page }) => {
  const library = createLibrary('Dashboard Idle');
  const goya = uniqueHouse('Goya');
  const lastName = `Reader ${randomUUID().slice(0, 8)}`;
  createUser({ firstName: 'Eva', lastName, house: goya });
  createUser({ firstName: 'Ines', lastName, house: goya });
  borrowTodayFor(library, clara(), 1);

  await openDashboardAsBob(page);
  await chooseLibrary(page, library.name);

  await expect(houseRow(page, goya)).toHaveCount(1);
  await expectTableRow(houseRow(page, goya), [goya, '0', '2', '0.0']);
});

test("feat-11: in one library, loans are filtered but the headcount stays the whole school's", async ({
  page,
}) => {
  const preschool = createLibrary('Dashboard First');
  const primary = createLibrary('Dashboard Second');
  const dali = uniqueHouse('Dali');
  const lastName = `Reader ${randomUUID().slice(0, 8)}`;
  const reader = createUser({
    firstName: 'Dorian',
    lastName,
    keyStage: 'ks_4',
    house: dali,
  });
  createUser({
    firstName: 'Hugo',
    lastName,
    keyStage: 'ks_3',
    house: dali,
  });
  borrowTodayFor(preschool, reader, 2);
  borrowTodayFor(primary, reader, 1);

  await openDashboardAsBob(page);
  await chooseLibrary(page, primary.name);

  await expect(readers(page).locator('.reader-name')).toHaveText([`Dorian ${lastName}`]);
  await expect(readers(page).locator('.loan-count')).toHaveText(['1']);
  await expect(houseRow(page, dali)).toHaveCount(1);
  await expectTableRow(houseRow(page, dali), [dali, '1', '2', '0.5']);
});

const cardLink = (page, title) => card(page, title).getByRole('link', { name: title, exact: true });

const selectedTab = (page, name) => page.getByRole('tab', { name, exact: true, selected: true });

const pressedChip = (page, name) => page.getByRole('button', { name, exact: true, pressed: true });

const rowOf = (page, firstName) => page.getByRole('row').filter({ hasText: firstName });

function twoStudents() {
  const token = `Click${randomUUID().slice(0, 8)}`;
  return {
    token,
    first: {
      firstName: `${token}a`,
      id: createUser({ firstName: `${token}a`, lastName: 'Reader' }),
    },
    second: {
      firstName: `${token}b`,
      id: createUser({ firstName: `${token}b`, lastName: 'Reader' }),
    },
  };
}

async function searchFor(page, text) {
  await page.getByPlaceholder('Search by name, email, or user ID...').fill(text);
}

async function backToDashboard(page) {
  await page.goBack();
  await expect(page).toHaveURL(url => url.pathname === '/');
  await expect(overviewHeading(page)).toBeVisible();
}

test('feat-15: the Copies card opens the catalogue', async ({ page }) => {
  await openDashboardAsBob(page);

  await cardLink(page, 'Copies').click();

  await expect(page).toHaveURL(url => url.pathname === '/catalog');
  await expect(page.getByRole('heading', { level: 1, name: 'Library Catalog' })).toBeVisible();
});

test('feat-15: the loan cards open Borrowings on the matching loan filter', async ({ page }) => {
  const library = createLibrary('Clickable Loans');
  const { token, first: onTime, second: late } = twoStudents();
  insertBorrowing(insertCopy(library), 'borrowed', { userId: onTime.id });
  insertBorrowing(insertCopy(library), 'overdue', {
    startDate: 'current_date - 20',
    endDate: 'current_date - 6',
    userId: late.id,
  });

  await openDashboardAsBob(page);
  await cardLink(page, 'On loan now').click();

  await expect(page).toHaveURL(url => url.pathname === '/borrowings' && url.search === '');
  await expect(selectedTab(page, 'Borrowed')).toBeVisible();
  await expect(pressedChip(page, 'All Loans')).toBeVisible();
  await searchFor(page, token);
  await expect(rowOf(page, onTime.firstName)).toBeVisible();
  await expect(rowOf(page, late.firstName)).toBeVisible();
  await expect(pressedChip(page, 'All Loans')).toBeVisible();

  await backToDashboard(page);
  await cardLink(page, 'Overdue').click();

  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?status=overdue',
  );
  await expect(selectedTab(page, 'Borrowed')).toBeVisible();
  await expect(pressedChip(page, 'Late')).toBeVisible();
  await searchFor(page, token);
  await expect(rowOf(page, late.firstName)).toBeVisible();
  await expect(rowOf(page, onTime.firstName)).toHaveCount(0);
  await expect(pressedChip(page, 'Late')).toBeVisible();
});

test('feat-15: the hold cards open the On Hold tab on the matching filter', async ({ page }) => {
  const library = createLibrary('Clickable Holds');
  const { token, first: waiting, second: ready } = twoStudents();
  insertHold(library, 'pending', { userId: waiting.id });
  insertHold(library, 'active', { copyId: insertCopy(library), userId: ready.id });

  await openDashboardAsBob(page);
  await cardLink(page, 'Holds in queue').click();

  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?tab=holds&status=pending',
  );
  await expect(selectedTab(page, 'On Hold')).toBeVisible();
  await expect(pressedChip(page, 'Waiting')).toBeVisible();
  await searchFor(page, token);
  await expect(rowOf(page, waiting.firstName)).toBeVisible();
  await expect(rowOf(page, ready.firstName)).toHaveCount(0);
  await expect(pressedChip(page, 'Waiting')).toBeVisible();

  await backToDashboard(page);
  await cardLink(page, 'Ready for pickup').click();

  await expect(page).toHaveURL(
    url => url.pathname === '/borrowings' && url.search === '?tab=holds&status=active',
  );
  await expect(selectedTab(page, 'On Hold')).toBeVisible();
  await expect(pressedChip(page, 'Ready')).toBeVisible();
  await searchFor(page, token);
  await expect(rowOf(page, ready.firstName)).toBeVisible();
  await expect(rowOf(page, waiting.firstName)).toHaveCount(0);
  await expect(pressedChip(page, 'Ready')).toBeVisible();
});

test('feat-15: a card opens its list for every library, whichever library is selected', async ({
  page,
}) => {
  const libraryA = createLibrary('Clickable First');
  const libraryB = createLibrary('Clickable Second');
  const { token, first, second } = twoStudents();
  insertOverdue(libraryA, first.id);
  insertOverdue(libraryB, second.id);

  await openDashboardAsBob(page);
  await chooseLibrary(page, libraryA.name);
  await expect(counter(page, 'Overdue')).toHaveText('1');

  await cardLink(page, 'Overdue').click();

  await expect(pressedChip(page, 'Late')).toBeVisible();
  await searchFor(page, token);
  await expect(rowOf(page, first.firstName)).toBeVisible();
  await expect(rowOf(page, second.firstName)).toBeVisible();
});
