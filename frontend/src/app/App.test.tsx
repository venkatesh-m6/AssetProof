import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AppRoutes } from './App';
import { adminUser, fail, mockApi, ok, renderApp } from '../test-utils';
import { tokenStore } from '../services/http';

const summary = {
  today: '2026-12-11', upcomingWindowDays: 14, totalActiveAssets: 12, assetsRequiringAttention: 2, openWorkOrders: 3,
  assignedWorkOrders: 4, inProgressWorkOrders: 1, onHoldWorkOrders: 0, submittedAwaitingReview: 2, overdueWorkOrders: 5,
  dueToday: 1, upcomingMaintenance: 6, upcomingInspections: 2, completedLast30Days: 9, failedInspectionsLast30Days: 0,
};
const emptyPage = { items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 };

function dashboardApi(url: string) {
  if (url.includes('/auth/me')) return ok(adminUser);
  if (url.includes('/locations')) return ok([]);
  if (url.includes('/dashboard/summary')) return ok(summary);
  if (url.includes('/dashboard/upcoming')) return ok({ from: '', to: '', workOrders: [], scheduledOccurrences: [] });
  if (url.includes('/dashboard/')) return ok(emptyPage);
  return undefined;
}

describe('routing and authentication', () => {
  it('sends signed-out users to the login page', async () => {
    mockApi(() => undefined);
    renderApp(<AppRoutes />, { route: '/assets' });
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('signs in and shows the dashboard with permitted counts', async () => {
    const calls = mockApi((url, init) => {
      if (url.endsWith('/auth/login') && init.method === 'POST') return ok({ token: 't1', expiresAt: '', user: adminUser });
      return dashboardApi(url);
    });
    renderApp(<AppRoutes />, { route: '/login' });
    await userEvent.type(await screen.findByLabelText(/Email/), 'asha@example.com');
    await userEvent.type(screen.getByLabelText(/Password/), 'Secret123');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText(/Good (morning|afternoon|evening), Asha/)).toBeInTheDocument();
    expect(await screen.findByText('Overdue')).toBeInTheDocument();
    expect(screen.getByText('5')).toBeInTheDocument();
    expect(calls.find((c) => c.url.endsWith('/auth/login'))?.body).toEqual({ email: 'asha@example.com', password: 'Secret123' });
    expect(tokenStore.get()).toBe('t1');
  });

  it('shows the server error when sign-in fails', async () => {
    mockApi((url) => (url.endsWith('/auth/login') ? fail(401, 'UNAUTHENTICATED', 'Invalid email or password') : undefined));
    renderApp(<AppRoutes />, { route: '/login' });
    await userEvent.type(await screen.findByLabelText(/Email/), 'x@example.com');
    await userEvent.type(screen.getByLabelText(/Password/), 'wrong1234');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password');
  });

  it('forces a password change for users with a temporary password', async () => {
    mockApi((url) => (url.includes('/auth/me') ? ok({ ...adminUser, role: 'TECHNICIAN', mustChangePassword: true }) : undefined));
    renderApp(<AppRoutes />, { route: '/', token: 'temp' });
    expect(await screen.findByRole('heading', { name: 'Set your own password' })).toBeInTheDocument();
  });

  it('validates the new password before calling the server', async () => {
    const calls = mockApi((url) => (url.includes('/auth/me') ? ok({ ...adminUser, mustChangePassword: true }) : undefined));
    renderApp(<AppRoutes />, { route: '/change-password', token: 'temp' });
    await userEvent.type(await screen.findByLabelText(/Temporary password/), 'Temp1234');
    await userEvent.type(screen.getByLabelText(/^New password/), 'short');
    await userEvent.type(screen.getByLabelText(/Confirm new password/), 'short');
    await userEvent.click(screen.getByRole('button', { name: 'Save new password' }));
    expect(await screen.findByText('Use at least 8 characters')).toBeInTheDocument();
    expect(calls.some((c) => c.url.includes('change-password'))).toBe(false);
  });

  it('hides admin navigation from technicians and blocks admin pages', async () => {
    mockApi((url) => {
      if (url.includes('/auth/me')) return ok({ ...adminUser, role: 'TECHNICIAN', locationIds: ['l1'] });
      return dashboardApi(url);
    });
    renderApp(<AppRoutes />, { route: '/users', token: 't' });
    expect(await screen.findByText('You do not have access to this page')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('link', { name: /My work/ })).toBeInTheDocument());
    expect(screen.queryByRole('link', { name: /Users/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Audit history/ })).not.toBeInTheDocument();
  });
});
