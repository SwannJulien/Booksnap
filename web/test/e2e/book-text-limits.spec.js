import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import { bookForm, fillCopyDetails } from './support/book-forms.js';
import {
  copyRow,
  createBook,
  expandBook,
  searchCatalogFor,
  uniqueTitle,
} from './support/lifecycle-fixtures.js';
import { uniqueIsbn13 } from './support/open-library.js';

const LONG_TEXT = 'abcdefghij'.repeat(30);
const FIRST_255 = LONG_TEXT.slice(0, 255);

async function openManualForm(page) {
  await page.goto('/add');
  await page.getByRole('button', { name: 'Fill Form' }).click();
  return bookForm(page);
}

test.describe('book text limits', () => {
  test('feat-12: the book form cuts the title, the publisher and the section at 255 characters', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.librarian);
    const form = await openManualForm(page);

    await form.locator('#title').fill(LONG_TEXT);
    await form.locator('#publisher').fill(LONG_TEXT);
    await form.locator('#sectionName').fill(LONG_TEXT);

    await expect(form.locator('#title')).toHaveValue(FIRST_255);
    await expect(form.locator('#publisher')).toHaveValue(FIRST_255);
    await expect(form.locator('#sectionName')).toHaveValue(FIRST_255);
  });

  test('feat-12: the section fields of a copy stop at 255 characters', async ({ page }) => {
    await signIn(page, ACCOUNTS.librarian);
    const book = await createBook(page, 'Text limits copy');

    await searchCatalogFor(page, book.title);
    await expandBook(page, book.title);
    await page.locator('copy-table-bks').getByRole('button', { name: 'Add new copy' }).click();
    const newCopy = page.locator('new-copy-modal-bks');
    await newCopy.locator('#new-copy-section').fill(LONG_TEXT);
    await expect(newCopy.locator('#new-copy-section')).toHaveValue(FIRST_255);
    await newCopy.getByRole('button', { name: 'Cancel' }).click();

    await copyRow(page, book.code).getByRole('button', { name: 'More actions' }).click();
    await page.getByRole('menuitem', { name: 'Update section' }).click();
    const sectionModal = page.locator('copy-section-modal-bks');
    await sectionModal.locator('#new-section-name').fill(LONG_TEXT);
    await expect(sectionModal.locator('#new-section-name')).toHaveValue(FIRST_255);
  });

  test('feat-12: an author too long typed in the form shows the server message', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.librarian);
    const form = await openManualForm(page);

    await form.locator('#title').fill(uniqueTitle('Text limits author'));
    await form.locator('#authors').fill(LONG_TEXT);
    await form.locator('#isbn').fill(uniqueIsbn13());
    await fillCopyDetails(page);
    await form.getByRole('button', { name: 'Submit', exact: true }).click();

    await expect(page.locator('create-book-bks .modal-error .error-message')).toHaveText(
      'Author names must be at most 255 characters.',
    );
  });
});
