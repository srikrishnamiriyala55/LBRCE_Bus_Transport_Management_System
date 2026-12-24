import { expect, test } from '@playwright/test';

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    const payload = btoa(JSON.stringify({ exp: 2147483647, purpose: 'ACCESS' }));
    localStorage.setItem('token', 'e30.' + payload + '.test');
    localStorage.setItem('user', JSON.stringify({ role: 'ADMIN', name: 'Test Admin' }));
  });
});

test('capacity totals have their own page and faculty still opens the add form', async ({ page }) => {
  const bus = { id: 1, busNumber: 'J1', status: 'ACTIVE', totalSeats: 45, studentCount: 20, facultyCount: 2, availableSeats: 23 };
  await page.route('**/api/admin/buses*', route => {
    const year = new URL(route.request().url()).searchParams.get('academicYearId');
    return route.fulfill({ json: [year === '2' ? { ...bus, studentCount: 7, availableSeats: 36 } : bus] });
  });
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [
    { id: 1, yearName: '2026-27', active: true }, { id: 2, yearName: '2025-26', active: false },
  ] }));
  await page.route('**/api/admin/faculty/overview?*', route => route.fulfill({ json: {
    records: [],
    options: { academicYearId: 1, editable: true, years: [{ id: 1, yearName: '2026-27', active: true }],
      buses: [{ id: 1, busNumber: 'J1', capacity: 45, students: 20, faculty: 2 }], points: [] },
  } }));
  await page.route('**/api/admin/faculty/boarding-points?*', route => route.fulfill({ json: [] }));
  await page.goto('/admin/faculty');
  await expect(page.getByText('filled /', { exact: false })).toHaveCount(0);
  await page.getByRole('button', { name: 'Add Faculty' }).click();
  await expect(page.getByText('Register Faculty Transport', { exact: true })).toBeVisible();
  await expect(page.getByRole('combobox', { name: 'Bus *', exact: true })).toHaveValue('1');
  await page.goto('/admin/bus-capacity');
  await expect(page.getByRole('heading', { name: 'Bus Capacity' })).toBeVisible();
  await expect(page.locator('dl')).toContainText('Total Vacancy23');
  await expect(page.getByRole('row', { name: /J1.*45.*20.*2.*23/ })).toBeVisible();
  await page.getByRole('combobox', { name: 'Academic Year' }).selectOption('2');
  await expect(page.getByRole('row', { name: /J1.*45.*7.*2.*36/ })).toBeVisible();
});

test('boarding point options follow the selected bus', async ({ page }) => {
  await page.route('**/api/admin/buses', route => route.fulfill({ json: [
    { id: 1, busNumber: 'J1', startingPoint: 'Guntur', endingPoint: 'LBRCE' },
    { id: 2, busNumber: 'J2', startingPoint: 'Vijayawada', endingPoint: 'LBRCE' },
  ] }));
  await page.route('**/api/admin/boarding-points', route => route.fulfill({ json: [
    { id: 1, busId: 1, busNumber: 'J1', stationName: 'Guntur', status: 'ACTIVE' },
    { id: 2, busId: 2, busNumber: 'J2', stationName: 'Vijayawada', status: 'ACTIVE' },
  ] }));
  await page.goto('/admin/boarding-points');
  const stop = page.getByRole('combobox', { name: 'Boarding Point', exact: true });
  await stop.selectOption('vijayawada');
  await expect(page.getByRole('region', { name: 'J1 route' })).toHaveCount(0);
  await page.getByRole('combobox', { name: 'Bus / Route', exact: true }).selectOption('J1');
  await expect(stop).toHaveValue('');
  await expect(stop.getByRole('option', { name: 'Vijayawada', exact: true })).toHaveCount(0);
  await expect(page.getByRole('region', { name: 'J1 route' })).toBeVisible();
});

test('admin can view and save edits to in-charge details', async ({ page }) => {
  const incharge = {
    id: 1, teacherId: 'TCH001', name: 'Test Incharge', email: 'incharge@example.com', address: 'Mylavaram',
    phoneNumber: '9876543210', department: 'CSE', designation: 'Assistant Professor', status: 'ACTIVE',
  };
  await page.route('**/api/admin/incharges', route => route.fulfill({ json: [incharge] }));
  await page.route('**/api/admin/incharges/1/photo', route => route.fulfill({ status: 404 }));
  await page.route('**/api/admin/incharges/1', route => {
    expect(route.request().method()).toBe('PUT');
    expect(route.request().postDataJSON()).toMatchObject({ name: 'Updated Incharge', teacherId: 'TCH001' });
    return route.fulfill({ json: { ...incharge, name: 'Updated Incharge' } });
  });
  await page.goto('/admin/incharges');
  await page.getByRole('button', { name: 'View', exact: true }).click();
  await expect(page.getByText('In-Charge Details', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Close dialog' }).click();
  await page.getByRole('button', { name: 'Edit', exact: true }).click();
  const name = page.getByPlaceholder('Full Name', { exact: true });
  await expect(name).toHaveValue('Test Incharge');
  await name.fill('Updated Incharge');
  await page.getByRole('button', { name: 'Save Changes', exact: true }).click();
  await expect(page.getByText('Incharge updated successfully')).toBeVisible();
});

test('a pending manual payment can only be submitted once', async ({ page }) => {
  const fee = { id: 17, studentName: 'Test Student', rollNumber: 'STU001', totalAmount: 10000,
    paidAmount: 0, remainingAmount: 10000, status: 'PENDING' };
  await page.route('**/api/admin/academic-years', route =>
    route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] }));
  await page.route('**/api/admin/fees?*', route => route.fulfill({ json: [fee] }));
  let completePayment;
  const paymentGate = new Promise(resolve => { completePayment = resolve; });
  let payments = 0;
  await page.route('**/api/admin/fees/17/manual-payment', async route => {
    payments++;
    expect(route.request().postDataJSON()).toMatchObject({ amount: 250 });
    await paymentGate;
    return route.fulfill({ json: { id: 1, amount: 250, status: 'SUCCESS' } });
  });
  await page.goto('/admin/fees');
  await page.getByRole('button', { name: 'Record Manual' }).click();
  const dialog = page.getByRole('dialog', { name: 'Record Manual Fee Payment' });
  const amount = dialog.getByRole('spinbutton', { name: /amount paid/i });
  await amount.fill('250');
  try {
    await dialog.locator('form').evaluate(form => {
      for (let count = 0; count < 2; count++) form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    });
    await expect(dialog.getByRole('button', { name: 'Recording payment…' })).toBeDisabled();
    await expect(amount).toBeDisabled();
  } finally {
    completePayment();
  }
  await expect(dialog).toBeHidden();
  expect(payments).toBe(1);
});

test('admin can reject pending applications and view cancelled history', async ({ page }) => {
  const application = { id: 12, rollNumber: 'STU001', studentName: 'First Student', status: 'PENDING' };
  const nextApplication = { id: 13, rollNumber: 'STU002', studentName: 'Second Student', status: 'PENDING' };
  const historicalApplication = { id: 14, rollNumber: 'STU003', studentName: 'Third Student', status: 'CANCELLED' };
  let rejected = false;
  await page.route('**/api/admin/academic-years', route =>
    route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] }));
  await page.route('**/api/admin/applications/summary?*', route => route.fulfill({ json: {} }));
  await page.route('**/api/admin/applications?*', route => {
    const status = new URL(route.request().url()).searchParams.get('status');
    if (status === 'CANCELLED') return route.fulfill({ json: [historicalApplication] });
    expect(status).toBe('PENDING');
    return rejected
      ? route.fulfill({ json: [nextApplication] })
      : route.fulfill({ json: [application], headers: { 'x-next-offset': '1' } });
  });
  await page.route('**/api/admin/applications/12/reject', route => {
    rejected = true;
    return route.fulfill({ json: { ...application, status: 'REJECTED' } });
  });
  await page.goto('/admin/applications?status=PENDING');
  await expect(page.getByRole('button', { name: 'Load more records' })).toBeVisible();
  await expect(page.getByRole('row', { name: /First Student/ }).getByRole('button', { name: 'Cancel', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'Reject', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Reject Application' });
  await dialog.getByRole('textbox', { name: 'Rejection reason' }).fill('Test reason');
  await dialog.getByRole('textbox', { name: 'Confirmation phrase' }).fill('Reject STU001');
  await dialog.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect(page.getByRole('row', { name: /Second Student.*PENDING/i })).toBeVisible();
  await expect(page.getByRole('row', { name: /First Student/ })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Load more records' })).toHaveCount(0);
  await page.getByTitle('Filter by Cancelled').click();
  await expect(page.getByRole('row', { name: /Third Student.*CANCELLED/i }).getByRole('button', { name: 'View' })).toBeVisible();
});

for (const section of ['students', 'applications', 'fees', 'passes', 'transfers']) {
  test(`${section} sends department and study year with the academic year`, async ({ page }) => {
    await page.route('**/api/admin/**', route => {
      const { pathname } = new URL(route.request().url());
      if (pathname.endsWith('/academic-years')) return route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] });
      return route.fulfill({ json: pathname.endsWith('/summary') ? {} : [] });
    });
    await page.goto('/admin/' + section);
    if (section !== 'students') await page.getByRole('combobox', { name: 'Filter by department' }).selectOption('MBA');
    const response = page.waitForResponse(response => {
      const { pathname, searchParams } = new URL(response.url());
      return pathname === '/api/admin/' + section
        && searchParams.get('academicYearId') === '1'
        && searchParams.get('studyYear') === '2'
        && (section === 'students' || searchParams.get('branch') === 'MBA');
    });
    await page.getByRole('combobox', { name: 'Filter by study year' }).selectOption('2');
    expect((await response).status()).toBe(200);
    await expect(page.getByRole('searchbox')).toBeVisible();
  });
}

test('admin checks an uncredited payment and sees a verified refund in the ledger', async ({ page }) => {
  let verified = false;
  const payment = {
    id: 7, orderId: 'order_test', transactionId: 'pay_test', gatewayName: 'RAZORPAY',
    amount: 1000, rollNumber: 'STU001', academicYear: '2025-26',
  };
  await page.route('**/api/admin/academic-years', route =>
    route.fulfill({ json: [{ id: 1, yearName: '2025-26', active: true }] }));
  await page.route('**/api/admin/payments?*', route => route.fulfill({ json: [{
    ...payment, status: verified ? 'REFUNDED' : 'RECONCILIATION_REQUIRED',
  }] }));
  await page.route('**/api/admin/payments/order_test/reconcile', route => {
    expect(route.request().method()).toBe('POST');
    verified = true;
    return route.fulfill({ json: { ...payment, status: 'REFUNDED' } });
  });

  await page.goto('/admin/payments');
  await expect(page.getByRole('row', { name: /STU001.*RECONCILIATION REQUIRED/ })).toBeVisible();
  await page.getByRole('button', { name: 'Check Razorpay' }).click();
  await expect(page.getByText('Razorpay confirmed the full refund.', { exact: false })).toBeVisible();
  await expect(page.getByRole('row', { name: /STU001.*REFUNDED/ })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Check Razorpay' })).toHaveCount(0);
});

test('student records append on the same page and searches start from the first matching chunk', async ({ page }) => {
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] }));
  await page.route('**/api/admin/students?*', route => {
    const query = new URL(route.request().url()).searchParams;
    if (query.get('search') === 'LAST') {
      expect(query.get('offset')).toBe('0');
      return route.fulfill({ json: [{ id: 8000, rollNumber: 'LAST', name: 'Last Student' }] });
    }
    if (query.get('offset') === '250') {
      return route.fulfill({ json: [{ id: 251, rollNumber: 'S251', name: 'Next Student' }] });
    }
    return route.fulfill({
      headers: { 'X-Next-Offset': '250' },
      json: [{ id: 1, rollNumber: 'S001', name: 'First Student' }]
    });
  });
  await page.goto('/admin/students');
  await expect(page.getByText('First Student', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Load more records' }).click();
  await expect(page.getByText('Next Student', { exact: true })).toBeVisible();
  await expect(page.getByText('First Student', { exact: true })).toBeVisible();
  await page.getByRole('searchbox').fill('LAST');
  await expect(page.getByText('Last Student', { exact: true })).toBeVisible();
  await expect(page.getByText('First Student', { exact: true })).toHaveCount(0);
});

test('transfer counts reflect the selected year and status', async ({ page }) => {
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [
    { id: 2, yearName: '2026-27', active: true }, { id: 1, yearName: '2025-26' },
  ] }));
  await page.route('**/api/admin/transfers?*', route => {
    const year = new URL(route.request().url()).searchParams.get('academicYearId');
    return route.fulfill({ json: year === '2' ? [{ id: 1, status: 'TRANSFER_COMPLETED' }] :
      [{ id: 2, status: 'TRANSFER_COMPLETED' }, { id: 3, status: 'OLD_INCHARGE_REJECTED' }] });
  });
  await page.goto('/admin/transfers');
  await expect(page.getByText('Total: 1 · Accepted: 1 · Rejected: 0')).toBeVisible();
  await page.getByLabel('Filter by academic year').selectOption('1');
  await expect(page.getByText('Total: 2 · Accepted: 1 · Rejected: 1')).toBeVisible();
  await page.getByLabel('Filter by transfer status').selectOption('OLD_INCHARGE_REJECTED');
  await expect(page.getByText('Total: 1 · Accepted: 0 · Rejected: 1')).toBeVisible();
});

test('admin can reject a pending transfer even when the requested bus is full', async ({ page }) => {
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [
    { id: 2, yearName: '2026-27', active: true }, { id: 1, yearName: '2025-26' },
  ] }));
  const pending = {
    id: 12, studentName: 'Test Student', studentRollNumber: 'STU012',
    currentBusNumber: 'S1', requestedBusNumber: 'S2', requestedAvailableSeats: 0,
    academicYearId: 2, academicYear: '2026-27', status: 'OLD_INCHARGE_APPROVED',
  };
  await page.route('**/api/admin/transfers?*', route => {
    const year = new URL(route.request().url()).searchParams.get('academicYearId');
    return route.fulfill({ json: year === '2' ? [pending, {
      ...pending, id: 13, studentRollNumber: 'STU013', status: 'TRANSFER_COMPLETED',
    }] : [{ ...pending, academicYearId: 1, academicYear: '2025-26' }] });
  });
  let attempts = 0;
  await page.route('**/api/admin/transfers/12/reject', route => {
    attempts++;
    expect(route.request().postDataJSON()).toEqual({ remarks: 'Route change unavailable', confirmation: 'Reject STU012' });
    return route.fulfill({ json: { id: 12, status: 'ADMIN_REJECTED', remarks: 'Route change unavailable' } });
  });

  await page.goto('/admin/transfers');
  const pendingRow = page.getByRole('row', { name: /STU012/ });
  await expect(pendingRow.getByRole('button', { name: 'No Vacancy' })).toBeDisabled();
  await expect(page.getByRole('row', { name: /STU013/ }).getByRole('button', { name: 'Reject' })).toHaveCount(0);
  await pendingRow.getByRole('button', { name: 'Reject', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Reject Transfer' });
  const submit = dialog.getByRole('button', { name: 'Reject Transfer' });
  await expect(submit).toBeDisabled();
  await dialog.getByRole('button', { name: 'Cancel' }).click();
  expect(attempts).toBe(0);
  await pendingRow.getByRole('button', { name: 'Reject', exact: true }).click();
  await dialog.getByLabel('Rejection reason *').fill('  Route change unavailable  ');
  await expect(submit).toBeDisabled();
  await dialog.getByLabel('Confirmation phrase').fill('Reject STU013');
  await expect(submit).toBeDisabled();
  await dialog.getByLabel('Confirmation phrase').fill('Reject STU012');
  await submit.click();
  await expect(dialog).toBeHidden();
  await expect(pendingRow).toContainText('ADMIN REJECTED');
  await expect(pendingRow).toContainText('Route change unavailable');
  await expect(pendingRow.getByRole('button', { name: 'Reject' })).toHaveCount(0);
  await expect(page.getByText('Total: 2 · Accepted: 1 · Rejected: 1')).toBeVisible();
  expect(attempts).toBe(1);

  await page.getByLabel('Filter by academic year').selectOption('1');
  await expect(pendingRow).toContainText('2025-26');
  await expect(pendingRow.getByRole('button', { name: 'Reject' })).toHaveCount(0);
});

test('student deactivation needs the exact roll number in a centered confirmation', async ({ page }) => {
  const student = { id: 1, name: 'Test Student', rollNumber: 'TEST001', status: 'ACTIVE' };
  let statusUpdates = 0;
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [{ id: 1, yearName: '2026-27', active: true }] }));
  await page.route('**/api/admin/students?*', route => route.fulfill({ json: [student] }));
  await page.route('**/api/admin/students/1/status', route => {
    statusUpdates++;
    expect(route.request().postDataJSON()).toEqual({ status: 'INACTIVE', confirmation: 'Deactivate TEST001' });
    student.status = 'INACTIVE';
    return route.fulfill({ json: student });
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/admin/students');
  await page.getByRole('button', { name: 'Deactivate', exact: true }).click();
  const dialog = page.getByRole('dialog', { name: 'Deactivate Student' });
  const figure = await dialog.boundingBox();
  expect(Math.abs(figure.y + figure.height / 2 - 422)).toBeLessThan(4);
  const confirm = dialog.getByRole('button', { name: 'Deactivate', exact: true });
  await expect(confirm).toBeDisabled();
  await dialog.getByLabel('Confirmation phrase').fill('Deactivate WRONG001');
  await expect(confirm).toBeDisabled();
  expect(statusUpdates).toBe(0);
  await dialog.getByLabel('Confirmation phrase').fill('Deactivate TEST001');
  await confirm.click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('button', { name: 'Activate', exact: true })).toBeVisible();
  expect(statusUpdates).toBe(1);
});

test('payment CSV keeps spreadsheet-like student names as text and exports rupee amounts', async ({ page }) => {
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: [{ id: 2, yearName: '2026-27', active: true }] }));
  await page.route('**/api/admin/payments?*', route => route.fulfill({ json: [
    { id: 3, studentName: '+Example, "Student"', status: 'SUCCESS', amount: 150, paidTillNow: 150, pendingAmount: 50, totalFee: 200 },
  ] }));
  await page.goto('/admin/payments');
  const pending = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download CSV' }).click();
  const receipt = await pending;
  expect(receipt.suggestedFilename()).toMatch(/\.csv$/);
  const chunks = [];
  for await (const chunk of await receipt.createReadStream()) chunks.push(chunk);
  const csv = Buffer.concat(chunks).toString('utf8');
  expect(csv).toContain('"\t+Example, ""Student"""');
  expect(csv).toContain('"200","150","50"');
});

test('admin downloads credited online and manual receipts from the ledger and student history', async ({ page }) => {
  const student = { id: 1, name: 'Test Student', rollNumber: 'STU001', status: 'ACTIVE' };
  const years = [{ id: 2, yearName: '2026-27', active: true }, { id: 1, yearName: '2025-26', active: false }];
  const manual = { id: 7, rollNumber: 'STU001', transactionId: 'MANUAL-7', gatewayName: 'ADMIN_MANUAL', amount: 1000, status: 'SUCCESS' };
  const online = { id: 8, rollNumber: 'STU001', transactionId: 'ONLINE-8', gatewayName: 'RAZORPAY', amount: 2000, status: 'SUCCESS' };
  const failed = { ...online, id: 9, transactionId: 'FAILED-9', status: 'FAILED' };
  await page.route('**/api/admin/academic-years', route => route.fulfill({ json: years }));
  await page.route('**/api/admin/payments?*', route => route.fulfill({ json: [manual, online, failed] }));
  await page.route('**/api/admin/payments/*/receipt', route => route.fulfill({
    contentType: 'application/pdf',
    body: '%PDF-1.4',
  }));
  await page.goto('/admin/payments');
  for (const payment of [manual, online]) {
    const row = page.getByRole('row', { name: new RegExp(payment.transactionId) });
    const download = page.waitForEvent('download');
    await row.getByRole('button', { name: 'Download receipt' }).click();
    expect((await download).suggestedFilename()).toBe(`fee-receipt-BTMS-${payment.id}.pdf`);
  }
  await expect(page.getByRole('row', { name: /FAILED-9/ }).getByRole('button', { name: 'Download receipt' })).toHaveCount(0);

  await page.route('**/api/admin/students?*', route => route.fulfill({ json: [student] }));
  await page.route('**/api/admin/students/1/photo', route => route.fulfill({ status: 404 }));
  await page.route('**/api/admin/students/1/transport', route => route.fulfill({ json: {
    student,
    history: [
      { academicYearId: 2, academicYear: '2026-27', active: true, payments: [online] },
      { academicYearId: 1, academicYear: '2025-26', payments: [manual, failed] },
    ],
  } }));
  await page.goto('/admin/students');
  await page.getByTitle('View student profile & transport records').click();
  const dialog = page.getByRole('dialog', { name: 'Complete Student & Transportation Profile' });
  await dialog.getByLabel('Academic Year').selectOption('1');
  await dialog.getByRole('button', { name: 'Payment History (2)' }).click();
  await expect(dialog.getByRole('button', { name: 'Download receipt' })).toHaveCount(1);
  const receipt = page.waitForEvent('download');
  await dialog.getByRole('button', { name: 'Download receipt' }).click();
  expect((await receipt).suggestedFilename()).toBe('fee-receipt-BTMS-7.pdf');
});
