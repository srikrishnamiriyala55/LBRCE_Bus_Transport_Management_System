import { expect, test } from '@playwright/test';

const admin = { id: 1, role: 'ADMIN', name: 'Test Admin', email: 'staff@example.invalid' };
const token = 'e30.' + Buffer.from(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' })).toString('base64') + '.test';

for (const width of [390, 1365]) {
  test(`registration displays the college crest in the header and centered above the form at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    await page.goto('/signup');
    const brand = page.getByRole('banner').getByRole('link', { name: /LBRCE/ });
    const crest = page.getByRole('img', { name: 'LBRCE college logo' });
    for (const logo of [brand.locator('img'), crest]) {
      await expect(logo).toBeVisible();
      await expect.poll(() => logo.evaluate(image => image.naturalWidth)).toBeGreaterThan(0);
    }
    const heading = await page.getByRole('heading', { name: 'Create your student account' }).boundingBox();
    const logo = await crest.boundingBox();
    expect(Math.abs(logo.x + logo.width / 2 - heading.x - heading.width / 2)).toBeLessThan(1);
    expect(logo.y + logo.height).toBeLessThanOrEqual(heading.y);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width);
  });
}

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
    const url = new URL(route.request().url());
    requests.push(`${url.pathname}${url.search}`);
    if (url.pathname.endsWith('/boarding-points')) {
      return route.fulfill({ json: [{ id: 5, busId: 7, status: 'ACTIVE', stationName: 'Test stop' }] });
    }
    return route.fulfill({ json: { records: [], options: {
      academicYearId: 2, editable: true, years: [{ id: 2, active: true, yearName: '2026-27' }],
      buses: [{ id: 7, busNumber: 'J7' }],
    } } });
  });
  await page.goto('/admin/faculty');
  await expect(page.getByText('0 of 0 records')).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Academic Year' })).toHaveValue('2');
  expect(requests).toEqual(['/api/admin/faculty/overview?compact=true']);
  await page.getByRole('button', { name: 'Add Faculty' }).click();
  await expect(page.getByRole('option', { name: 'Test stop' })).toHaveCount(1);
  expect(requests).toEqual([
    '/api/admin/faculty/overview?compact=true',
    '/api/admin/faculty/boarding-points?academicYearId=2&busId=7',
  ]);
});

test('staff login returns to the requested page and signing out clears another tab', async ({ page, context }) => {
  await context.route('**/api/auth/login', route => route.fulfill({ json: { user: admin, token } }));
  await context.route('**/api/admin/academic-years', route => route.fulfill({ json: [] }));
  await context.route('**/api/admin/transfers?*', route => route.fulfill({ json: [] }));
  await page.goto('/admin/transfers?status=CANCELLED');
  await page.getByPlaceholder('Enter your ID').fill('auditadmin');
  await page.locator('#loginPassword').fill('TestOnly@1');
  await page.getByRole('button', { name: 'Sign In', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\/transfers\?status=CANCELLED$/);
  const other = await context.newPage();
  await other.goto('/admin/transfers');
  await other.getByRole('button', { name: /Logout/i }).click();
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByPlaceholder('Enter your ID')).toBeVisible();
});
