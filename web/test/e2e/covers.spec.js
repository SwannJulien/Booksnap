import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import { DEMO_FRONTEND_PORT } from './support/harness.js';
import {
  bookRow,
  createBook,
  csrfToken,
  searchCatalogFor,
  uniqueTitle,
} from './support/lifecycle-fixtures.js';
import {
  bookForm,
  fillCopyDetails,
  lookUp,
  openUpdateForm,
  saveUpdate,
  submitBook,
} from './support/book-forms.js';
import {
  openLibraryCover,
  openLibraryKnows,
  resetOpenLibrary,
  storedCover,
  uniqueIsbn13,
} from './support/open-library.js';

const REFUSAL = 'Covers cannot be changed in demo mode.';
const NO_FILE_CHOOSER_WAIT_MS = 1500;

const coverArea = scope => scope.locator('book-form-bks cover-upload-bks');
const changeCover = scope => coverArea(scope).getByRole('button', { name: 'Change Cover' });

function base64(buffer) {
  return buffer === null ? null : buffer.toString('base64');
}

async function expectStoredCover(page, isbn, expected) {
  await expect.poll(async () => base64(await storedCover(page, isbn))).toEqual(base64(expected));
}

// Counts the demo-mode reads still in flight. A read is over once its answer has been handed
// to the page: the decrement waits for the next task, after the caller's continuations.
function countDemoModeReads() {
  window.pendingDemoModeReads = 0;
  const originalFetch = window.fetch;
  window.fetch = async (...args) => {
    const url = String(args[0] instanceof Request ? args[0].url : args[0]);
    if (!url.includes('/api/v1/demo-mode')) {
      return originalFetch(...args);
    }
    window.pendingDemoModeReads += 1;
    const settled = () =>
      setTimeout(() => {
        window.pendingDemoModeReads -= 1;
      });
    let response;
    try {
      response = await originalFetch(...args);
    } catch (error) {
      settled();
      throw error;
    }
    if (!response.ok) {
      settled();
      return response;
    }
    const json = response.json.bind(response);
    response.json = () => json().finally(settled);
    return response;
  };
}

// The scenarios' Given: the demo mode is known when the visitor clicks.
async function waitForDemoModeKnown(page, scope) {
  await expect(changeCover(scope)).toBeVisible();
  await expect.poll(() => page.evaluate(() => window.pendingDemoModeReads)).toBe(0);
}

async function expectNoFileChooser(page, click) {
  let opened = false;
  page.on('filechooser', () => {
    opened = true;
  });
  const fileChooser = page
    .waitForEvent('filechooser', { timeout: NO_FILE_CHOOSER_WAIT_MS })
    .then(() => true)
    .catch(() => false);
  await click();
  expect(await fileChooser).toBe(false);
  expect(opened).toBe(false);
}

async function expectFileChooser(page, click) {
  const fileChooser = page.waitForEvent('filechooser');
  await click();
  await fileChooser;
}

async function signInAs(page, label) {
  await page.goto('/login');
  await page.getByRole('button', { name: `Sign in as ${label}` }).click();
  await page.waitForURL(url => url.pathname !== '/login');
}

async function openFillForm(page) {
  await page.goto('/add');
  await page.getByRole('button', { name: 'Fill Form' }).click();
}

// The demo instance refuses covers sent from a file: the cover comes from Open Library.
async function createBookWithCover(page) {
  const book = {
    title: uniqueTitle('Covered Book'),
    isbn13: uniqueIsbn13(),
    isFiction: true,
    genres: [],
    authors: ['Edith Nesbit'],
    libraryId: 1,
    sectionName: 'Fiction',
  };
  const created = await page.request.post('/api/v1/books', {
    headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
    data: book,
  });
  expect(created.ok(), `POST /api/v1/books -> ${created.status()}`).toBe(true);
  await openLibraryKnows(book.isbn13, { title: book.title, cover: 'a' });
  const imported = await page.request.post(`/api/v1/covers/open-library?isbn=${book.isbn13}`, {
    headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
  });
  expect(imported.status(), 'POST /api/v1/covers/open-library').toBe(201);
  return book;
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(countDemoModeReads);
});

test.describe('covers in demo mode', () => {
  test.use({ baseURL: `http://127.0.0.1:${DEMO_FRONTEND_PORT}` });

  test.beforeEach(async () => {
    await resetOpenLibrary();
  });

  test('feat-12: in demo mode, Change Cover in the add form shows the refusal instead of opening a file picker', async ({
    page,
  }) => {
    await signInAs(page, 'Librarian');
    await openFillForm(page);
    await waitForDemoModeKnown(page, page);

    await expectNoFileChooser(page, () => changeCover(page).click());

    await expect(coverArea(page).getByText(REFUSAL)).toBeVisible();
    await expect(coverArea(page).locator('p.no-cover')).toHaveText('No cover available');
    await expect(coverArea(page).locator('input[type=file]')).toHaveCount(0);
  });

  test('feat-12: in demo mode, Change Cover in the edit form shows the refusal instead of opening a file picker', async ({
    page,
  }) => {
    await signInAs(page, 'Librarian');
    const book = await createBookWithCover(page);

    const dialog = await openUpdateForm(page, book.title);
    await expect(coverArea(dialog).locator('img.cover-preview')).toBeVisible();
    await waitForDemoModeKnown(page, dialog);
    await expectNoFileChooser(page, () => changeCover(dialog).click());

    await expect(coverArea(dialog).getByText(REFUSAL)).toBeVisible();
    await expect(coverArea(dialog).locator('img.cover-preview')).toBeVisible();
    await expect(coverArea(dialog).locator('input[type=file]')).toHaveCount(0);
  });

  test('feat-12: in demo mode, a book added by ISBN lookup gets its Open Library cover', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], cover: 'a' });
    await signInAs(page, 'Librarian');

    await lookUp(page, isbn);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);
    await expect(coverArea(page).locator('img.cover-preview')).toBeVisible();
    await expect(changeCover(page)).toBeVisible();

    await fillCopyDetails(page);
    await submitBook(page);

    await expect(page.locator('create-book-bks error-message-bks.cover-warning')).toHaveCount(0);
    await expectStoredCover(page, isbn, openLibraryCover('a'));
    await searchCatalogFor(page, title);
    await expect(bookRow(page, title).getByRole('img', { name: 'Book cover' })).toBeVisible();
  });

  test('feat-12: in demo mode, Change Cover opens no file picker while the mode is not known yet', async ({
    page,
  }) => {
    await signInAs(page, 'Librarian');
    // The sign-in screen reads the mode too: the answer is held back only from here on.
    await page.route('**/api/v1/demo-mode', () => new Promise(() => {}));

    await openFillForm(page);
    await expectNoFileChooser(page, () => changeCover(page).click());

    await page.unrouteAll({ behavior: 'ignoreErrors' });
  });

  test("feat-12: in demo mode, a book's cover still follows a change of ISBN", async ({ page }) => {
    await signInAs(page, 'Librarian');
    const book = await createBookWithCover(page);
    const newIsbn = uniqueIsbn13();

    const dialog = await openUpdateForm(page, book.title);
    await dialog.locator('#isbn').fill(newIsbn);
    await saveUpdate(dialog);

    await expectStoredCover(page, newIsbn, openLibraryCover('a'));
    await searchCatalogFor(page, book.title);
    await expect(bookRow(page, book.title).getByRole('img', { name: 'Book cover' })).toBeVisible();
  });
});

test.describe('covers outside demo mode', () => {
  test('feat-12: outside demo mode, Change Cover opens a file picker in both forms', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.librarian);
    const book = await createBook(page, 'Cover Picker');

    await openFillForm(page);
    await waitForDemoModeKnown(page, page);
    await expectFileChooser(page, () => changeCover(page).click());
    await expect(page.getByText(REFUSAL)).toHaveCount(0);

    const dialog = await openUpdateForm(page, book.title);
    await waitForDemoModeKnown(page, dialog);
    await expectFileChooser(page, () => changeCover(dialog).click());
    await expect(page.getByText(REFUSAL)).toHaveCount(0);
  });
});
