import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { authApi, type RegisterInput } from '../../services/api';
import { onAuthProblem, tokenStore } from '../../services/http';
import type { AuthResult, CurrentUser } from '../../types/api';

interface AuthState {
  user: CurrentUser | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<CurrentUser>;
  register: (input: RegisterInput) => Promise<CurrentUser>;
  logout: () => Promise<void>;
  changePassword: (current: string, next: string) => Promise<void>;
  refresh: () => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<CurrentUser | null>(null);
  const [loading, setLoading] = useState<boolean>(() => !!tokenStore.get());

  const accept = useCallback((result: AuthResult) => {
    tokenStore.set(result.token);
    setUser(result.user);
    return result.user;
  }, []);

  const clear = useCallback(() => {
    tokenStore.set(null);
    setUser(null);
    queryClient.clear();
  }, [queryClient]);

  const refresh = useCallback(async () => {
    if (!tokenStore.get()) {
      setLoading(false);
      return;
    }
    try {
      setUser(await authApi.me());
    } catch {
      clear();
    } finally {
      setLoading(false);
    }
  }, [clear]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  useEffect(
    () =>
      onAuthProblem((error) => {
        if (error.status === 401) clear();
        else if (error.code === 'PASSWORD_CHANGE_REQUIRED') {
          setUser((u) => (u ? { ...u, mustChangePassword: true } : u));
        }
      }),
    [clear],
  );

  const value = useMemo<AuthState>(
    () => ({
      user,
      loading,
      login: async (email, password) => accept(await authApi.login(email, password)),
      register: async (input) => accept(await authApi.register(input)),
      logout: async () => {
        try {
          await authApi.logout();
        } catch {
          // token may already be invalid; sign out locally either way
        }
        clear();
      },
      changePassword: async (current, next) => {
        accept(await authApi.changePassword(current, next));
        queryClient.clear();
      },
      refresh,
    }),
    [user, loading, accept, clear, refresh, queryClient],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}

/** The signed-in user; only call inside authenticated routes. */
export function useCurrentUser(): CurrentUser {
  const { user } = useAuth();
  if (!user) throw new Error('No signed-in user');
  return user;
}
