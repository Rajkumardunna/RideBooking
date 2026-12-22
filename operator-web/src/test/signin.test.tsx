import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { Login } from '../Login';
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

describe('operator portal sign-in', () => {
  it('names the portal and offers a new operator to create an account here', async () => {
    const { api } = fakeApi({});
    render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
    expect(screen.getByRole('heading', { name: 'Bus Operator sign in' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Create a RideBooking account/ })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Create operator account' }));
    expect(screen.getByRole('heading', { name: 'Create operator account' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByRole('heading', { name: 'Bus Operator sign in' })).toBeInTheDocument();
  });

  it('new operator: verifies the number, checks the details, creates the account and is signed in', async () => {
    const { api, calls } = fakeApi({
      '/api/auth/otp/send': () => [200, { sent: false, delivery: 'TEST', testOtp: '123456', validMinutes: 5, resendAfterSeconds: 30 }],
      '/api/auth/register': () => [200, tokens(['CUSTOMER'])],
    });
    render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Create operator account' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
    expect(screen.getByText('Enter a valid 10-digit mobile number')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000003');
    await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
    expect(await screen.findByText('Your code is 123456')).toBeInTheDocument();
    expect(calls.find((c) => c.url === '/api/auth/otp/send')?.body).toEqual({ phone: '9000000003', purpose: 'REGISTER' });
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(screen.getByText('Enter the 6-digit code')).toBeInTheDocument();
    expect(screen.getByText('Enter your full name')).toBeInTheDocument();
    expect(screen.getByText('At least 8 characters with a letter and a number')).toBeInTheDocument();
    expect(calls.some((c) => c.url === '/api/auth/register')).toBe(false);
    await userEvent.type(screen.getByLabelText('6-digit code'), '123456');
    await userEvent.type(screen.getByLabelText('Your full name'), 'Sri Travels Owner');
    await userEvent.type(screen.getByLabelText('Password'), 'Travels@123');
    await userEvent.type(screen.getByLabelText('Type the password again'), 'Travels@123');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    await waitFor(() => expect(api.accessToken).toBe('a'));
    const reg = calls.find((c) => c.url === '/api/auth/register')!;
    expect(reg.body).toMatchObject({ phone: '9000000003', otp: '123456', fullName: 'Sri Travels Owner', password: 'Travels@123' });
    expect(reg.body).not.toHaveProperty('email');
  });

  it('a number that already has an account is sent to sign-in with the number filled in', async () => {
    const { api } = fakeApi({
      '/api/auth/otp/send': () => [409, { code: 'PHONE_ALREADY_REGISTERED', message: 'This mobile number is already registered. Please log in.' }],
    });
    render(<AuthProvider api={api}><Login title="Run your bus business" subtitle="" /></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Create operator account' }));
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000001');
    await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('already registered');
    await userEvent.click(within(alert).getByRole('button', { name: 'Sign in' }));
    expect(screen.getByRole('heading', { name: 'Bus Operator sign in' })).toBeInTheDocument();
    expect((screen.getByLabelText('Mobile number') as HTMLInputElement).value).toBe('9000000001');
  });
});
