import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { ApiClient, HEARTBEAT_MS, IDLE_LIMIT_MS, SessionEnd, UserView } from './api';

interface AuthState {
  user: UserView | null;
  login: (phone: string, password: string, otp?: string) => Promise<UserView>;
  loginWithOtp: (phone: string, otp: string) => Promise<UserView>;
  register: (phone: string, otp: string, fullName: string, password: string, email?: string) => Promise<UserView>;
  logout: () => Promise<void>;
  hasAny: (...roles: string[]) => boolean;
  api: ApiClient;
  /** Set when the sign-in was ended without Sign out (idle too long, or the tab/browser was closed). */
  sessionEnded: SessionEnd | null;
}

/** Message for the sign-in page after `sessionEnded`. */
export function sessionEndedText(reason: SessionEnd | null, idleMs = IDLE_LIMIT_MS): string | undefined {
  if (reason === 'idle') return `You were signed out after ${Math.round(idleMs / 60_000)} minutes without activity. Please sign in again.`;
  if (reason === 'closed') return 'For safety you are signed out when the portal tab or browser is closed. Please sign in again.';
  return undefined;
}

const ACTIVITY_EVENTS = ['mousedown', 'mousemove', 'keydown', 'wheel', 'scroll', 'touchstart'];

const Ctx = createContext<AuthState | null>(null);

/**
 * `sessionGuard` (staff portals): the sign-in ends after `idleLimitMs` without use, and when the page opens after
 * its tab or the browser was closed, so nobody else at the computer finds the portal still signed in.
 */
export function AuthProvider({ api, children, sessionGuard = false, idleLimitMs = IDLE_LIMIT_MS }:
  { api: ApiClient; children: React.ReactNode; sessionGuard?: boolean; idleLimitMs?: number }) {
  const [sessionEnded, setSessionEnded] = useState<SessionEnd | null>(() => (sessionGuard ? api.checkOnOpen(idleLimitMs) : null));
  const [user, setUser] = useState<UserView | null>(() => api.user);
  useEffect(() => api.onLogout(() => setUser(null)), [api]);
  useEffect(() => {
    if (!sessionGuard || !user) return;
    api.touch(Date.now(), true);
    let last = Date.now();
    const onActivity = () => {
      const now = Date.now();
      if (now - last < 5_000) return;
      last = now;
      api.touch(now, true);
    };
    const check = () => {
      const now = Date.now();
      if (api.staleReason(now, idleLimitMs)) {
        setSessionEnded('idle');
        api.endSession();
      } else {
        api.touch(now);
      }
    };
    const onVisible = () => { if (document.visibilityState === 'visible') check(); };
    const onHide = () => api.touch(Date.now());
    ACTIVITY_EVENTS.forEach((e) => window.addEventListener(e, onActivity, { passive: true, capture: true }));
    document.addEventListener('visibilitychange', onVisible);
    window.addEventListener('pagehide', onHide);
    const timer = window.setInterval(check, HEARTBEAT_MS);
    return () => {
      ACTIVITY_EVENTS.forEach((e) => window.removeEventListener(e, onActivity, { capture: true }));
      document.removeEventListener('visibilitychange', onVisible);
      window.removeEventListener('pagehide', onHide);
      window.clearInterval(timer);
    };
  }, [api, sessionGuard, idleLimitMs, user]);
  // Refresh roles from the server when the app opens (roles may have changed).
  useEffect(() => {
    if (!api.accessToken) return;
    api.get<UserView>('/api/me').then((u) => {
      setUser(u);
      localStorage.setItem('rb.lastUser', u.fullName);
    }).catch(() => { /* 401 handled by client */ });
  }, [api]);
  const login = useCallback(async (phone: string, password: string, otp?: string) => {
    const t = await api.login(phone, password, otp);
    setSessionEnded(null);
    setUser(t.user);
    return t.user;
  }, [api]);
  const loginWithOtp = useCallback(async (phone: string, otp: string) => {
    const t = await api.loginWithOtp(phone, otp);
    setSessionEnded(null);
    setUser(t.user);
    return t.user;
  }, [api]);
  const register = useCallback(async (phone: string, otp: string, fullName: string, password: string, email?: string) => {
    const t = await api.register(phone, otp, fullName, password, email);
    setSessionEnded(null);
    setUser(t.user);
    return t.user;
  }, [api]);
  const logout = useCallback(async () => { await api.logout(); setUser(null); }, [api]);
  const hasAny = useCallback((...roles: string[]) => !!user && roles.some((r) => user.roles.includes(r)), [user]);
  return <Ctx.Provider value={{ user, sessionEnded, login, loginWithOtp, register, logout, hasAny, api }}>{children}</Ctx.Provider>;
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
