import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { Login, customerSiteUrl, isLocalNetworkHost } from '../Login';
import { resetEnvironmentCache } from '../ui/EnvBadge';
import { SignInForm } from '../SignInForm';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
type Call = { url: string; method: string; body: Record<string, unknown> };
/** Fake backend: answers by path and records every call. */
function fakeApi(answers: Record<string, (b: Record<string, unknown>) => [number, unknown]>, signedInRoles?: string[]) {
  const calls: Call[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const path = new URL(url).pathname;
    const body = init?.body ? JSON.parse(String(init.body)) : {};
    calls.push({ url: path, method: init?.method ?? 'GET', body });
    const a = answers[path];
    const [status, data] = a ? a(body) : [200, {}];
    return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const storage = memStorage();
  if (signedInRoles) {
    storage.setItem('t.access', 'a');
    storage.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Super', roles: signedInRoles }));
  }
  return { api: new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn }), calls };
}
const tokens = (roles: string[]) => ({ accessToken: 'a', refreshToken: 'r', expiresInSeconds: 900, user: { id: 7, phone: '9000000003', fullName: 'Staff', roles } });

describe('staff sign-in form', () => {
  it('validates mobile and password before calling the server, and the password can be shown', async () => {
    const { api, calls } = fakeApi({});
    render(<AuthProvider api={api}><SignInForm heading="Sign in" /></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByText('Enter a valid 10-digit mobile number')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000001');
    await userEvent.type(screen.getByLabelText('Password'), 'short');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByText('Password has at least 8 characters')).toBeInTheDocument();
    expect(calls.filter((c) => c.url !== '/api/public/app-config')).toHaveLength(0); // only the environment badge may call
    const field = screen.getByLabelText('Password') as HTMLInputElement;
    expect(field.type).toBe('password');
    await userEvent.click(screen.getByRole('button', { name: 'Show password' }));
    expect(field.type).toBe('text');
  });

  it('mobile number keeps digits only (max 10)', async () => {
    const { api } = fakeApi({});
    render(<AuthProvider api={api}><SignInForm heading="Sign in" /></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Mobile number'), '90a00-000 0011');
    expect((screen.getByLabelText('Mobile number') as HTMLInputElement).value).toBe('9000000001');
  });

  it('shows the server error and sends only one request for a double click', async () => {
    let release: () => void = () => undefined;
    const calls: string[] = [];
    const fetchFn = (async (url: string) => {
      calls.push(url);
      await new Promise<void>((r) => { release = r; });
      return new Response(JSON.stringify({ code: 'UNAUTHORIZED', message: 'Mobile number or password is wrong' }), { status: 401 });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
    render(<AuthProvider api={api}><SignInForm heading="Sign in" /></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000001');
    await userEvent.type(screen.getByLabelText('Password'), 'Wrong@1234');
    const button = screen.getByRole('button', { name: 'Sign in' });
    fireEvent.click(button);
    fireEvent.click(button);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Signing in…' })).toBeDisabled());
    release();
    expect(await screen.findByText('Mobile number or password is wrong')).toBeInTheDocument();
    expect(calls).toHaveLength(1);
  });

  it('OTP sign-in: sends a code, numeric code field, resend waits, then signs in', async () => {
    const { api, calls } = fakeApi({
      '/api/auth/otp/send': () => [200, { sent: true, validMinutes: 5, testOtp: null }],
      '/api/auth/login/otp': () => [200, tokens(['CUSTOMER', 'SUPPORT_ADMIN'])],
    });
    const signedIn = vi.fn();
    render(<AuthProvider api={api}><SignInForm heading="Sign in" onSignedIn={signedIn} /></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in with OTP' }));
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000003');
    await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
    const code = await screen.findByLabelText('6-digit code');
    expect(code).toHaveAttribute('inputmode', 'numeric');
    expect(code).toHaveAttribute('autocomplete', 'one-time-code');
    expect(screen.getByRole('button', { name: /Send again in \d+ s/ })).toBeDisabled();
    expect(screen.queryByText(/Your code is/)).toBeNull(); // the code is shown only when a local testing server returns it
    await userEvent.type(code, '12ab3456');
    expect((code as HTMLInputElement).value).toBe('123456');
    await userEvent.click(screen.getByRole('button', { name: 'Verify and sign in' }));
    await waitFor(() => expect(signedIn).toHaveBeenCalled());
    expect(calls.map((c) => c.url)).toEqual(['/api/auth/otp/send', '/api/auth/login/otp']);
    expect(calls[0].body).toEqual({ phone: '9000000003', purpose: 'LOGIN' });
  });

  it('forgot password: needs a strong matching password, then returns to sign-in', async () => {
    const { api, calls } = fakeApi({
      '/api/auth/otp/send': () => [200, { sent: true, validMinutes: 5, testOtp: '654321' }],
      '/api/auth/password/reset': () => [200, { ok: true }],
    });
    render(<AuthProvider api={api}><SignInForm heading="Sign in" /></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Forgot password?' }));
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000002');
    await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
    expect(await screen.findByText('Your code is 654321')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('6-digit code'), '654321');
    await userEvent.type(screen.getByLabelText('New password'), 'onlyletters');
    await userEvent.type(screen.getByLabelText('Type the new password again'), 'different1');
    await userEvent.click(screen.getByRole('button', { name: 'Save new password' }));
    expect(screen.getByText('At least 8 characters with a letter and a number')).toBeInTheDocument();
    expect(screen.getByText('The two passwords are not the same')).toBeInTheDocument();
    await userEvent.clear(screen.getByLabelText('New password'));
    await userEvent.type(screen.getByLabelText('New password'), 'NewPass123');
    await userEvent.clear(screen.getByLabelText('Type the new password again'));
    await userEvent.type(screen.getByLabelText('Type the new password again'), 'NewPass123');
    await userEvent.click(screen.getByRole('button', { name: 'Save new password' }));
    expect(await screen.findByText('Password changed. Sign in with your new password.')).toBeInTheDocument();
    expect(calls[calls.length - 1]).toEqual({ url: '/api/auth/password/reset', method: 'POST', body: { phone: '9000000002', otp: '654321', newPassword: 'NewPass123' } });
  });
});

describe('operator portal sign-in', () => {
  it('names the portal and explains how a new operator registers', () => {
    const { api } = fakeApi({});
    render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
    expect(screen.getByRole('heading', { name: 'Bus Operator sign in' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Create a RideBooking account' })).toHaveAttribute('href', expect.stringContaining(':5175/register'));
  });

  it('on a hosted portal links to the customer website the server names, never to port 5175', async () => {
    resetEnvironmentCache();
    const { api } = fakeApi({ '/api/public/app-config': () => [200, { customerWebsite: 'https://shop.example.com' }] });
    expect(customerSiteUrl('/register', 'https://shop.example.com/')).toBe('https://shop.example.com/register');
    expect(isLocalNetworkHost('rbdevoperator.onrender.com')).toBe(false);
    expect(isLocalNetworkHost('192.168.1.5')).toBe(true);
    const where = window.location;
    Object.defineProperty(window, 'location', { configurable: true, value: { ...where, protocol: 'https:', hostname: 'ops.example.com' } });
    try {
      expect(customerSiteUrl('/register', '')).toBeNull();
      render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
      expect(await screen.findByRole('link', { name: 'Create a RideBooking account' })).toHaveAttribute('href', 'https://shop.example.com/register');
    } finally {
      Object.defineProperty(window, 'location', { configurable: true, value: where });
    }
  });

  it('on a hosted portal with no customer website configured shows plain text instead of a broken link', async () => {
    resetEnvironmentCache();
    const { api, calls } = fakeApi({ '/api/public/app-config': () => [200, {}] });
    const where = window.location;
    Object.defineProperty(window, 'location', { configurable: true, value: { ...where, protocol: 'https:', hostname: 'ops.example.com' } });
    try {
      render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
      await waitFor(() => expect(calls.some((c) => c.url === '/api/public/app-config')).toBe(true));
      expect(screen.queryByRole('link', { name: /Create a RideBooking account/ })).toBeNull();
      expect(screen.getByText(/Create a RideBooking account in the RideBooking app/)).toBeInTheDocument();
    } finally {
      Object.defineProperty(window, 'location', { configurable: true, value: where });
    }
  });
});
