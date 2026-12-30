import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { ApiClient, UserView } from './api';
import { LaunchConfig, rememberLaunch, rememberedLaunch } from './launch';

// Same backend login as the mobile app (POST /api/auth/login, /login/otp, /register).
// Anyone can browse as a guest; booking, payment and "My trips" need a signed-in user.

export interface AppConfig {
  environment?: string;
  paymentMethods?: string[];
  paymentSandbox?: boolean;
  emergencyNumber?: string;
  supportPhone?: string;
  /** Staff portal addresses (only https ones are sent). */
  portals?: { admin?: string; operator?: string };
  /** Business details for About / Contact / policy pages (Admin > Settings, COMPANY). Missing = placeholder shown. */
  company?: { legalName?: string; address?: string; email?: string; phone?: string; hours?: string; refundDays?: string; grievanceOfficer?: string };
  /** Date of birth rules and the birthday offer text (Admin > Settings, BIRTHDAY). */
  dateOfBirth?: { signup?: 'OPTIONAL' | 'REQUIRED' | 'OFF'; locked?: boolean; lockedNote?: string; note?: string };
  /** "Developed by" line for the footer; empty = hidden (Admin > Website content > Footer). */
  developerCredit?: string;
  /** Names of bus facilities by code (Admin > Settings, bus.amenity.labels). */
  amenityLabels?: Record<string, string>;
  /** false = only Driver and Bus operator sign-up show (Admin > Launch offer). */
  customerBooking?: boolean;
  launch?: LaunchConfig;
  splash?: { text?: import('./splashWords').SplashText };
}

interface AuthState {
  user: UserView | null;
  config: AppConfig;
  api: ApiClient;
  login: (phone: string, password: string) => Promise<UserView>;
  loginOtp: (phone: string, otp: string) => Promise<UserView>;
  register: (body: Record<string, unknown>) => Promise<UserView>;
  logout: () => Promise<void>;
  setUser: (u: UserView) => void;
}

const Ctx = createContext<AuthState | null>(null);

export function AuthProvider({ api, children }: { api: ApiClient; children: React.ReactNode }) {
  const [user, setUser] = useState<UserView | null>(api.user);
  const [config, setConfig] = useState<AppConfig>(rememberedLaunch);
  useEffect(() => api.onLogout(() => setUser(null)), [api]);
  useEffect(() => {
    api.pub<AppConfig>('GET', '/api/public/app-config').then((c) => { setConfig(c); rememberLaunch(c); }).catch(() => { /* shown per page */ });
    if (!api.accessToken) return;
    api.get<UserView>('/api/me').then(setUser).catch(() => { /* 401 handled by client */ });
  }, [api]);
  const login = useCallback(async (p: string, pw: string) => { const t = await api.login(p, pw); setUser(t.user); return t.user; }, [api]);
  const loginOtp = useCallback(async (p: string, o: string) => { const t = await api.loginOtp(p, o); setUser(t.user); return t.user; }, [api]);
  const register = useCallback(async (b: Record<string, unknown>) => { const t = await api.register(b); setUser(t.user); return t.user; }, [api]);
  const logout = useCallback(async () => { await api.logout(); setUser(null); }, [api]);
  return <Ctx.Provider value={{ user, config, api, login, loginOtp, register, logout, setUser }}>{children}</Ctx.Provider>;
}

/** app-config, or {} outside AuthProvider (the start intro can show before or without it). */
export function useAppConfig(): AppConfig {
  return useContext(Ctx)?.config ?? {};
}

export function useAuth(): AuthState {
  const c = useContext(Ctx);
  if (!c) throw new Error('useAuth outside AuthProvider');
  return c;
}

/** Roles that use the separate web portals or the driver app, for a friendly pointer after sign-in. */
export function staffPortal(roles: string[]): string | null {
  if (roles.some((r) => ['SUPER_ADMIN', 'CITY_ADMIN', 'SUPPORT_ADMIN'].includes(r))) return 'Admin Portal';
  if (roles.includes('OPERATOR')) return 'Operator Portal';
  return null;
}

// ---------- theme (light / dark / system) ----------
export type ThemeMode = 'LIGHT' | 'DARK' | 'SYSTEM';

export function applyTheme(mode: ThemeMode) {
  const dark = mode === 'DARK' || (mode === 'SYSTEM' && !!window.matchMedia?.('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
}

export function useTheme() {
  const [mode, setMode] = useState<ThemeMode>(() => (localStorage.getItem('rb.web.theme') as ThemeMode) || 'SYSTEM');
  useEffect(() => { localStorage.setItem('rb.web.theme', mode); applyTheme(mode); }, [mode]);
  return { mode, setMode };
}
