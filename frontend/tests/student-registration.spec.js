import { expect, test } from '@playwright/test';

const email = 'student@example.invalid';
const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j2ZkAAAAASUVORK5CYII=',
  'base64',
);

async function verifyEmail(page) {
  await page.getByRole('button', { name: /^(Verify email|Send new OTP)$/ }).click();
  await page.getByLabel('Email verification code (OTP)').fill('123456');
  await page.getByRole('button', { name: 'Verify OTP' }).click();
  await expect(page.getByText('Email verified', { exact: true })).toBeVisible();
}

async function fillRegistration(page) {
  const fields = {
    registerStudentId: 'TEST001',
    registerName: 'Example Student',
    registerPhone: '9000000001',
    registerDob: '2000-01-01',
    registerParentName: 'Example Guardian',
    registerParentPhone: '9000000002',
    registerAddress: 'Test address',
    registerPassword: 'TestOnly@123',
    registerConfirmPassword: 'TestOnly@123',
  };
  for (const [id, value] of Object.entries(fields)) await page.locator('#' + id).fill(value);
  for (const [id, value] of Object.entries({
    registerGender: 'OTHER', registerBloodGroup: 'O+', registerBranch: 'CSE', registerYear: '1', registerSemester: '1',
  })) await page.locator('#' + id).selectOption(value);
  await page.getByLabel(/Student photo/).setInputFiles({ name: 'photo.png', mimeType: 'image/png', buffer: png });
  await page.getByLabel(/College ID card/).setInputFiles({ name: 'college-id.png', mimeType: 'image/png', buffer: png });
}

test.beforeEach(async ({ page }) => {
  await page.route('**/api/auth/register/student/email-exists?*', route => route.fulfill({ json: { exists: false } }));
  await page.route('**/api/auth/registration-otp/send', route => route.fulfill({ json: { success: true } }));
  let verificationCount = 0;
  await page.route('**/api/auth/registration-otp/verify', route => route.fulfill({
    json: { verificationToken: 'verified-email-' + ++verificationCount, expiresInSeconds: 1800 },
  }));
  await page.route('**/api/auth/register/student/roll-number-exists?*', route => route.fulfill({ json: { exists: false } }));
  await page.goto('/signup');
  await page.getByLabel('Email *', { exact: true }).fill(email);
});

test('the form remains verified after five minutes and expires at the submission deadline', async ({ page }) => {
  await page.clock.install();
  await verifyEmail(page);
  await fillRegistration(page);
  const create = page.getByRole('button', { name: 'Create Account' });
  await page.clock.fastForward(6 * 60 * 1000);
  await expect(page.getByText('Email verified', { exact: true })).toBeVisible();
  await expect(create).toBeEnabled();

  await page.clock.fastForward(24 * 60 * 1000);
  await expect(page.getByText('Email verified', { exact: true })).toBeHidden();
  await expect(page.getByRole('alert')).toContainText('Email verification expired');
  await expect(create).toBeDisabled();
  await verifyEmail(page);
  await expect(create).toBeEnabled();
  await expect(page.getByLabel('Full Name *')).toHaveValue('Example Student');
});

test('a server-rejected verification can be renewed and the same form submitted', async ({ page }) => {
  const submissions = [];
  await page.route('**/api/auth/register/student', route => {
    submissions.push(route.request().postData());
    if (submissions.length === 1) {
      return route.fulfill({
        status: 400,
        json: {
          code: 'REGISTRATION_VERIFICATION_REQUIRED',
          message: 'Email verification expired. Request a new OTP to continue.',
        },
      });
    }
    return route.fulfill({ status: 201, json: {} });
  });
  await verifyEmail(page);
  await fillRegistration(page);
  const create = page.getByRole('button', { name: 'Create Account' });
  await create.click();
  await expect(page.getByRole('alert')).toContainText('Email verification expired');
  await expect(page.getByText('Email verified', { exact: true })).toBeHidden();
  await expect(create).toBeDisabled();
  await expect(page.getByLabel('Email *', { exact: true })).toBeFocused();

  await verifyEmail(page);
  await expect(page.getByLabel('Full Name *')).toHaveValue('Example Student');
  await create.click();
  await expect(page).toHaveURL(/\/login$/);
  expect(submissions[0]).toContain('"emailVerificationToken":"verified-email-1"');
  expect(submissions[1]).toContain('"emailVerificationToken":"verified-email-2"');
  expect(submissions[1]).toContain('filename="photo.png"');
  expect(submissions[1]).toContain('filename="college-id.png"');
});

test('changing the email requires verification for the new address', async ({ page }) => {
  await verifyEmail(page);
  await page.getByLabel('Email *', { exact: true }).fill('other@example.invalid');
  await expect(page.getByText('Email verified', { exact: true })).toBeHidden();
  await expect(page.getByRole('button', { name: 'Verify email', exact: true })).toBeVisible();
});
