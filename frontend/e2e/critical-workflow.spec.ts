import { expect, test, type Page } from '@playwright/test';

// SRS 14.5 critical scenario, driven through the real UI and API:
// register -> location -> technician -> asset -> schedule -> generate -> assign ->
// technician works and submits -> manager returns -> resubmits -> approves -> history.

const run = Math.random().toString(36).slice(2, 8);
const adminEmail = `admin-${run}@example.com`;
const techEmail = `tech-${run}@example.com`;
let techTempPassword = '';

async function signIn(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  // Wait until sign-in has completed; navigating earlier aborts it and lands back on the login page.
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeHidden();
}

async function signOut(page: Page) {
  // Let any dialog finish its action and close first; a forced click would otherwise land on its backdrop.
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await page.getByRole('button', { name: 'Sign out' }).first().click({ force: true });
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
}

test.describe.configure({ mode: 'serial' });

// Form fields inside modal dialogs are located within the dialog, because list pages behind it have
// filter controls with the same labels (for example "Role" and "Location").

test('critical workflow from registration to asset history', async ({ page, isMobile }) => {
  test.skip(isMobile, 'Full workflow runs on desktop; mobile covers layout below.');

  // 1. Register organisation
  await page.goto('/register');
  await page.getByLabel('Organisation name').fill(`E2E School ${run}`);
  await page.getByLabel('Your name').fill('Asha Admin');
  await page.getByLabel('Email').fill(adminEmail);
  await page.getByRole('textbox', { name: 'Password', exact: true }).fill('Admin12345');
  await page.getByLabel('Confirm password').fill('Admin12345');
  await page.getByRole('button', { name: 'Create organisation' }).click();
  await expect(page.getByText(/Good (morning|afternoon|evening), Asha/)).toBeVisible();

  // 2. Create location
  await page.getByRole('link', { name: /Locations/ }).click();
  await page.getByRole('button', { name: '+ Add location' }).click();
  await page.getByRole('dialog').getByLabel('Name').fill('Main campus');
  await page.getByRole('button', { name: 'Create location' }).click();
  await expect(page.getByRole('cell', { name: 'Main campus' })).toBeVisible();

  // 3. Create technician
  await page.getByRole('link', { name: /Users/ }).click();
  await page.getByRole('button', { name: '+ Add user' }).click();
  await page.getByRole('dialog').getByLabel('Full name').fill('Tina Tech');
  await page.getByRole('dialog').getByLabel('Email').fill(techEmail);
  await page.getByRole('dialog').getByLabel('Role').selectOption('TECHNICIAN');
  await page.getByRole('dialog').getByLabel('Main campus').check();
  await page.getByRole('button', { name: 'Create user' }).click();
  techTempPassword = (await page.locator('.secret-box code').textContent())?.trim() ?? '';
  expect(techTempPassword.length).toBeGreaterThan(7);
  await page.getByRole('button', { name: 'Done' }).click();

  // 4. Register asset
  await page.getByRole('link', { name: /Assets/ }).click();
  await page.getByRole('button', { name: '+ Add asset' }).click();
  await page.getByRole('dialog').getByLabel('Asset name').fill('Diesel generator');
  await page.getByRole('dialog').getByLabel('Asset code').fill(`GEN-${run}`);
  await page.getByRole('dialog').getByLabel('Location').selectOption({ label: 'Main campus' });
  await page.getByRole('dialog').getByLabel('Category').fill('Power');
  await page.getByRole('button', { name: 'Register asset' }).click();
  await expect(page.getByRole('heading', { name: /Diesel generator/ })).toBeVisible();

  // 5. Create recurring schedule due today
  await page.getByRole('button', { name: '+ Add schedule' }).click();
  await page.getByRole('dialog').getByLabel('Schedule name').fill('Weekly service');
  await page.getByRole('dialog').getByLabel('Frequency').selectOption('WEEKLY');
  await page.getByRole('button', { name: 'Create schedule' }).click();
  await expect(page.getByText('Weekly service')).toBeVisible();

  // 6-7. Trigger the due occurrence and verify generation
  await page.getByRole('link', { name: /Schedules/ }).click();
  await page.getByRole('button', { name: 'Generate due work now' }).click();
  await expect(page.getByText(/1 work order generated/)).toBeVisible();
  await page.getByRole('link', { name: /Work orders/ }).click();
  await page.getByRole('link', { name: /^WO-\d+$/ }).first().click();

  // 8. Assign technician
  await page.getByRole('button', { name: 'Assign technician' }).click();
  await page.getByRole('dialog').getByLabel('Technician').selectOption({ label: 'Tina Tech' });
  await page.getByRole('button', { name: 'Assign', exact: true }).click();
  await expect(page.getByText('Technician assigned').first()).toBeVisible();
  const workOrderUrl = page.url();
  await signOut(page);

  // 9-10. Technician signs in, changes temporary password, works and submits
  await signIn(page, techEmail, techTempPassword);
  await expect(page.getByRole('heading', { name: 'Set your own password' })).toBeVisible();
  await page.getByLabel('Temporary password').fill(techTempPassword);
  await page.getByRole('textbox', { name: 'New password', exact: true }).fill('TinaPass123');
  await page.getByLabel('Confirm new password').fill('TinaPass123');
  await page.getByRole('button', { name: 'Save new password' }).click();
  // Wait for the password change to finish before navigating, or the request is aborted.
  await expect(page.getByRole('heading', { name: 'Set your own password' })).toBeHidden();
  await page.goto(workOrderUrl);
  await page.getByRole('button', { name: 'Start work' }).click();
  await page.getByRole('button', { name: 'Submit for review' }).click();
  await page.getByRole('dialog').getByLabel('Completion notes').fill('Oil and filter changed');
  await page.getByRole('button', { name: 'Submit', exact: true }).click();
  await expect(page.getByText('Awaiting review').first()).toBeVisible();
  await signOut(page);

  // 11. Manager (Admin) returns, technician resubmits, manager approves
  await signIn(page, adminEmail, 'Admin12345');
  await page.goto(workOrderUrl);
  await page.getByRole('button', { name: 'Review submission' }).click();
  await page.getByRole('radio', { name: 'Return for correction' }).click();
  await page.getByRole('dialog').getByLabel('What needs to be corrected?').fill('Add the filter part number');
  await page.getByRole('button', { name: 'Return for correction' }).last().click();
  await signOut(page);

  await signIn(page, techEmail, 'TinaPass123');
  await page.goto(workOrderUrl);
  await expect(page.getByText('Add the filter part number').first()).toBeVisible();
  await page.getByRole('button', { name: 'Submit for review' }).click();
  await page.getByRole('dialog').getByLabel('Completion notes').fill('Filter FX-200 fitted');
  await page.getByRole('button', { name: 'Submit', exact: true }).click();
  await signOut(page);

  await signIn(page, adminEmail, 'Admin12345');
  await page.goto(workOrderUrl);
  await page.getByRole('button', { name: 'Review submission' }).click();
  await page.getByRole('button', { name: 'Approve and close' }).click();
  await expect(page.getByText('Completed').first()).toBeVisible();

  // 13. Asset history shows the completed work
  await page.getByRole('link', { name: new RegExp(`GEN-${run}`) }).first().click();
  await expect(page.getByText('Approved and closed')).toBeVisible();
  await expect(page.getByText('Work order generated by schedule')).toBeVisible();
});

test('login page is usable on a phone', async ({ page }) => {
  await page.goto('/login');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
});
