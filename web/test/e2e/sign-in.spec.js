import { test, expect } from '@playwright/test';

test('feat-12: the sign-in form cuts the email at 254 characters and the password at 72', async ({
  page,
}) => {
  const longText = 'abcdefghij'.repeat(30);
  await page.goto('/login');

  await page.locator('#email').fill(longText);
  await page.locator('#password').fill(longText);

  await expect(page.locator('#email')).toHaveValue(longText.slice(0, 254));
  await expect(page.locator('#password')).toHaveValue(longText.slice(0, 72));
});
