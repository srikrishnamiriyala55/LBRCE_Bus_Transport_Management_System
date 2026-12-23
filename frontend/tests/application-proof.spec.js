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

  test(`${role} can view a bus pass while its photo loads`, async ({ page }) => {
    await page.addInitScript(roleName => {
      localStorage.setItem('token', `e30.${btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }))}.test`);
      localStorage.setItem('user', JSON.stringify({ role: roleName.toUpperCase(), name: 'Reviewer' }));
    }, role);
    const pass = { id: 9, rollNumber: 'STU009', passNumber: 'LBRCE-TEST-009', studentName: 'Test Student', photoAvailable: true };
    let releasePhoto;
    const photoGate = new Promise(resolve => { releasePhoto = resolve; });
    await page.route(`**/api/${role}/**`, async route => {
      const { pathname } = new URL(route.request().url());
      if (pathname.endsWith('/academic-years')) return route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] });
      if (pathname.endsWith('/passes')) return route.fulfill({ json: [pass] });
      if (pathname.endsWith('/passes/9')) return route.fulfill({ json: pass });
      if (pathname.endsWith('/passes/9/photo')) {
        await photoGate;
        return role === 'admin'
          ? route.fulfill({ contentType: 'image/png', body: png })
          : route.fulfill({ status: 404 });
      }
      return route.fulfill({ json: [] });
    });
    const preview = page.getByRole('dialog', { name: 'Student Bus Pass' });
    try {
      await page.goto(`/${role}/passes`);
      await page.getByRole('button', { name: 'View', exact: true }).click();
      await expect(preview.getByText(pass.passNumber)).toBeVisible();
      await expect(preview.getByRole('status')).toContainText('Loading photo');
    } finally {
      releasePhoto();
    }
    if (role === 'admin') {
      await expect(preview.getByRole('img', { name: 'Test Student photo' })).toBeVisible();
    } else {
      await expect(preview.getByText(/Photo\s*unavailable/)).toBeVisible();
    }
    await expect(preview.getByText(pass.passNumber)).toBeVisible();
  });

  test(`${role} must type the roll number phrase to reject an application`, async ({ page }) => {
    await page.addInitScript(roleName => {
      const claims = btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }));
      localStorage.setItem('token', 'e30.' + claims + '.test');
      localStorage.setItem('user', JSON.stringify({ role: roleName.toUpperCase(), name: 'Reviewer' }));
    }, role);
    const application = { id: 12, rollNumber: 'TEST001', studentName: 'Test Student', status: 'PENDING' };
    let rejections = 0;
    await page.route(`**/api/${role}/**`, route => {
      const path = new URL(route.request().url()).pathname;
      if (path.endsWith('/academic-years')) return route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] });
      if (path.endsWith('/applications')) return route.fulfill({ json: [application] });
      if (path.endsWith('/reject')) {
        expect(route.request().method()).toBe('PUT');
        expect(route.request().postDataJSON()).toEqual({ remarks: 'Example reason', confirmation: 'Reject TEST001' });
        rejections++;
        application.status = 'REJECTED';
        return route.fulfill({ json: application });
      }
      return route.fulfill({ json: {} });
    });
    await page.goto(`/${role}/applications`);
    await page.getByRole('button', { name: 'Reject', exact: true }).click();
    const dialog = page.getByRole('dialog', { name: 'Reject Application' });
    await dialog.getByRole('textbox', { name: 'Rejection reason' }).fill('Example reason');
    const confirm = dialog.getByRole('button', { name: 'Confirm', exact: true });
    await expect(confirm).toBeDisabled();
    await dialog.getByRole('textbox', { name: 'Confirmation phrase' }).fill('Reject TEST001');
    await confirm.click();
    await expect(dialog).toBeHidden();
    expect(rejections).toBe(1);
  });
}
