import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { Login } from '../Login';
import { CreateStaffDialog } from '../pages/UsersPages';
import { SignInForm } from '../SignInForm';
import { ToastProvider } from '../ui/components';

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

describe('admin 2-step sign-in', () => {
  it('asks for the code after the password and signs in with both', async () => {
    const { api, calls } = fakeApi({
      '/api/auth/login': (b) => b.otp === '654321' ? [200, tokens(['SUPER_ADMIN'])]
        : [403, { code: 'OTP_REQUIRED', message: 'Admin account: enter the code sent to your mobile, on the Admin portal.' }],
    });
    const done = vi.fn();
    render(<AuthProvider api={api}><SignInForm heading="Sign in" onSignedIn={done} /></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000001');
    await userEvent.type(screen.getByLabelText('Password'), 'Right@1234');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText(/enter the code sent to your mobile/)).toBeInTheDocument();
    expect(done).not.toHaveBeenCalled();
    await userEvent.type(screen.getByLabelText('6-digit code'), '654321');
    await userEvent.click(screen.getByRole('button', { name: 'Verify and sign in' }));
    await waitFor(() => expect(done).toHaveBeenCalledTimes(1));
    const logins = calls.filter((c) => c.url === '/api/auth/login');
    expect(logins.map((c) => c.body.otp)).toEqual([undefined, '654321']);
    expect(logins[1].body.password).toBe('Right@1234');
  });
});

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

describe('admin portal sign-in', () => {
  it('one sign-in for every admin role: no per-role portal links and no sign-up', () => {
    const { api } = fakeApi({});
    render(<AuthProvider api={api}><Login /></AuthProvider>);
    expect(screen.getByRole('heading', { name: 'Admin sign in' })).toBeInTheDocument();
    expect(screen.queryByText(/create account|sign up|register/i)).toBeNull();
    expect(screen.queryByText(/Super Admin Portal|City Admin Portal|Support Portal/)).toBeNull();
    expect(document.querySelector('a[href="/super-admin"], a[href="/city-admin"], a[href="/support-admin"]')).toBeNull();
  });

  it('a City Admin and a Support Admin both stay signed in on the same page', async () => {
    for (const role of ['CITY_ADMIN', 'SUPPORT_ADMIN']) {
      const { api, calls } = fakeApi({ '/api/auth/login': () => [200, tokens(['CUSTOMER', role])] });
      const { unmount } = render(<AuthProvider api={api}><Login /></AuthProvider>);
      await userEvent.type(screen.getByLabelText('Mobile number'), '9000000002');
      await userEvent.type(screen.getByLabelText('Password'), 'Staff12345');
      await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
      await waitFor(() => expect(api.user?.roles).toContain(role));
      expect(calls.map((c) => c.url)).not.toContain('/api/auth/logout');
      unmount();
    }
  });

  it('a customer is signed out again on the admin sign-in', async () => {
    const { api, calls } = fakeApi({ '/api/auth/login': () => [200, tokens(['CUSTOMER'])] });
    render(<AuthProvider api={api}><Login /></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000020');
    await userEvent.type(screen.getByLabelText('Password'), 'Customer123');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByText(/cannot use the admin portal/)).toBeInTheDocument();
    expect(calls.map((c) => c.url)).toContain('/api/auth/logout');
    expect(api.user).toBeNull();
  });
});

describe('Super Admin creates staff accounts', () => {
  const wrap = (node: React.ReactNode, api: ApiClient) => <ToastProvider><AuthProvider api={api}>{node}</AuthProvider></ToastProvider>;

  it('checks the form, needs a city for City Admin, and never asks for a password', async () => {
    const { api, calls } = fakeApi({ '/api/admin/cities': () => [200, [{ id: 1, name: 'Hyderabad' }, { id: 2, name: 'Vijayawada' }]] }, ['SUPER_ADMIN']);
    render(wrap(<CreateStaffDialog onClose={() => undefined} onSaved={() => undefined} />, api));
    expect(screen.queryByLabelText(/password/i)).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(screen.getByText('Enter a valid 10-digit mobile number')).toBeInTheDocument();
    expect(screen.getByText('City Admin needs at least one city')).toBeInTheDocument();
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(0);
  });

  it('sends the new City Admin with chosen cities', async () => {
    const saved = vi.fn();
    const { api, calls } = fakeApi({
      '/api/admin/cities': () => [200, [{ id: 1, name: 'Hyderabad' }, { id: 2, name: 'Vijayawada' }]],
      '/api/admin/users/staff': () => [200, {}],
    }, ['SUPER_ADMIN']);
    render(wrap(<CreateStaffDialog onClose={() => undefined} onSaved={saved} />, api));
    await userEvent.type(screen.getByLabelText('Mobile number'), '9876543210');
    await userEvent.type(screen.getByLabelText('Full name'), 'Vijayawada Lead');
    await userEvent.click(await screen.findByLabelText('Vijayawada'));
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'New city lead');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    await waitFor(() => expect(saved).toHaveBeenCalled());
    expect(calls.find((c) => c.url === '/api/admin/users/staff')?.body).toEqual({
      phone: '9876543210', fullName: 'Vijayawada Lead', email: '', roles: ['CITY_ADMIN'], cityIds: [2], reason: 'New city lead' });
  });
});
