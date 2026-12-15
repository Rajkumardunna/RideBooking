import { ApiClient, ApiError, normalizePage, query, Storage, tabStorage } from '../lib/api';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const tokens = (n: number) => ({ accessToken: 'A' + n, refreshToken: 'R' + n, expiresInSeconds: 3600, user: { id: 1, phone: '9000000001', fullName: 'T', roles: ['SUPER_ADMIN'] } });

describe('ApiClient', () => {
  it('sends the bearer token', async () => {
    const calls: RequestInit[] = [];
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (_u, init) => { calls.push(init!); return json(200, { ok: true }); } });
    api.saveTokens(tokens(1));
    await api.get('/api/me');
    expect((calls[0].headers as Record<string, string>).Authorization).toBe('Bearer A1');
  });

  it('refreshes once on 401 and retries with the new token', async () => {
    const seen: string[] = [];
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (url, init) => {
      const u = String(url);
      if (u.endsWith('/api/auth/refresh')) { seen.push('refresh'); return json(200, tokens(2)); }
      const auth = (init!.headers as Record<string, string>).Authorization;
      seen.push(auth);
      return auth === 'Bearer A2' ? json(200, { ok: 1 }) : json(401, { code: 'UNAUTHORIZED', message: 'Please log in' });
    } });
    api.saveTokens(tokens(1));
    const res = await api.get<{ ok: number }>('/api/me');
    expect(res.ok).toBe(1);
    expect(seen).toEqual(['Bearer A1', 'refresh', 'Bearer A2']);
    expect(api.refreshToken).toBe('R2');
  });

  it('shares one refresh between parallel 401 calls', async () => {
    let refreshCount = 0;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (url, init) => {
      if (String(url).endsWith('/refresh')) { refreshCount++; await new Promise((r) => setTimeout(r, 10)); return json(200, tokens(2)); }
      return (init!.headers as Record<string, string>).Authorization === 'Bearer A2' ? json(200, {}) : json(401, {});
    } });
    api.saveTokens(tokens(1));
    await Promise.all([api.get('/a'), api.get('/b'), api.get('/c')]);
    expect(refreshCount).toBe(1);
  });

  it('logs out when refresh fails', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (url) =>
      String(url).endsWith('/refresh') ? json(401, {}) : json(401, { code: 'UNAUTHORIZED', message: 'Please log in' }) });
    api.saveTokens(tokens(1));
    let loggedOut = false;
    api.onLogout(() => { loggedOut = true; });
    await expect(api.get('/api/me')).rejects.toBeInstanceOf(ApiError);
    expect(loggedOut).toBe(true);
    expect(api.accessToken).toBeNull();
  });

  it('keeps the session when the server cannot be reached during refresh', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (url) => {
      if (String(url).endsWith('/refresh')) throw new TypeError('offline');
      return json(401, { code: 'UNAUTHORIZED', message: 'Please log in' });
    } });
    api.saveTokens(tokens(1));
    let loggedOut = false;
    api.onLogout(() => { loggedOut = true; });
    await expect(api.get('/api/me')).rejects.toMatchObject({ code: 'NETWORK' });
    expect(loggedOut).toBe(false);
    expect(api.refreshToken).toBe('R1');
  });

  it('keeps the session when the server answers refresh with a server error (waking up)', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async (url) =>
      String(url).endsWith('/refresh') ? json(502, {}) : json(401, { code: 'UNAUTHORIZED', message: 'Please log in' }) });
    api.saveTokens(tokens(1));
    let loggedOut = false;
    api.onLogout(() => { loggedOut = true; });
    await expect(api.get('/api/me')).rejects.toMatchObject({ code: 'NETWORK' });
    expect(loggedOut).toBe(false);
    expect(api.accessToken).toBe('A1');
  });

  it('keeps each tab signed in on its own (two tabs, two admins)', async () => {
    const legacy = memStorage();
    const tab1 = tabStorage('rb.admin', memStorage(), legacy);
    const tab2 = tabStorage('rb.admin', memStorage(), legacy);
    const seen: string[] = [];
    const fetchFn = (async (_url: string, init?: RequestInit) => {
      seen.push(String((init?.headers as Record<string, string>)?.Authorization));
      return json(200, {});
    }) as unknown as typeof fetch;
    const superTab = new ApiClient({ base: 'http://x', storageKey: 'rb.admin', storage: tab1, fetchFn });
    const cityTab = new ApiClient({ base: 'http://x', storageKey: 'rb.admin', storage: tab2, fetchFn });
    superTab.saveTokens(tokens(1));
    cityTab.saveTokens(tokens(2));
    await superTab.put('/api/admin/users/5/details', {});
    expect(seen.pop()).toBe('Bearer A1');
    cityTab.clear(); // signing out in the other tab
    await superTab.put('/api/admin/users/5/details', {});
    expect(seen.pop()).toBe('Bearer A1');
  });

  it('moves a sign-in saved by the older version into the tab once', () => {
    const legacy = memStorage();
    legacy.setItem('rb.admin.access', 'A9'); legacy.setItem('rb.admin.refresh', 'R9'); legacy.setItem('rb.admin.user', '{}');
    const tab = tabStorage('rb.admin', memStorage(), legacy);
    expect(tab.getItem('rb.admin.access')).toBe('A9');
    expect(legacy.getItem('rb.admin.access')).toBeNull();
    expect(legacy.getItem('rb.admin.refresh')).toBeNull();
  });

  it('turns error bodies into ApiError with code and message', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async () => json(409, { code: 'ALREADY_PAID', message: 'This order is already paid' }) });
    await expect(api.post('/x', {})).rejects.toMatchObject({ status: 409, code: 'ALREADY_PAID', message: 'This order is already paid' });
  });

  it('reports network failure clearly', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn: async () => { throw new TypeError('fail'); } });
    await expect(api.get('/x')).rejects.toMatchObject({ code: 'NETWORK' });
  });
});

describe('helpers', () => {
  it('normalizes both Spring page shapes', () => {
    expect(normalizePage({ content: [1, 2], totalPages: 3, number: 1, totalElements: 30 })).toEqual({ items: [1, 2], page: 1, totalPages: 3, totalElements: 30 });
    expect(normalizePage({ content: [1], page: { number: 0, totalPages: 2, totalElements: 11, size: 10 } })).toEqual({ items: [1], page: 0, totalPages: 2, totalElements: 11 });
    expect(normalizePage([5, 6]).items).toEqual([5, 6]);
  });
  it('builds query strings without empty values', () => {
    expect(query({ a: 'x y', b: '', c: 0, d: undefined })).toBe('?a=x%20y&c=0');
  });
});

describe('OTP notice is honest about delivery', () => {
  it('only says "sent" when the server confirms a real SMS', async () => {
    const { otpNotice } = await import('../lib/api');
    expect(otpNotice({ sent: true, delivery: 'SMS', validMinutes: 5 }, '9876543210')).toContain('We sent a 6-digit code by SMS');
    const dev = otpNotice({ sent: false, delivery: 'TEST', validMinutes: 5 }, '9876543210');
    expect(dev).toContain('Enter the 6-digit verification code');
    expect(dev).not.toContain('We sent');
    for (const text of [dev, otpNotice({ sent: false, delivery: 'LOG' }, '9876543210'), otpNotice({ testOtp: '123456' }, '9876543210')]) {
      expect(text).not.toMatch(/\b(DEV|TEST|TESTING|Testing|test mode)\b/);
    }
    expect(otpNotice({ sent: false, delivery: 'TEST', testOtp: '123456' }, '9876543210')).toContain('123456');
  });
});
