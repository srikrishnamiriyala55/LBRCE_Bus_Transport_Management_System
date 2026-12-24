import { expect, test } from '@playwright/test';

const historyTitle = 'My Academic & Transportation History';

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    const payload = btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }));
    localStorage.setItem('token', 'e30.' + payload + '.test');
    localStorage.setItem('user', JSON.stringify({ role: 'STUDENT', name: 'Test Student', rollNumber: 'STU001' }));
  });
  await page.route('**/api/student/dashboard', route => route.fulfill({ json: { transportationStatus: 'ALLOCATED' } }));
});

test('the dashboard and student menu share one data request', async ({ page }) => {
  let requests = 0;
  await page.route('**/api/student/dashboard', route => {
    requests++;
    return route.fulfill({ json: { transportationStatus: 'ALLOCATED', busNumber: 'J19' } });
  });
  await page.goto('/student/dashboard');
  await expect(page.getByText('J19', { exact: true })).toBeVisible();
  await expect(page.getByRole('complementary', { name: 'Role navigation' }).getByRole('link', { name: 'Transfers' })).toBeVisible();
  expect(requests).toBe(1);
});

test('bus application blocks repeated submissions and enables retry after an error', async ({ page }) => {
  await page.route('**/api/student/dashboard', route => route.fulfill({ json: { canApply: true } }));
  await page.route('**/api/student/buses', route => route.fulfill({ json: [{ id: 1, busNumber: 'J1' }] }));
  await page.route('**/api/student/buses/1/boarding-points', route =>
    route.fulfill({ json: [{ id: 10, stationName: 'Test Stop', feeAmount: 10000 }] }));
  let rejectFirst;
  const submissionGate = new Promise(resolve => { rejectFirst = resolve; });
  let submissions = 0;
  const application = { id: 12, busNumber: 'J1', status: 'PENDING', boardingPointName: 'Test Stop' };
  await page.route('**/api/student/applications*', async route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: [application] });
    submissions++;
    expect(route.request().postDataJSON()).toEqual({ busId: 1, boardingPointId: 10 });
    if (submissions === 1) {
      await submissionGate;
      return route.fulfill({ status: 409, json: { message: 'The bus was updated. Please try again.' } });
    }
    return route.fulfill({ json: application });
  });
  await page.goto('/student/apply');
  const bus = page.getByLabel('Select Bus');
  const point = page.getByLabel('Select Boarding Point');
  await bus.selectOption('1');
  await point.selectOption('10');
  try {
    await page.locator('form').evaluate(form => {
      for (let count = 0; count < 2; count++) form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    });
    await expect(page.getByRole('button', { name: 'Submitting application…' })).toBeDisabled();
    await expect(bus).toBeDisabled();
    await expect(point).toBeDisabled();
  } finally {
    rejectFirst();
  }
  await expect(page.getByRole('alert')).toHaveText('The bus was updated. Please try again.');
  expect(submissions).toBe(1);
  await expect(point).toHaveValue('10');
  await page.getByRole('button', { name: 'Submit Application' }).click();
  await expect(page.getByRole('row', { name: /J1.*Test Stop.*PENDING/i })).toBeVisible();
  expect(submissions).toBe(2);
});

test('transfer selection submits only a stop from the last selected bus', async ({ page }) => {
  await page.route('**/api/student/dashboard', route => route.fulfill({ json: {
    transportationStatus: 'ALLOCATED', canTransfer: true, usedTransfersCount: 0, busNumber: 'J1',
  } }));
  let submitted;
  await page.route('**/api/student/transfers', route => {
    if (route.request().method() === 'POST') submitted = route.request().postDataJSON();
    return route.fulfill({ json: [] });
  });
  await page.route('**/api/student/buses', route => route.fulfill({ json: [
    { id: 2, busNumber: 'J2' }, { id: 3, busNumber: 'J3' },
  ] }));
  let releaseFirst;
  const delayed = new Promise(resolve => { releaseFirst = resolve; });
  await page.route('**/api/student/buses/2/boarding-points', async route => {
    await delayed;
    await route.fulfill({ json: [{ id: 20, stationName: 'First route stop' }] });
  });
  await page.route('**/api/student/buses/3/boarding-points', route => route.fulfill({ json: [{ id: 30, stationName: 'Last route stop' }] }));
  await page.goto('/student/transfers');
  const bus = page.getByLabel('New Bus');
  const first = page.waitForRequest('**/api/student/buses/2/boarding-points');
  try {
    await bus.selectOption('2');
    await first;
    await bus.selectOption('3');
    await page.getByLabel('New Boarding Point').selectOption('30');
  } finally {
    releaseFirst();
  }
  await page.getByLabel('Reason for Transfer').fill('  Changed address  ');
  await page.getByRole('button', { name: 'Submit Request' }).click();
  await expect.poll(() => submitted).toEqual({ requestedBusId: '3', requestedBoardingPointId: '30', reason: 'Changed address' });
});

test('student history uses its own route and Profile is the last menu item', async ({ page }) => {
  let historyRequests = 0;
  await page.route('**/api/student/profile', route => route.fulfill({
    json: { name: 'Test Student', rollNumber: 'STU001', photoAvailable: false },
  }));
  await page.route('**/api/student/history', route => {
    historyRequests++;
    return route.fulfill({ json: [
      { academicYearId: 2, academicYear: '2026-27', active: true, branch: 'CSE' },
      { academicYearId: 1, academicYear: '2025-26', active: false, branch: 'IT',
        applications: [{ id: 1, busNumber: 'J1', boardingPointName: 'Guntur', status: 'APPROVED' }],
        fees: [{ id: 1, totalAmount: 12000, paidAmount: 6000, remainingAmount: 6000 }],
        passes: [{ id: 5, passNumber: 'HISTORY-PASS', academicYear: '2025-26', rollNumber: 'STU001' }] },
    ] });
  });
  await page.route('**/api/student/passes/5/download', route =>
    route.fulfill({ contentType: 'application/pdf', body: '%PDF-1.4' }));

  await page.goto('/student/profile');
  await expect(page.getByRole('heading', { name: 'Student Profile' })).toBeVisible();
  await expect(page.getByRole('heading', { name: historyTitle })).toHaveCount(0);
  expect(historyRequests).toBe(0);
  const menu = page.getByRole('complementary', { name: 'Role navigation' });
  await expect(menu.getByRole('link').last()).toHaveText('Profile');
  await menu.getByRole('link', { name: historyTitle }).click();
  await expect(page).toHaveURL(/\/student\/history$/);
  await expect(page.getByRole('heading', { name: historyTitle })).toBeVisible();
  const year = page.getByRole('combobox', { name: 'Academic Year' });
  await expect(year).toHaveValue('2');
  await year.selectOption('1');
  await expect(page.getByText('J1 · Guntur')).toBeVisible();
  await expect(page.getByText('Pending fee: ₹6000')).toBeVisible();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download', exact: true }).click();
  expect((await download).suggestedFilename()).toBe('bus-pass-2025-26-STU001.pdf');
});

test('a checkout download failure creates no order and allows a successful retry', async ({ page }) => {
  await page.route('**/api/student/fees', route => route.fulfill({ json: [
    { id: 4, academicYear: '2025-26', remainingAmount: 120, totalAmount: 120, status: 'PENDING' },
  ] }));
  await page.route('**/api/student/payments', route => route.fulfill({ json: [] }));
  let orders = 0;
  await page.route('**/api/student/payments/order', route => {
    orders++;
    expect(route.request().postDataJSON()).toEqual({ feeId: 4, amount: 120 });
    return route.fulfill({ json: { orderId: 'test-order', amountPaise: 12000, currency: 'INR' } });
  });
  let attempts = 0;
  await page.route('https://checkout.razorpay.com/v1/checkout.js', route => {
    attempts++;
    return attempts === 1 ? route.abort() : route.fulfill({
      contentType: 'application/javascript',
      body: 'window.Razorpay = class { on() {} open() { window.checkoutOpened = true; } };',
    });
  });
  await page.goto('/student/fees');
  await page.getByRole('button', { name: /Pay Outstanding Balance/ }).click();
  const pay = page.getByRole('dialog').getByRole('button', { name: /Pay ₹/ });
  await pay.click();
  await expect(page.getByText(/Unable to load secure payment checkout/)).toBeVisible();
  expect(orders).toBe(0);
  await pay.click();
  await expect.poll(() => page.evaluate(() => window.checkoutOpened)).toBe(true);
  expect(orders).toBe(1);
  expect(attempts).toBe(2);
});

test('students can download receipts for credited manual and online payments', async ({ page }) => {
  await page.route('**/api/student/fees', route => route.fulfill({ json: [] }));
  await page.route('**/api/student/payments', route => route.fulfill({ json: [
    { id: 1, amount: 1000, gatewayName: 'ADMIN_MANUAL', orderId: 'MANUAL-1', status: 'SUCCESS' },
    { id: 2, amount: 2000, gatewayName: 'RAZORPAY', orderId: 'ONLINE-2', status: 'SUCCESS' },
    { id: 3, amount: 500, gatewayName: 'RAZORPAY', orderId: 'FAILED-3', status: 'FAILED' },
  ] }));
  await page.route('**/api/student/payments/*/receipt', route => route.fulfill({
    body: '%PDF-1.4',
    contentType: 'application/pdf',
  }));
  await page.goto('/student/fees');
  for (const [id, reference] of [[1, 'MANUAL-1'], [2, 'ONLINE-2']]) {
    const download = page.waitForEvent('download');
    await page.getByRole('row', { name: new RegExp(reference) }).getByRole('button', { name: 'Download receipt' }).click();
    expect((await download).suggestedFilename()).toBe(`fee-receipt-BTMS-${id}.pdf`);
  }
  await expect(page.getByRole('row', { name: /FAILED-3/ }).getByRole('button', { name: 'Download receipt' })).toHaveCount(0);
});

for (const section of ['profile', 'pass']) {
  test(`student ${section} details display while the photo request is pending`, async ({ page }) => {
    await page.route('**/api/student/' + section, route => route.fulfill({ json: {
      name: 'Test Student', studentName: 'Test Student', rollNumber: 'STU001',
      passNumber: 'TEST-PASS', photoAvailable: true,
    } }));
    let releasePhoto;
    const photoPending = new Promise(resolve => { releasePhoto = resolve; });
    await page.route('**/api/student/' + section + '/photo', async route => {
      await photoPending;
      await route.fulfill(section === 'profile' ? { status: 404 } : {
        contentType: 'image/png',
        body: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jG9sAAAAASUVORK5CYII=', 'base64'),
      });
    });
    try {
      await page.goto('/student/' + section);
      await expect(page.getByText(section === 'pass' ? 'TEST-PASS' : 'STU001', { exact: true })).toBeVisible();
      await expect(page.getByRole('status').filter({ hasText: 'Loading photo…' })).toBeVisible();
    } finally {
      releasePhoto();
    }
    if (section === 'profile') {
      await expect(page.getByText('Photo unavailable')).toBeVisible();
      await expect(page.getByText('STU001', { exact: true })).toBeVisible();
    } else {
      await expect(page.getByRole('img', { name: 'Test Student photo' })).toHaveJSProperty('naturalWidth', 1);
    }
  });
}
