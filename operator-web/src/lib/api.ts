// Small fetch-based API client.
// - Adds "Authorization: Bearer <access token>".
// - On 401 it calls /api/auth/refresh once (shared by all waiting calls) and retries.
// - If the server refuses the refresh, tokens are cleared and listeners are told to show the login page.
// - If the server cannot be reached, the session is kept and a NETWORK error is thrown (no logout).

export const API_BASE: string =
  (import.meta.env?.VITE_API_BASE as string | undefined)?.replace(/\/$/, '') || defaultApiBase();

/** Same computer that served this page, port 8080: localhost on the laptop, the laptop's Wi-Fi address on a phone. */
function defaultApiBase(): string {
  const host = typeof window !== 'undefined' && window.location?.hostname ? window.location.hostname : 'localhost';
  return `http://${host.includes(':') ? `[${host}]` : host}:8080`;
}

export interface UserView {
  id: number;
  phone: string;
  email?: string;
  fullName: string;
  gender?: string;
  roles: string[];
  preferredLanguage?: string;
  themeMode?: string;
  accentColor?: string;
  testAccount?: boolean;
}

export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  user: UserView;
}

export class ApiError extends Error {
  status: number;
  code: string;
  details?: Record<string, string>;
  constructor(status: number, code: string, message: string, details?: Record<string, string>) {
    super(message);
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

export interface Storage {
  getItem(k: string): string | null;
  setItem(k: string, v: string): void;
  removeItem(k: string): void;
}

type FetchFn = typeof fetch;

/** Staff portals sign out after this long with no mouse, keyboard or touch use in the tab. */
export const IDLE_LIMIT_MS = 30 * 60_000;
/** While a tab is open it notes "still open" every HEARTBEAT_MS. A sign-in found older than this when the page
 *  opens belongs to a closed tab or a closed browser (restored by "Continue where you left off"), so it is ended. */
export const CLOSED_GRACE_MS = 3 * 60_000;
export const HEARTBEAT_MS = 30_000;
/** Why a staff sign-in was ended without the user pressing Sign out. */
export type SessionEnd = 'idle' | 'closed';

/**
 * Staff portals keep the sign-in per browser tab (sessionStorage), so two tabs can be signed in as different admins
 * (for example Super Admin in one tab and City Admin in another) without one tab signing the other out or overwriting
 * its session. Reloading a tab keeps it signed in. Tokens left in localStorage by an older version are moved once.
 */
export function tabStorage(storageKey: string, session: Storage = window.sessionStorage, legacy: Storage = window.localStorage): Storage {
  try {
    const parts = ['.access', '.refresh', '.user'];
    if (session.getItem(storageKey + '.access') === null && legacy.getItem(storageKey + '.access') !== null) {
      parts.forEach((k) => { const v = legacy.getItem(storageKey + k); if (v !== null) session.setItem(storageKey + k, v); });
    }
    parts.forEach((k) => legacy.removeItem(storageKey + k));
  } catch { /* storage blocked: sign in again */ }
  return session;
}

export interface ApiClientOptions {
  base?: string;
  storageKey: string;
  storage?: Storage;
  fetchFn?: FetchFn;
}

type RefreshOutcome = 'OK' | 'DENIED' | 'UNREACHABLE';

function networkError(): ApiError {
  return new ApiError(0, 'NETWORK', 'Cannot reach the RideBooking server. Check your internet connection and try again in a minute (the server can take up to a minute to wake up).');
}

export class ApiClient {
  private base: string;
  private key: string;
  private storage: Storage;
  private fetchFn: FetchFn;
  private refreshing: Promise<RefreshOutcome> | null = null;
  private listeners = new Set<() => void>();
  private openCheck: SessionEnd | null | undefined = undefined;

  constructor(opts: ApiClientOptions) {
    this.base = opts.base ?? API_BASE;
    this.key = opts.storageKey;
    this.storage = opts.storage ?? window.localStorage;
    this.fetchFn = opts.fetchFn ?? ((...a: Parameters<FetchFn>) => fetch(...a));
  }

  get accessToken() { return this.storage.getItem(this.key + '.access'); }
  get refreshToken() { return this.storage.getItem(this.key + '.refresh'); }
  get user(): UserView | null {
    const s = this.storage.getItem(this.key + '.user');
    try { return s ? (JSON.parse(s) as UserView) : null; } catch { return null; }
  }

  saveTokens(t: TokenResponse) {
    this.storage.setItem(this.key + '.access', t.accessToken);
    this.storage.setItem(this.key + '.refresh', t.refreshToken);
    this.storage.setItem(this.key + '.user', JSON.stringify(t.user));
  }

  clear() {
    this.storage.removeItem(this.key + '.access');
    this.storage.removeItem(this.key + '.refresh');
    this.storage.removeItem(this.key + '.user');
    this.storage.removeItem(this.key + '.seen');
    this.storage.removeItem(this.key + '.active');
  }

  /** Notes that the page is still open (`seen`) and, when `active`, that the user just used it. */
  touch(now = Date.now(), active = false) {
    if (!this.accessToken) return;
    this.storage.setItem(this.key + '.seen', String(now));
    if (active) this.storage.setItem(this.key + '.active', String(now));
  }

  private startedNow() { this.touch(Date.now(), true); }

  /**
   * Whether the stored sign-in must end. `onOpen` = the page is just opening: a sign-in whose tab stopped noting
   * "still open" more than CLOSED_GRACE_MS ago was left by a closed tab or browser. A reload stays signed in.
   */
  staleReason(now = Date.now(), idleMs = IDLE_LIMIT_MS, onOpen = false): SessionEnd | null {
    if (!this.accessToken) return null;
    const seen = Number(this.storage.getItem(this.key + '.seen')) || 0;
    const active = Number(this.storage.getItem(this.key + '.active')) || 0;
    if (onOpen && now - seen > CLOSED_GRACE_MS) return 'closed';
    if (now - active > idleMs) return 'idle';
    return null;
  }

  /** The check made once when the page opens; the answer is kept, so it is the same however often it is asked. */
  checkOnOpen(idleMs = IDLE_LIMIT_MS, now = Date.now()): SessionEnd | null {
    if (this.openCheck === undefined) {
      this.openCheck = this.staleReason(now, idleMs, true);
      if (this.openCheck) this.endSession();
    }
    return this.openCheck;
  }

  /**
   * Ends the sign-in on this page at once and, in the background, on the server too (so the old refresh token
   * cannot be used again). Signing in again straight away is safe: the new tokens are not touched.
   */
  endSession() {
    const at = this.accessToken;
    const rt = this.refreshToken;
    this.clear();
    this.emitLogout();
    void this.revoke(at, rt);
  }

  private async revoke(at: string | null, rt: string | null) {
    const post = (path: string, body: unknown, token?: string | null) => this.fetchFn(this.base + path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
      body: JSON.stringify(body),
    });
    try {
      if (at && (await post('/api/auth/logout', {}, at)).ok) return;
      if (!rt) return;
      const res = await post('/api/auth/refresh', { refreshToken: rt });
      if (!res.ok) return;
      const t = (await res.json()) as TokenResponse;
      await post('/api/auth/logout', {}, t.accessToken);
    } catch { /* offline: the server session runs out by itself */ }
  }

  onLogout(fn: () => void) { this.listeners.add(fn); return () => { this.listeners.delete(fn); }; }

  private emitLogout() { this.listeners.forEach((f) => f()); }

  /** `otp`: second step of an admin sign-in, after the server answered OTP_REQUIRED and sent a code. */
  async login(phone: string, password: string, otp?: string): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/login', {
      phone, password, ...(otp ? { otp } : {}), device: { deviceId: 'web-' + this.key, deviceName: 'Web dashboard', platform: 'WEB' },
    }, { auth: false });
    this.saveTokens(t);
    this.startedNow();
    return t;
  }

  /** Sign in with a one-time code sent by `sendOtp(phone, 'LOGIN')`. */
  async loginWithOtp(phone: string, otp: string): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/login/otp', {
      phone, otp, device: { deviceId: 'web-' + this.key, deviceName: 'Web dashboard', platform: 'WEB' },
    }, { auth: false });
    this.saveTokens(t);
    this.startedNow();
    return t;
  }

  /**
   * Creates a new RideBooking account (the same account as in the app) with a code sent by `sendOtp(phone, 'REGISTER')`,
   * and signs it in. A new bus operator then registers their travels; RideBooking Admin approves it.
   */
  async register(phone: string, otp: string, fullName: string, password: string, email?: string): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/register', {
      phone, otp, fullName, password, ...(email ? { email } : {}),
      device: { deviceId: 'web-' + this.key, deviceName: 'Web dashboard', platform: 'WEB' },
    }, { auth: false });
    this.saveTokens(t);
    this.startedNow();
    return t;
  }

  /** Creates a 6-digit code. `sent` is true only for a real SMS; `testOtp` only in TEST mode on a testing/DEV server (when Super Admin allows codes on screen). */
  sendOtp(phone: string, purpose: 'LOGIN' | 'REGISTER' | 'RESET_PASSWORD') {
    return this.request<OtpSendResult>('POST', '/api/auth/otp/send', { phone, purpose }, { auth: false });
  }

  /** Sets a new password with a code sent for RESET_PASSWORD. Signs the account out everywhere. */
  resetPassword(phone: string, otp: string, newPassword: string) {
    return this.request<{ ok: boolean }>('POST', '/api/auth/password/reset', { phone, otp, newPassword }, { auth: false });
  }

  async logout() {
    try { await this.request('POST', '/api/auth/logout', undefined, { retry: false }); } catch { /* ignore */ }
    this.clear();
    this.emitLogout();
  }

  /** Only one refresh runs at a time; other callers wait for the same result. */
  refresh(): Promise<boolean> {
    return this.refreshOutcome().then((r) => r === 'OK');
  }

  /**
   * OK: new tokens saved. DENIED: the server refused the refresh token (signed out, expired, revoked).
   * UNREACHABLE: no answer or a server error (for example while the server wakes up): the session is kept.
   */
  private refreshOutcome(): Promise<RefreshOutcome> {
    if (!this.refreshing) {
      const rt = this.refreshToken;
      this.refreshing = (async (): Promise<RefreshOutcome> => {
        if (!rt) return 'DENIED';
        try {
          const res = await this.fetchFn(this.base + '/api/auth/refresh', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken: rt }),
          });
          if (!res.ok) return res.status >= 500 || res.status === 429 ? 'UNREACHABLE' : 'DENIED';
          this.saveTokens((await res.json()) as TokenResponse);
          return 'OK';
        } catch {
          return 'UNREACHABLE';
        }
      })().finally(() => { setTimeout(() => { this.refreshing = null; }, 0); });
    }
    return this.refreshing;
  }

  async request<T = unknown>(method: string, path: string, body?: unknown,
    opts: { auth?: boolean; retry?: boolean; headers?: Record<string, string> } = {}): Promise<T> {
    const auth = opts.auth !== false;
    const doFetch = () => {
      const headers: Record<string, string> = { Accept: 'application/json', ...(opts.headers ?? {}) };
      if (body !== undefined && !(body instanceof FormData)) headers['Content-Type'] = 'application/json';
      const at = this.accessToken;
      if (auth && at) headers.Authorization = 'Bearer ' + at;
      return this.fetchFn(this.base + path, {
        method, headers,
        body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body),
      });
    };
    let res: Response;
    try {
      res = await doFetch();
    } catch {
      throw networkError();
    }
    if (res.status === 401 && auth && opts.retry !== false && this.refreshToken) {
      const outcome = await this.refreshOutcome();
      if (outcome === 'OK') {
        try { res = await doFetch(); } catch { throw networkError(); }
      } else if (outcome === 'UNREACHABLE') {
        throw networkError();
      } else {
        this.clear();
        this.emitLogout();
      }
    }
    if (res.status === 204) return undefined as T;
    const text = await res.text();
    let data: unknown = undefined;
    if (text) { try { data = JSON.parse(text); } catch { data = text; } }
    if (!res.ok) {
      const d = (data ?? {}) as { code?: string; message?: string; details?: Record<string, string> };
      throw new ApiError(res.status, d.code ?? 'HTTP_' + res.status, d.message ?? 'Request failed (' + res.status + ')', d.details);
    }
    return data as T;
  }

  get<T = unknown>(path: string) { return this.request<T>('GET', path); }
  post<T = unknown>(path: string, body?: unknown, headers?: Record<string, string>) { return this.request<T>('POST', path, body ?? {}, { headers }); }
  put<T = unknown>(path: string, body?: unknown) { return this.request<T>('PUT', path, body ?? {}); }
  patch<T = unknown>(path: string, body?: unknown) { return this.request<T>('PATCH', path, body ?? {}); }
  del<T = unknown>(path: string, body?: unknown) { return this.request<T>('DELETE', path, body); }

  /** Downloads a protected file (e.g. a driver document) with the bearer token. */
  async blob(path: string): Promise<Blob> {
    const go = () => this.fetchFn(this.base + path, { headers: this.accessToken ? { Authorization: 'Bearer ' + this.accessToken } : {} });
    let res = await go();
    if (res.status === 401 && this.refreshToken && (await this.refresh())) res = await go();
    if (!res.ok) throw new ApiError(res.status, 'HTTP_' + res.status, 'Could not open the file (' + res.status + ')');
    return res.blob();
  }
}

/** Spring pages may come as {content,totalPages,number} or {content,page:{...}}. */
export interface PageData<T> { items: T[]; page: number; totalPages: number; totalElements: number; }

export function normalizePage<T>(raw: unknown): PageData<T> {
  if (Array.isArray(raw)) return { items: raw as T[], page: 0, totalPages: 1, totalElements: raw.length };
  const r = (raw ?? {}) as Record<string, any>;
  const items = (r.content ?? r.items ?? []) as T[];
  const meta = r.page && typeof r.page === 'object' ? r.page : r;
  return {
    items,
    page: Number(meta.number ?? 0),
    totalPages: Number(meta.totalPages ?? 1),
    totalElements: Number(meta.totalElements ?? items.length),
  };
}

export function query(params: Record<string, unknown>): string {
  const q = Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== null && v !== '')
    .map(([k, v]) => encodeURIComponent(k) + '=' + encodeURIComponent(String(v)));
  return q.length ? '?' + q.join('&') : '';
}

export function newIdempotencyKey(prefix = 'web'): string {
  const rnd = typeof crypto !== 'undefined' && 'randomUUID' in crypto ? crypto.randomUUID() : Math.random().toString(36).slice(2) + Date.now();
  return prefix + '-' + rnd;
}

/** What the server said about an OTP it created (sent is true only after a real SMS provider accepted it). */
export interface OtpSendResult { sent?: boolean; delivery?: string; validMinutes?: number; resendAfterSeconds?: number; testOtp?: string | null }

/** Honest text for the person waiting for a code. Never claims an SMS was sent when it was not. */
export function otpNotice(r: OtpSendResult | null | undefined, phone: string): string {
  const mins = r?.validMinutes ?? 5;
  if (r?.testOtp) return `Your verification code is ${r.testOtp} (valid ${mins} minutes).`;
  if (r?.sent) return `We sent a 6-digit code by SMS to +91 ${phone}. It is valid for ${mins} minutes.`;
  // No SMS went out (delivery TEST or LOG): say only what is true, with no environment wording.
  if (r?.delivery === 'TEST' || r?.delivery === 'LOG') return `Enter the 6-digit verification code you were given. It is valid for ${mins} minutes.`;
  return `A code was created for +91 ${phone}. It is valid for ${mins} minutes.`;
}
