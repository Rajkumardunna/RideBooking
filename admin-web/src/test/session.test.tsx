import { act, render, screen } from '@testing-library/react';
import { ApiClient, CLOSED_GRACE_MS, HEARTBEAT_MS, IDLE_LIMIT_MS, Storage } from '../lib/api';
import { AuthProvider, sessionEndedText, useAuth } from '../lib/auth';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const user = { id: 1, phone: '9000000001', fullName: 'Super', roles: ['SUPER_ADMIN'] };

/** A tab's storage holding a sign-in whose page was last open `seenAgo` ms ago and last used `activeAgo` ms ago. */
function signedIn(seenAgo: number, activeAgo: number, now = Date.now()) {
  const storage = memStorage();
  storage.setItem('t.access', 'A1');
  storage.setItem('t.refresh', 'R1');
  storage.setItem('t.user', JSON.stringify(user));
  storage.setItem('t.seen', String(now - seenAgo));
  storage.setItem('t.active', String(now - activeAgo));
  const calls: { path: string; auth?: string }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const path = new URL(url).pathname;
    calls.push({ path, auth: (init?.headers as Record<string, string> | undefined)?.Authorization });
    if (path === '/api/me') return json(200, user);
    return json(200, { ok: true });
  }) as unknown as typeof fetch;
  return { storage, calls, api: new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn }) };
}

function Probe() {
  const { user: u, sessionEnded } = useAuth();
  return <div>{u ? 'signed in as ' + u.fullName : 'signed out: ' + (sessionEndedText(sessionEnded) ?? 'none')}</div>;
}

describe('staff sign-in does not outlive the tab or a long break', () => {
  afterEach(() => { vi.useRealTimers(); });

  it('a reload of an open tab stays signed in', () => {
    const { api } = signedIn(5_000, 60_000);
    render(<AuthProvider api={api} sessionGuard><Probe /></AuthProvider>);
    expect(screen.getByText('signed in as Super')).toBeInTheDocument();
  });

  it('opening the portal again after the tab or browser was closed asks for the password', async () => {
    const { api, storage, calls } = signedIn(CLOSED_GRACE_MS + 60_000, CLOSED_GRACE_MS + 60_000);
    render(<AuthProvider api={api} sessionGuard><Probe /></AuthProvider>);
    expect(screen.getByText(/signed out: For safety you are signed out when the portal tab or browser is closed/)).toBeInTheDocument();
    expect(storage.getItem('t.access')).toBeNull();
    expect(storage.getItem('t.refresh')).toBeNull();
    await act(async () => { await Promise.resolve(); });
    // The old session is also ended on the server, so its refresh token is useless.
    expect(calls).toContainEqual({ path: '/api/auth/logout', auth: 'Bearer A1' });
  });

  it('a sign-in with no "still open" note (older version, or tokens copied in) is not trusted', () => {
    const { api, storage } = signedIn(0, 0);
    storage.removeItem('t.seen');
    storage.removeItem('t.active');
    render(<AuthProvider api={api} sessionGuard><Probe /></AuthProvider>);
    expect(screen.getByText(/signed out:/)).toBeInTheDocument();
  });

  it('signs out after 30 minutes without activity while the page is open', () => {
    vi.useFakeTimers();
    const { api, storage } = signedIn(0, 0);
    render(<AuthProvider api={api} sessionGuard><Probe /></AuthProvider>);
    expect(screen.getByText('signed in as Super')).toBeInTheDocument();
    act(() => { vi.advanceTimersByTime(IDLE_LIMIT_MS - HEARTBEAT_MS); });
    expect(screen.getByText('signed in as Super')).toBeInTheDocument();
    act(() => { vi.advanceTimersByTime(2 * HEARTBEAT_MS); });
    expect(screen.getByText('signed out: You were signed out after 30 minutes without activity. Please sign in again.')).toBeInTheDocument();
    expect(storage.getItem('t.access')).toBeNull();
  });

  it('using the page keeps it signed in', () => {
    vi.useFakeTimers();
    const { api } = signedIn(0, 0);
    render(<AuthProvider api={api} sessionGuard><Probe /></AuthProvider>);
    for (let i = 0; i < 4; i++) {
      act(() => { vi.advanceTimersByTime(20 * 60_000); });
      act(() => { window.dispatchEvent(new KeyboardEvent('keydown', { key: 'a' })); });
    }
    expect(screen.getByText('signed in as Super')).toBeInTheDocument();
  });

  it('signing in again after a timeout works and clears the message', async () => {
    const { api, storage } = signedIn(CLOSED_GRACE_MS + 1, CLOSED_GRACE_MS + 1);
    const fetchFn = (async () => json(200, { accessToken: 'A2', refreshToken: 'R2', expiresInSeconds: 900, user })) as unknown as typeof fetch;
    (api as unknown as { fetchFn: typeof fetch }).fetchFn = fetchFn;
    function LoginProbe() {
      const { login } = useAuth();
      return <><Probe /><button onClick={() => void login('9000000001', 'pw')}>go</button></>;
    }
    render(<AuthProvider api={api} sessionGuard><LoginProbe /></AuthProvider>);
    expect(screen.getByText(/signed out: For safety/)).toBeInTheDocument();
    await act(async () => { screen.getByText('go').click(); });
    expect(await screen.findByText('signed in as Super')).toBeInTheDocument();
    expect(storage.getItem('t.access')).toBe('A2');
    expect(Number(storage.getItem('t.active'))).toBeGreaterThan(Date.now() - 5_000);
  });

  it('without sessionGuard (customer website style) nothing changes', () => {
    const { api } = signedIn(CLOSED_GRACE_MS * 10, IDLE_LIMIT_MS * 10);
    render(<AuthProvider api={api}><Probe /></AuthProvider>);
    expect(screen.getByText('signed in as Super')).toBeInTheDocument();
  });
});
