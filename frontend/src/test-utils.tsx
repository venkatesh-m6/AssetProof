import type { ReactElement } from 'react';
import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { vi } from 'vitest';
import { AuthProvider, useAuth } from './features/auth/AuthContext';
import { ToastProvider } from './components/Toast';
import { tokenStore } from './services/http';
import type { CurrentUser } from './types/api';

export const adminUser: CurrentUser = {
  id: 'u-admin',
  organisationId: 'org-1',
  organisationName: 'Greenfield School',
  organisationTimezone: 'Asia/Kolkata',
  fullName: 'Asha Admin',
  email: 'asha@example.com',
  role: 'ADMIN',
  mustChangePassword: false,
  locationIds: [],
};

type Handler = (url: string, init: RequestInit) => { status: number; body?: unknown } | undefined;

/** Replaces fetch with a router of canned API responses (envelope format). */
export function mockApi(handler: Handler) {
  const calls: { url: string; method: string; body?: unknown }[] = [];
  const fn = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = String(input);
    calls.push({ url, method: init.method ?? 'GET', body: init.body ? JSON.parse(String(init.body)) : undefined });
    const res = handler(url, init) ?? { status: 404, body: { success: false, error: { code: 'NOT_FOUND', message: 'Not mocked: ' + url } } };
    return new Response(res.status === 204 ? null : JSON.stringify(res.body), {
      status: res.status,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fn);
  return calls;
}

export const ok = <T,>(data: T, status = 200) => ({ status, body: { success: true, data } });
export const fail = (status: number, code: string, message: string) => ({ status, body: { success: false, error: { code, message, details: [] } } });

/** Renders children once the mocked /auth/me has signed the user in. */
export function WhenSignedIn({ children }: { children: ReactElement }) {
  const { user } = useAuth();
  return user ? children : null;
}

export function renderApp(ui: ReactElement, { route = '/', token }: { route?: string; token?: string } = {}) {
  tokenStore.set(token ?? null);
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[route]}>
        <ToastProvider>
          <AuthProvider>{ui}</AuthProvider>
        </ToastProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}
