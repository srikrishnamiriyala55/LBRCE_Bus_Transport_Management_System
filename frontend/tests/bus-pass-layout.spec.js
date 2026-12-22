import { expect, test } from '@playwright/test';

const pass = {
  studentName: 'Demo Student',
  rollNumber: 'TEST001',
  passNumber: 'LBRCE-PASS-202627-DEMO12345678',
  status: 'ACTIVE',
  branch: 'CSE',
  year: 3,
  semester: 6,
  phoneNumber: '9000000000',
  busNumber: 'J15',
  startingPoint: 'Madhira',
  endingPoint: 'LBRCE',
  boardingPoint: 'Morusumalli',
  academicYear: '2026-27',
  validFrom: '2026-12-22',
  validUntil: '2027-05-31',
  verificationUrl: 'https://example.invalid/verify-pass?token=demo-pass',
  photoAvailable: true,
};

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    const claims = btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }));
    localStorage.setItem('token', 'e30.' + claims + '.test');
    localStorage.setItem('user', JSON.stringify({ role: 'STUDENT', name: 'Demo Student' }));
  });
  await page.route('**/api/student/dashboard', route => route.fulfill({ json: { transportationStatus: 'ALLOCATED' } }));
  await page.route('**/api/student/pass', route => route.fulfill({ json: pass }));
  await page.route('**/api/student/pass/photo', route => route.fulfill({
    contentType: 'image/png',
    body: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jG9sAAAAASUVORK5CYII=', 'base64'),
  }));
});

for (const width of [1365, 320]) {
  test('pass follows the PDF layout at ' + width + 'px', async ({ page }) => {
    await page.setViewportSize({ width, height: 900 });
    await page.goto('/student/pass');
    const card = page.getByRole('article', { name: 'Digital bus pass' });
    const photo = card.getByRole('img', { name: 'Demo Student photo' });
    const number = card.getByText(pass.passNumber, { exact: true });
    const qr = card.getByRole('img', { name: 'Bus pass verification QR code' });
    await expect(photo).toHaveJSProperty('naturalWidth', 1);
    await expect(qr).toBeVisible();
    await expect(card.getByText('ACTIVE', { exact: true })).toBeVisible();

    const [photoBox, numberBox, qrBox] = await Promise.all([photo.boundingBox(), number.boundingBox(), qr.boundingBox()]);
    expect(photoBox.x + photoBox.width).toBeLessThanOrEqual(numberBox.x);
    expect(numberBox.x + numberBox.width).toBeLessThanOrEqual(qrBox.x);
    expect(qrBox.y).toBeLessThan(photoBox.y + photoBox.height);
    expect(await card.evaluate(element => element.scrollWidth <= element.clientWidth)).toBe(true);

    const name = await card.getByText('Student Name', { exact: true }).boundingBox();
    const roll = await card.getByText('Roll Number', { exact: true }).boundingBox();
    expect(name.y).toBe(roll.y);
    expect(name.x).toBeLessThan(roll.x);
  });
}

test('the official PDF download and print view remain available', async ({ page }) => {
  await page.route('**/api/student/pass/download', route => route.fulfill({
    contentType: 'application/pdf',
    body: '%PDF-1.4',
  }));
  await page.goto('/student/pass');
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download PDF' }).click();
  expect((await download).suggestedFilename()).toBe('bus-pass-TEST001.pdf');

  await page.emulateMedia({ media: 'print' });
  await expect(page.getByRole('article', { name: 'Digital bus pass' })).toBeVisible();
  await expect(page.getByRole('img', { name: 'Bus pass verification QR code' })).toBeVisible();
  await expect(page.getByText('2027-05-31')).toBeVisible();
  await expect(page.getByRole('complementary', { name: 'Role navigation' })).toBeHidden();
  await expect(page.getByRole('button', { name: 'Download PDF' })).toBeHidden();
});
