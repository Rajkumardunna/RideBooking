import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { ApiClient, UserView } from './api';

interface AuthState {
  user: UserView | null;
  login: (phone: string, password: string) => Promise<UserView>;
  loginWithOtp: (phone: string, otp: string) => Promise<UserView>;
  register: (phone: string, otp: string, fullName: string, password: string, email?: string) => Promise<UserView>;
  logout: () => Promise<void>;
  hasAny: (...roles: string[]) => boolean;
  api: ApiClient;
}

const Ctx = createContext<AuthState | null>(null);

export function AuthProvider({ api, children }: { api: ApiClient; children: React.ReactNode }) {
  const [user, setUser] = useState<UserView | null>(api.user);
  useEffect(() => api.onLogout(() => setUser(null)), [api]);
  // Refresh roles from the server when the app opens (roles may have changed).
  useEffect(() => {
    if (!api.accessToken) return;
    api.get<UserView>('/api/me').then((u) => {
      setUser(u);
      localStorage.setItem('rb.lastUser', u.fullName);
    }).catch(() => { /* 401 handled by client */ });
  }, [api]);
  const login = useCallback(async (phone: string, password: string) => {
    const t = await api.login(phone, password);
    setUser(t.user);
    return t.user;
  }, [api]);
  const loginWithOtp = useCallback(async (phone: string, otp: string) => {
    const t = await api.loginWithOtp(phone, otp);
    setUser(t.user);
    return t.user;
  }, [api]);
  const register = useCallback(async (phone: string, otp: string, fullName: string, password: string, email?: string) => {
    const t = await api.register(phone, otp, fullName, password, email);
    setUser(t.user);
    return t.user;
  }, [api]);
  const logout = useCallback(async () => { await api.logout(); setUser(null); }, [api]);
  const hasAny = useCallback((...roles: string[]) => !!user && roles.some((r) => user.roles.includes(r)), [user]);
  return <Ctx.Provider value={{ user, login, loginWithOtp, register, logout, hasAny, api }}>{children}</Ctx.Provider>;
}

export function useAuth(): AuthState {
  const c = useContext(Ctx);
  if (!c) throw new Error('useAuth outside AuthProvider');
  return c;
}

/** Shows children only for the given roles; otherwise a clear message. Backend checks again. */
export function RequireRole({ roles, children, fallback }: { roles: string[]; children: React.ReactNode; fallback?: React.ReactNode }) {
  const { hasAny } = useAuth();
  if (!hasAny(...roles)) {
    return <>{fallback ?? (
      <div className="card state" role="alert">
        <div className="state-title">No permission</div>
        <div>This page needs one of these roles: {roles.map((r) => r.replace('_', ' ')).join(', ')}.</div>
      </div>
    )}</>;
  }
  return <>{children}</>;
}

/** Same check as a value, for hiding buttons. */
export function useCan(...roles: string[]) {
  return useAuth().hasAny(...roles);
}

// ---------- theme ----------
export const ACCENTS = ['TEAL', 'INDIGO', 'CORAL', 'AMBER', 'EMERALD'] as const;
export type ThemeMode = 'LIGHT' | 'DARK' | 'SYSTEM';

export function applyTheme(mode: ThemeMode, accent: string) {
  const dark = mode === 'DARK' || (mode === 'SYSTEM' && window.matchMedia?.('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
  document.documentElement.dataset.accent = accent;
}

export function useTheme(storageKey: string) {
  const [mode, setMode] = useState<ThemeMode>(() => (localStorage.getItem(storageKey + '.theme') as ThemeMode) || 'SYSTEM');
  const [accent, setAccent] = useState<string>(() => localStorage.getItem(storageKey + '.accent') || 'TEAL');
  useEffect(() => {
    localStorage.setItem(storageKey + '.theme', mode);
    localStorage.setItem(storageKey + '.accent', accent);
    applyTheme(mode, accent);
  }, [mode, accent, storageKey]);
  return { mode, setMode, accent, setAccent };
}
