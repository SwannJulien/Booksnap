import { test, expect } from '@playwright/test';
import { ACCOUNTS } from './support/accounts.js';
import { signIn } from './support/sign-in.js';
import {
  bookRow,
  columnTexts,
  createBook,
  expandBook,
  searchCatalogFor,
} from './support/lifecycle-fixtures.js';
import { resetOpenLibrary } from './support/open-library.js';

const UNKNOWN_ISBN = '9781111111111';

test.describe('catalog copies', () => {
  test('adding a copy in another library updates the row and lists the library', async ({
    page,
  }) => {
    await signIn(page, ACCOUNTS.admin);
    const book = await createBook(page, 'Polish copy');

    await searchCatalogFor(page, book.title);
    const row = bookRow(page, book.title);
    await expect(row).toContainText('1 of 1 available');
    await expandBook(page, book.title);

    const copies = page.locator('copy-table-bks');
    await copies.getByRole('button', { name: 'Add new copy' }).click();

    const modal = page.locator('new-copy-modal-bks');
    await expect(modal.getByLabel('Section')).toHaveValue('Fiction');
    await modal.getByLabel('Library').selectOption({ label: 'Primary' });
    await modal.getByRole('button', { name: 'Add copy' }).click();

    await expect(row).toContainText('2 of 2 available');
    await expect
      .poll(() => columnTexts(copies, 'Library'))
      .toEqual(expect.arrayContaining(['Preschool', 'Primary']));
  });
});

test.describe('add a book by ISBN', () => {
  test('feat-12: an ISBN unknown to Open Library offers to fill in the form by hand', async ({
    page,
  }) => {
    await resetOpenLibrary();
    await signIn(page, ACCOUNTS.librarian);
    await page.goto('/add');
    await page.getByRole('button', { name: 'Enter ISBN' }).click();
    await page.getByPlaceholder('Enter ISBN here').fill(UNKNOWN_ISBN);
    await page.getByRole('button', { name: 'Submit ISBN' }).click();

    const modal = page.locator('lookup-failure-modal-bks');
    await expect(modal.getByRole('alert')).toHaveText(
      `No book with ISBN ${UNKNOWN_ISBN} was found on Open Library.`,
    );
    await expect(modal.getByRole('button', { name: 'Try again' })).toHaveCount(0);
    await modal.getByRole('button', { name: 'Fill in the details manually' }).click();

    await expect(modal.getByRole('dialog')).toBeHidden();

    await expect(page.locator('book-form-bks #isbn')).toHaveValue(UNKNOWN_ISBN);
    await expect(
      page.locator('book-form-bks #libraryId option', { hasText: 'Primary' }),
    ).toHaveCount(1);
  });
});

test.describe('sign-in screen', () => {
  test('the password can be shown and hidden again', async ({ page }) => {
    await page.goto('/login');
    const password = page.locator('#password');
    await password.fill('secret');

    await page.getByRole('button', { name: 'Show password' }).click();
    await expect(password).toHaveAttribute('type', 'text');

    await page.getByRole('button', { name: 'Hide password' }).click();
    await expect(password).toHaveAttribute('type', 'password');
  });
});

test.describe('phone layout', () => {
  test.use({ viewport: { width: 360, height: 740 } });

  for (const path of ['/catalog', '/users', '/archive', '/add']) {
    test(`${path} fits the screen and keeps every navigation entry reachable`, async ({ page }) => {
      await signIn(page, ACCOUNTS.admin);
      await page.goto(path);
      await page.waitForLoadState('networkidle');

      const widths = await page.evaluate(() => ({
        page: document.documentElement.scrollWidth,
        viewport: window.innerWidth,
      }));
      expect(widths.page).toBeLessThanOrEqual(widths.viewport);

      await page.getByRole('button', { name: 'Account menu', exact: true }).click();
      const signOut = await page.getByRole('button', { name: 'Sign out' }).boundingBox();
      expect(signOut.x + signOut.width).toBeLessThanOrEqual(widths.viewport);
    });
  }
});
