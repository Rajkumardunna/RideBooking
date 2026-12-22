// Small fetch-based API client (same as the dashboards; customer website device name and OTP/register added).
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
  emailVerified?: boolean;
  fullName: string;
  gender?: string;
  /** yyyy-mm-dd */
  dateOfBirth?: string | null;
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
  }

  onLogout(fn: () => void) { this.listeners.add(fn); return () => { this.listeners.delete(fn); }; }

  private emitLogout() { this.listeners.forEach((f) => f()); }

  async login(phone: string, password: string): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/login', {
      phone, password, device: { deviceId: 'web-' + this.key, deviceName: 'Customer website', platform: 'WEB' },
    }, { auth: false });
    this.saveTokens(t);
    return t;
  }

  private device() { return { deviceId: 'web-' + this.key, deviceName: 'Customer website', platform: 'WEB' }; }

  async loginOtp(phone: string, otp: string): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/login/otp', { phone, otp, device: this.device() }, { auth: false });
    this.saveTokens(t);
    return t;
  }

  async register(body: Record<string, unknown>): Promise<TokenResponse> {
    const t = await this.request<TokenResponse>('POST', '/api/auth/register', { ...body, device: this.device() }, { auth: false });
    this.saveTokens(t);
    return t;
  }

  /** Creates an OTP. `sent` is true only for a real SMS; `testOtp` only in TEST mode on a testing/DEV server (when Super Admin allows codes on screen). */
  sendOtp(phone: string, purpose: 'LOGIN' | 'REGISTER' | 'RESET_PASSWORD') {
    return this.request<OtpSendResult>('POST', '/api/auth/otp/send', { phone, purpose }, { auth: false });
  }

  /** Public (guest) call: never sends the token. */
  pub<T = unknown>(method: string, path: string, body?: unknown) { return this.request<T>(method, path, body, { auth: false }); }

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

  /** Full address of a server path such as /api/public/ad-images/x.jpg (a full https:// address is kept). */
  abs(path: string): string { return /^https?:\/\//i.test(path) ? path : this.base + path; }

  /** Sends one file as multipart form data (field "file"). */
  upload<T = unknown>(path: string, file: Blob, fileName = 'photo') {
    const fd = new FormData();
    fd.append('file', file, (file as File).name ?? fileName);
    return this.request<T>('POST', path, fd);
  }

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
