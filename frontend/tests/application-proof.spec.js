import { expect, test } from '@playwright/test';

const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jG9sAAAAASUVORK5CYII=', 'base64');

for (const role of ['admin', 'incharge']) {
  test(`${role} reviews the photo and college ID in the bus application before approval`, async ({ page }) => {
    await page.addInitScript(roleName => {
      localStorage.setItem('token', `e30.${btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }))}.test`);
      localStorage.setItem('user', JSON.stringify({ role: roleName.toUpperCase(), name: 'Reviewer' }));
    }, role);
    const application = { id: 12, busNumber: 'J1', studentName: 'Test Applicant', rollNumber: 'STU001',
      status: 'PENDING', academicYear: '2026-27' };
    let releaseCard;
    const cardGate = new Promise(resolve => { releaseCard = resolve; });
    let approved = false;
    await page.route(`**/api/${role}/**`, async route => {
      const path = new URL(route.request().url()).pathname;
      if (path.endsWith('/academic-years')) return route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] });
      if (path.endsWith('/applications')) return route.fulfill({ json: [approved ? { ...application, status: 'APPROVED' } : application] });
      if (path.endsWith('/student-details')) return route.fulfill({ json: { name: application.studentName, rollNumber: application.rollNumber } });
      if (path.endsWith('/student-photo')) return route.fulfill({ contentType: 'image/png', body: png });
      if (path.endsWith('/college-id')) {
        await cardGate;
        return route.fulfill({ contentType: 'image/png', body: png });
      }
      if (path.endsWith('/approve')) {
        approved = true;
        return route.fulfill({ json: { ...application, status: 'APPROVED' } });
      }
      return route.fulfill({ json: path.endsWith('/summary') ? {} : [] });
    });
    await page.goto(`/${role}/applications`);
    await page.getByRole('button', { name: 'Review to approve' }).click();
    const review = page.getByRole('dialog', { name: 'Complete Student & Application Details' });
    try {
      await expect(review.getByRole('img', { name: 'Test Applicant' })).toBeVisible();
      await expect(review.getByRole('button', { name: 'Approve Application' })).toBeDisabled();
    } finally {
      releaseCard();
    }
    await expect(review.getByRole('img', { name: 'Submitted college ID card' })).toBeVisible();
    await review.getByRole('button', { name: 'Approve Application' }).click();
    const confirmation = page.getByRole('dialog', { name: /approve application/i });
    const result = page.waitForResponse(response => response.url().endsWith('/applications/12/approve'));
    await confirmation.getByRole('button', { name: /confirm|approve/i }).click();
    expect((await result).status()).toBe(200);
  });
}
