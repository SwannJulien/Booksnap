import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import { csrfToken, uniqueTitle } from './support/lifecycle-fixtures.js';
import { openUpdateForm, saveUpdate } from './support/book-forms.js';
import { uniqueIsbn13 } from './support/open-library.js';

function randomIsbn10() {
  return Array.from({ length: 10 }, () => Math.floor(Math.random() * 10)).join('');
}

async function createBookWithBothIsbns(page) {
  const book = {
    title: uniqueTitle('Edited ISBN'),
    isbn10: randomIsbn10(),
    isbn13: uniqueIsbn13(),
    isFiction: true,
    genres: [],
    authors: ['Edith Nesbit'],
    libraryId: 1,
    sectionName: 'Fiction',
  };
  const response = await page.request.post('/api/v1/books', {
    headers: { 'X-XSRF-TOKEN': await csrfToken(page) },
    data: book,
  });
  expect(response.ok(), `POST /api/v1/books -> ${response.status()}`).toBe(true);
  const { bookId } = await response.json();
  return { ...book, bookId };
}

async function savedBook(page, bookId) {
  const response = await page.request.get(`/api/v1/books/${bookId}`);
  expect(response.ok()).toBe(true);
  return response.json();
}

test.describe('edit a book', () => {
  test('feat-12: an ISBN corrected while editing a book is saved', async ({ page }) => {
    await signIn(page, ACCOUNTS.librarian);
    const book = await createBookWithBothIsbns(page);
    const corrected = uniqueIsbn13();

    const dialog = await openUpdateForm(page, book.title);
    await expect(dialog.locator('#isbn')).toHaveValue(book.isbn10);
    await dialog.locator('#isbn').fill(corrected);
    await saveUpdate(dialog);

    const saved = await savedBook(page, book.bookId);
    expect(saved.isbn13).toBe(corrected);
    expect(saved.isbn10).toBeNull();

    const reopened = await openUpdateForm(page, book.title);
    await expect(reopened.locator('#isbn')).toHaveValue(corrected);
  });

  test('feat-12: an ISBN corrected while editing a book is saved (an unchanged ISBN keeps the other one)', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.librarian);
    const book = await createBookWithBothIsbns(page);
    const newTitle = uniqueTitle('Edited ISBN');

    const dialog = await openUpdateForm(page, book.title);
    await dialog.locator('#title').fill(newTitle);
    await saveUpdate(dialog);

    const saved = await savedBook(page, book.bookId);
    expect(saved.title).toBe(newTitle);
    expect(saved.isbn10).toBe(book.isbn10);
    expect(saved.isbn13).toBe(book.isbn13);
  });

  test('feat-12: when editing a book, a validation refusal shows the server message', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.librarian);
    const book = await createBookWithBothIsbns(page);

    const dialog = await openUpdateForm(page, book.title);
    await dialog.locator('#genres').fill('abcdefghij'.repeat(30));
    const save = dialog.getByRole('button', { name: 'Update Book' });
    await expect(save).toBeEnabled();
    await save.click();

    await expect(dialog.locator('error-message-bks.update-error').getByRole('alert')).toHaveText(
      'Genre names must be at most 255 characters.',
    );
    await expect(dialog).toBeVisible();
  });
});
