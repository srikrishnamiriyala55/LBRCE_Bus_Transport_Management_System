import { expect, test } from '@playwright/test';

test('the public home opens first and links directly to login and student registration', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your ride to campus starts here.' })).toBeVisible();
  const account = page.getByRole('navigation', { name: 'Account' });
  const campus = page.getByRole('img', { name: 'Aerial view of the LBRCE campus in Mylavaram' });
  await expect.poll(() => campus.evaluate(image => image.naturalWidth)).toBeGreaterThan(0);
  const wordmark = await page.locator('.transport-wordmark').boundingBox();
  expect((await account.boundingBox()).x).toBeGreaterThan(wordmark.x + wordmark.width);
  await account.getByRole('link', { name: 'Sign Up' }).click();
  await expect(page).toHaveURL(/\/signup$/);
  await expect(page.getByText('College ID card *')).toBeVisible();
  await page.reload();
  await expect(page.getByText('Student photo *')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Create Account', exact: true })).toBeDisabled();
  await page.getByRole('link', { name: 'Home', exact: true }).click();
  await account.getByRole('link', { name: 'Login', exact: true }).click();
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole('button', { name: 'Sign In', exact: true })).toBeVisible();
});

test('the mobile route directory searches all routes and reveals published pickup details', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/');
  const wordmark = await page.locator('.transport-wordmark').boundingBox();
  const account = await page.getByRole('navigation', { name: 'Account' }).boundingBox();
  expect(account.x).toBeGreaterThan(wordmark.x + wordmark.width);
  await page.getByRole('link', { name: 'Explore bus routes' }).click();
  const search = page.getByRole('searchbox', { name: 'Search by bus route or boarding point' });
  await search.fill('Gannavaram');
  await expect(page.getByRole('status')).toHaveText('2 routes found');
  await search.fill('J12');
  await expect(page.getByRole('status')).toHaveText('1 route found');
  await page.locator('#routes summary').click();
  const table = page.getByRole('table', { name: 'J12 boarding points and pickup times' });
  await expect(table.getByRole('cell', { name: 'Gannavaram', exact: true })).toBeVisible();
  await expect(table.getByRole('columnheader', { name: 'Pickup' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(390);
  await page.getByRole('button', { name: 'Clear route search' }).click();
  await page.getByRole('button', { name: 'View all routes' }).click();
  await expect(page.locator('#routes summary')).toHaveCount(36);
  await expect(page.getByRole('heading', { name: 'College contact' })).toBeVisible();
});
