import { test, expect } from '@playwright/test';
import { ACCOUNTS, E2E_PASSWORD } from './support/accounts.js';
import { signIn } from './support/sign-in.js';

test('feat-12: the password change cuts the new password at 64 characters and the current one at 72', async ({
  page,
}) => {
  const longText = 'abcdefghij'.repeat(10);
  await signIn(page, ACCOUNTS.librarian);
  await page.goto('/account');

  await page.locator('#currentPassword').fill(longText);
  await page.locator('#newPassword').fill(longText);
  await page.locator('#confirmPassword').fill(longText);

  await expect(page.locator('#currentPassword')).toHaveValue(longText.slice(0, 72));
  await expect(page.locator('#newPassword')).toHaveValue(longText.slice(0, 64));
  await expect(page.locator('#confirmPassword')).toHaveValue(longText.slice(0, 64));
});

test('feat-12: a new password too heavy with accents shows the server message', async ({
  page,
}) => {
  const accented = 'é'.repeat(40);
  await signIn(page, ACCOUNTS.librarian);
  await page.goto('/account');

  await page.locator('#currentPassword').fill(E2E_PASSWORD);
  await page.locator('#newPassword').fill(accented);
  await page.locator('#confirmPassword').fill(accented);
  await page.getByRole('button', { name: 'Change password', exact: true }).click();

  await expect(page.locator('account-view error-message-bks.error').getByRole('alert')).toHaveText(
    'Password must be at most 72 bytes long; accented letters count as two',
  );
});
