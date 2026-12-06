import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    const payload = btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }));
    localStorage.setItem('token', 'e30.' + payload + '.test');
    localStorage.setItem('user', JSON.stringify({ role: 'INCHARGE', name: 'Test In-Charge' }));
  });
});

for (const section of ['students', 'applications', 'fees', 'payments', 'passes', 'transfers']) {
  test(`in-charge ${section} sends academic year, department and study year together`, async ({ page }) => {
    await page.route('**/api/incharge/**', route => {
      const { pathname } = new URL(route.request().url());
      if (pathname.endsWith('/academic-years')) {
        return route.fulfill({ json: [
          { id: 2, yearName: '2026-27', active: true }, { id: 1, yearName: '2025-26', active: false },
        ] });
      }
      const pagedSection = ['students', 'applications', 'transfers'].includes(section);
      return route.fulfill({ json: pagedSection ? { content: [] } : [] });
    });
    const initial = page.waitForResponse(response =>
      new URL(response.url()).pathname === '/api/incharge/' + section);
    await page.goto('/incharge/' + section);
    await initial;
    await page.getByRole('option', { name: '2025-26', exact: true }).locator('..').selectOption('1');
    await page.getByRole('combobox', { name: 'Filter by department' }).selectOption('MBA');
    const filtered = page.waitForResponse(response => {
      const { pathname, searchParams } = new URL(response.url());
      return pathname === '/api/incharge/' + section && searchParams.get('academicYearId') === '1'
        && searchParams.get('branch') === 'MBA' && searchParams.get(section === 'students' ? 'year' : 'studyYear') === '2';
    });
    await page.getByRole('combobox', { name: 'Filter by study year' }).selectOption('2');
    expect((await filtered).ok()).toBe(true);
  });
}

test('the in-charge photo can display before profile details finish', async ({ page }) => {
  let releaseProfile;
  const profilePending = new Promise(resolve => { releaseProfile = resolve; });
  await page.route('**/api/incharge/profile', async route => {
    await profilePending;
    await route.fulfill({ json: { teacherId: 'TCH001', name: 'Test In-Charge personal details' } });
  });
  await page.route('**/api/incharge/profile/photo', route => route.fulfill({
    contentType: 'image/gif',
    body: Buffer.from('R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7', 'base64'),
  }));
  try {
    await page.goto('/incharge/profile');
    await expect(page.getByRole('img', { name: 'In-charge profile photo' }))
      .toHaveJSProperty('naturalWidth', 1);
    await expect(page.getByText('Loading profile details…')).toBeVisible();
  } finally {
    releaseProfile();
  }
  await expect(page.getByText('Test In-Charge personal details')).toBeVisible();
});

test('the in-charge profile stays visible while a slow photo loads and if it is missing', async ({ page }) => {
  await page.route('**/api/incharge/profile', route => route.fulfill({
    json: { teacherId: 'TCH001', name: 'Test In-Charge personal details' },
  }));
  let releasePhoto;
  const photoPending = new Promise(resolve => { releasePhoto = resolve; });
  await page.route('**/api/incharge/profile/photo', async route => {
    await photoPending;
    await route.fulfill({ status: 404 });
  });
  try {
    await page.goto('/incharge/profile');
    await expect(page.getByText('Test In-Charge personal details')).toBeVisible();
    await expect(page.getByRole('status').filter({ hasText: 'Loading photo…' })).toBeVisible();
  } finally {
    releasePhoto();
  }
  await expect(page.getByText('Photo unavailable')).toBeVisible();
  await expect(page.getByText('Test In-Charge personal details')).toBeVisible();
});
