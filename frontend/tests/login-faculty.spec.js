import { expect, test } from '@playwright/test';

const admin = { id: 1, role: 'ADMIN', name: 'Test Admin', email: 'staff@example.invalid' };
const token = 'e30.' + Buffer.from(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' })).toString('base64') + '.test';

test('verified staff OTP never shows expired while the dashboard downloads', async ({ page }) => {
  let finishDashboard;
  const dashboardGate = new Promise(resolve => { finishDashboard = resolve; });
  await page.route('**/src/pages/admin/AdminDashboardPage.jsx*', async route => {
    await dashboardGate;
    await route.continue();
  });
  await page.route('**/api/auth/login', route => route.fulfill({
    json: { otpRequired: true, otpChallengeToken: 'test-challenge', user: admin },
  }));
  let verifications = 0;
  await page.route('**/api/auth/login/verify-otp', route => {
    verifications++;
    return route.fulfill({ json: { token, user: admin } });
  });
  await page.route('**/api/admin/dashboard', route => route.fulfill({ json: { data: {} } }));
  await page.goto('/login');
  await page.getByPlaceholder('Enter your ID').fill('auditadmin');
  await page.locator('#loginPassword').fill('TestOnly@1');
  await page.getByRole('button', { name: 'Sign In', exact: true }).click();
  await page.getByPlaceholder('Enter 6-digit OTP').fill('123456');
  try {
    await page.getByRole('button', { name: 'Verify and Sign In' }).click();
    await expect(page.getByPlaceholder('Enter 6-digit OTP')).toBeHidden();
    await expect(page.getByText(/OTP expired|invalid or expired OTP/i)).toHaveCount(0);
    expect(verifications).toBe(1);
  } finally {
    finishDashboard();
  }
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
});

test('faculty initial load does not refetch after resolving its default academic year', async ({ page }) => {
  await page.addInitScript(({ user, token }) => {
    localStorage.setItem('token', token);
    localStorage.setItem('user', JSON.stringify(user));
  }, { user: admin, token });
  const requests = [];
  await page.route('**/api/admin/faculty/**', route => {
    requests.push(new URL(route.request().url()).search);
    return route.fulfill({ json: { records: [], options: {
      academicYearId: 2, editable: true, years: [{ id: 2, active: true, yearName: '2026-27' }],
      buses: [], points: [],
    } } });
  });
  await page.goto('/admin/faculty');
  await expect(page.getByText('0 of 0 records')).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Academic Year' })).toHaveValue('2');
  expect(requests).toEqual(['']);
});
