import { expect } from '@playwright/test';
import { bookRow, searchCatalogFor } from './lifecycle-fixtures.js';

export function bookForm(page) {
  return page.locator('book-form-bks');
}

export async function lookUp(page, isbn) {
  await page.goto('/add');
  await page.getByRole('button', { name: 'Enter ISBN' }).click();
  await page.getByPlaceholder('Enter ISBN here').fill(isbn);
  await page.getByRole('button', { name: 'Submit ISBN' }).click();
}

export async function fillCopyDetails(page) {
  const form = bookForm(page);
  await form.locator('#type').selectOption({ label: 'Fiction' });
  await form.locator('#libraryId').selectOption({ label: 'Primary' });
  await form.locator('#sectionName').fill('Fiction');
}

export async function submitBook(page) {
  await bookForm(page).getByRole('button', { name: 'Submit', exact: true }).click();
  await expect(page.getByText('Book successfully created!')).toBeVisible();
}

export async function openUpdateForm(page, title) {
  await searchCatalogFor(page, title);
  await bookRow(page, title).getByRole('button', { name: 'More actions' }).click();
  await page.getByRole('menuitem', { name: 'Update book' }).click();
  const dialog = page.getByRole('dialog', { name: 'Update Book' });
  await expect(dialog.locator('book-form-bks #title')).toHaveValue(title);
  return dialog;
}

export async function saveUpdate(dialog) {
  await dialog.getByRole('button', { name: 'Update Book' }).click();
  await expect(dialog).toBeHidden();
}
