import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import {
  borrow,
  copyRow,
  createBook,
  expandBook,
  searchCatalogFor,
} from './support/lifecycle-fixtures.js';

const LONG_TEXT = 'abcdefghij'.repeat(30);
const FIRST_255 = LONG_TEXT.slice(0, 255);

async function expectCut(input) {
  await input.fill(LONG_TEXT);
  await expect(input).toHaveValue(FIRST_255);
}

async function openCopyAction(page, book, action) {
  await searchCatalogFor(page, book.title);
  await expandBook(page, book.title);
  await copyRow(page, book.code).getByRole('button', { name: 'More actions' }).click();
  await page.getByRole('menuitem', { name: action }).click();
}

test('feat-12: the search fields stop at 255 characters', async ({ page }) => {
  await signIn(page, ACCOUNTS.admin);
  const toLend = await createBook(page, 'Search limits loan');
  const lent = await createBook(page, 'Search limits hold');
  await borrow(page, lent.copyId);

  await page.goto('/catalog');
  await expectCut(page.locator('search-bar-bks input[name="search"]'));
  await expectCut(page.locator('search-bar-bks input[name="genre"]'));

  await page.goto('/users');
  await expectCut(page.locator('users-view input[name="search"]'));

  await page.goto('/borrowings');
  await expectCut(page.locator('borrowing-view input[name="search"]'));

  await openCopyAction(page, toLend, 'Borrow book');
  await page.getByRole('button', { name: 'Yes', exact: true }).click();
  await expectCut(page.locator('loan-modal-bks input[name="student-search"]'));

  await openCopyAction(page, lent, 'Hold a book');
  await expectCut(page.locator('hold-modal-bks input[name="student-search"]'));
});
