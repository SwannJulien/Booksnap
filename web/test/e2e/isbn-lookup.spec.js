import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import { OPEN_LIBRARY_STUB_PORT } from './support/harness.js';
import { bookRow, searchCatalogFor, uniqueTitle } from './support/lifecycle-fixtures.js';
import { bookForm, fillCopyDetails, lookUp, submitBook } from './support/book-forms.js';
import {
  UPLOAD_COVER_PATH,
  openLibraryCover,
  openLibraryKnows,
  openLibraryUnreachable,
  resetOpenLibrary,
  storedCover,
  uniqueIsbn13,
  uploadCoverBytes,
} from './support/open-library.js';

const FAILURE_UNREACHABLE = 'Open Library could not be reached. Try again in a moment.';
const COVER_WARNING = 'The book was created, but its cover could not be saved.';

function lookupFailureModal(page) {
  return page.locator('lookup-failure-modal-bks');
}

function coverArea(page) {
  return page.locator('book-form-bks cover-upload-bks');
}

async function previewBytes(image) {
  const bytes = await image.evaluate(async element => {
    const response = await fetch(element.src);
    return [...new Uint8Array(await response.arrayBuffer())];
  });
  return Buffer.from(bytes);
}

function base64(buffer) {
  return buffer === null ? null : buffer.toString('base64');
}

async function expectStoredCover(page, isbn, expected) {
  await expect.poll(async () => base64(await storedCover(page, isbn))).toEqual(base64(expected));
}

test.describe('ISBN lookup through the server', () => {
  test.beforeEach(async () => {
    await resetOpenLibrary();
  });

  test('feat-12: the ISBN lookup fills in the form and shows the cover without the browser contacting Open Library', async ({
    page,
  }) => {
    const requested = [];
    page.on('request', request => requested.push(new URL(request.url())));
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], numberOfPages: 96, cover: 'a' });
    await signIn(page, ACCOUNTS.librarian);

    await lookUp(page, isbn);

    const form = bookForm(page);
    await expect(form.locator('#title')).toHaveValue(title);
    await expect(form.locator('#authors')).toHaveValue('Roald Dahl');
    await expect(form.locator('#numberOfPages')).toHaveValue('96');
    await expect(form.locator('#isbn')).toHaveValue(isbn);

    const preview = coverArea(page).locator('img.cover-preview');
    await expect(preview).toBeVisible();
    await expect.poll(() => preview.evaluate(image => image.naturalWidth)).toBeGreaterThan(0);
    expect(base64(await previewBytes(preview))).toEqual(base64(openLibraryCover('a')));

    // In the harness, Open Library is the fake on its own port: a request there counts too.
    const toOpenLibrary = requested.filter(
      url =>
        url.hostname.endsWith('openlibrary.org') || url.port === String(OPEN_LIBRARY_STUB_PORT),
    );
    expect(toOpenLibrary.map(url => url.href)).toEqual([]);
  });

  test('feat-12: a book added by ISBN lookup gets the Open Library cover of its ISBN', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], numberOfPages: 96, cover: 'a' });
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, isbn);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);

    await fillCopyDetails(page);
    await submitBook(page);

    await expect(page.locator('create-book-bks error-message-bks.cover-warning')).toHaveCount(0);
    await expectStoredCover(page, isbn, openLibraryCover('a'));

    await searchCatalogFor(page, title);
    await expect(bookRow(page, title).getByRole('img', { name: 'Book cover' })).toBeVisible();
  });

  test('feat-12: an unreachable Open Library is announced at ISBN lookup', async ({ page }) => {
    await openLibraryUnreachable();
    await signIn(page, ACCOUNTS.librarian);

    await lookUp(page, uniqueIsbn13());

    const modal = lookupFailureModal(page);
    await expect(modal.getByRole('dialog')).toBeVisible();
    await expect(modal.getByRole('alert')).toHaveText(FAILURE_UNREACHABLE);
    await expect(modal.getByRole('button', { name: 'Fill in the details manually' })).toBeVisible();
    await expect(modal.getByRole('button', { name: 'Try again' })).toBeVisible();
  });

  test('feat-12: trying the ISBN lookup again once Open Library is back fills in the form', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryUnreachable();
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, isbn);
    const modal = lookupFailureModal(page);
    await expect(modal.getByRole('alert')).toHaveText(FAILURE_UNREACHABLE);

    await resetOpenLibrary();
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], numberOfPages: 96 });
    await modal.getByRole('button', { name: 'Try again' }).click();

    await expect(bookForm(page).locator('#title')).toHaveValue(title);
    await expect(modal.getByRole('dialog')).toBeHidden();
  });

  test('feat-12: closing the lookup failure keeps the ISBN to correct it', async ({ page }) => {
    const isbn = uniqueIsbn13();
    await openLibraryUnreachable();
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, isbn);
    const modal = lookupFailureModal(page);
    await expect(modal.getByRole('dialog')).toBeVisible();

    await modal.getByRole('button', { name: 'Close modal' }).click();

    await expect(modal.getByRole('dialog')).toBeHidden();
    await expect(page.getByPlaceholder('Enter ISBN here')).toHaveValue(isbn);
  });

  test('feat-12: a book Open Library knows without a cover is saved without a cover', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, {
      title,
      authors: ['Roald Dahl'],
      numberOfPages: 96,
      cover: null,
    });
    await signIn(page, ACCOUNTS.librarian);

    await lookUp(page, isbn);

    await expect(bookForm(page).locator('#title')).toHaveValue(title);
    await expect(coverArea(page).locator('p.no-cover')).toHaveText('No cover available');

    await fillCopyDetails(page);
    await submitBook(page);

    await expect(page.locator('create-book-bks error-message-bks.cover-warning')).toHaveCount(0);
    expect(await storedCover(page, isbn)).toBeNull();
  });

  test('feat-12: a file chosen after the ISBN lookup replaces the Open Library cover', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], numberOfPages: 96, cover: 'a' });
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, isbn);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);

    const fileChooser = page.waitForEvent('filechooser');
    await coverArea(page).getByRole('button', { name: 'Change Cover' }).click();
    await (await fileChooser).setFiles(UPLOAD_COVER_PATH);
    await fillCopyDetails(page);
    await submitBook(page);

    await expectStoredCover(page, isbn, uploadCoverBytes());
  });

  test('feat-12: an ISBN corrected after the ISBN lookup gets the Open Library cover of its own ISBN', async ({
    page,
  }) => {
    const looked = uniqueIsbn13();
    const corrected = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(looked, {
      title,
      authors: ['Roald Dahl'],
      numberOfPages: 96,
      cover: 'a',
    });
    await openLibraryKnows(corrected, {
      title: uniqueTitle('Harry Potter'),
      authors: ['J. K. Rowling'],
      numberOfPages: 223,
      cover: 'b',
    });
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, looked);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);

    await bookForm(page).locator('#isbn').fill(corrected);
    await fillCopyDetails(page);
    await submitBook(page);

    await expectStoredCover(page, corrected, openLibraryCover('b'));
    expect(await storedCover(page, looked)).toBeNull();
  });

  test('feat-12: an ISBN corrected to one without an Open Library cover gives a book without a cover', async ({
    page,
  }) => {
    const looked = uniqueIsbn13();
    const corrected = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(looked, {
      title,
      authors: ['Roald Dahl'],
      numberOfPages: 96,
      cover: 'a',
    });
    await openLibraryKnows(corrected, {
      title: uniqueTitle('Harry Potter'),
      authors: ['J. K. Rowling'],
      numberOfPages: 223,
      cover: null,
    });
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, looked);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);

    await bookForm(page).locator('#isbn').fill(corrected);
    await fillCopyDetails(page);
    await submitBook(page);

    expect(await storedCover(page, corrected)).toBeNull();
    expect(await storedCover(page, looked)).toBeNull();
  });

  test('feat-12: a book entered by hand does not get the Open Library cover of its ISBN', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, { title, authors: ['Roald Dahl'], numberOfPages: 96, cover: 'a' });
    await signIn(page, ACCOUNTS.librarian);

    await page.goto('/add');
    await page.getByRole('button', { name: 'Fill Form' }).click();
    const form = bookForm(page);
    await form.locator('#title').fill(title);
    await form.locator('#authors').fill('Roald Dahl');
    await form.locator('#isbn').fill(isbn);
    await fillCopyDetails(page);
    await submitBook(page);

    expect(await storedCover(page, isbn)).toBeNull();
  });

  test('feat-12: an Open Library cover that cannot be saved leaves the book created, with a warning', async ({
    page,
  }) => {
    const isbn = uniqueIsbn13();
    const title = uniqueTitle('Fantastic Mr. Fox');
    await openLibraryKnows(isbn, {
      title,
      authors: ['Roald Dahl'],
      numberOfPages: 96,
      cover: 'oversized',
    });
    await signIn(page, ACCOUNTS.librarian);
    await lookUp(page, isbn);
    await expect(bookForm(page).locator('#title')).toHaveValue(title);

    await fillCopyDetails(page);
    await submitBook(page);

    await expect(
      page.locator('create-book-bks error-message-bks.cover-warning').getByRole('alert'),
    ).toHaveText(COVER_WARNING);
    expect(await storedCover(page, isbn)).toBeNull();
  });
});
