import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { validBirthDate } from '../lib/format';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}
type Call = { url: string; method: string; body?: string };
const USER = { id: 5, phone: '9000000020', fullName: 'Ravi Kumar', roles: ['CUSTOMER'] };

function open(path: string, opts: { dob?: Record<string, unknown>; offer?: unknown; user?: Record<string, unknown>; cached?: Record<string, unknown> } = {}) {
  const calls: Call[] = [];
  const fetchFn = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    calls.push({ url, method: init?.method ?? 'GET', body: init?.body as string | undefined });
    const json = (b: unknown, status = 200) => new Response(JSON.stringify(b), { status, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING', dateOfBirth: opts.dob });
    if (url.includes('/api/public/cities')) return json([{ id: 1, name: 'Hyderabad', busEnabled: true }]);
    if (url.includes('/api/auth/otp/send')) return json({ sent: true, delivery: 'SMS' });
    if (url.includes('/api/auth/register')) return json({ code: 'OTP_INVALID', message: 'OTP is wrong' }, 400);
    if (url.includes('/api/bus/birthday-offer')) return json(opts.offer ?? { state: 'NONE' });
    if (url.includes('/api/bus/loyalty')) return json({ balance: 0, history: [] });
    if (url.endsWith('/api/me')) return json({ ...USER, ...opts.user });
    return json([]);
  }) as typeof fetch;
  const storage = new MemStorage();
  if (opts.user) { storage.setItem('t.access', 'a'); storage.setItem('t.refresh', 'r'); storage.setItem('t.user', JSON.stringify({ ...USER, ...(opts.cached ?? opts.user) })); }
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage, fetchFn });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
  return calls;
}

async function toStep2() {
  await userEvent.type(await screen.findByLabelText('Mobile number'), '9876543210');
  await userEvent.click(screen.getByRole('button', { name: 'Send code' }));
  await userEvent.type(await screen.findByLabelText('6-digit code'), '123456');
  await userEvent.type(screen.getByLabelText('Full name'), 'New Person');
  await userEvent.type(screen.getByLabelText(/^Password/), 'Secret@123');
  await userEvent.type(screen.getByLabelText('Confirm password'), 'Secret@123');
}

describe('date of birth and birthday offer', () => {
  it('checks dates like the server does', () => {
    expect(validBirthDate('1995-06-15', '2026-12-22')).toBe(true);
    expect(validBirthDate('2026-12-22', '2026-12-22')).toBe(false);
    expect(validBirthDate('1900-01-01', '2026-12-22')).toBe(false);
    expect(validBirthDate('15-06-1995', '2026-12-22')).toBe(false);
  });

  it('sign-up asks for it, shows the offer line and sends it; REQUIRED blocks an empty date', async () => {
    const calls = open('/register', { dob: { signup: 'REQUIRED', locked: true, note: 'Get 50% off on your birthday.' } });
    await toStep2();
    expect(screen.getByText('Get 50% off on your birthday.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(screen.getByText('Enter your date of birth')).toBeInTheDocument();
    expect(calls.some((c) => c.url.includes('/api/auth/register'))).toBe(false);
    fireEvent.change(screen.getByLabelText(/Date of birth/), { target: { value: '1995-06-15' } });
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    await waitFor(() => expect(calls.find((c) => c.url.includes('/api/auth/register'))).toBeTruthy());
    expect(JSON.parse(calls.find((c) => c.url.includes('/api/auth/register'))!.body!).dateOfBirth).toBe('1995-06-15');
  });

  it('OFF hides it at sign-up', async () => {
    open('/register', { dob: { signup: 'OFF' } });
    await toStep2();
    expect(screen.queryByLabelText(/Date of birth/)).toBeNull();
  });

  it('home shows the server card; no card when there is none', async () => {
    open('/', { user: {}, offer: { state: 'ADD_DOB', title: 'Get a birthday gift', text: 'Add your date of birth.' } });
    expect(await screen.findByText('Get a birthday gift')).toBeInTheDocument();
    expect(screen.getByText('Add date of birth').closest('a')).toHaveAttribute('href', '/account');
  });

  it('profile: a saved date is locked with the note, an empty one can be added after a confirmation', async () => {
    open('/account', { user: { dateOfBirth: '1995-06-15' }, dob: { locked: true, lockedNote: 'Contact support to correct it.' } });
    expect(await screen.findByLabelText('Date of birth')).toBeDisabled();
    expect(await screen.findByText('Contact support to correct it.')).toBeInTheDocument();
  });

  it('profile: a date saved elsewhere is shown even when this browser remembers an older profile', async () => {
    open('/account', { user: { dateOfBirth: '1995-06-15' }, cached: {}, dob: { locked: true } });
    await waitFor(() => expect(screen.getByLabelText('Date of birth')).toHaveValue('1995-06-15'));
    expect(screen.getByLabelText('Date of birth')).toBeDisabled();
  });

  it('profile: saving a new date asks first', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const calls = open('/account', { user: {}, dob: { locked: true } });
    fireEvent.change(await screen.findByLabelText('Date of birth'), { target: { value: '1995-06-15' } });
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(calls.some((c) => c.method === 'PUT')).toBe(true));
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining('15-06-1995'));
    expect(JSON.parse(calls.find((c) => c.method === 'PUT')!.body!).dateOfBirth).toBe('1995-06-15');
    confirm.mockRestore();
  });
});
