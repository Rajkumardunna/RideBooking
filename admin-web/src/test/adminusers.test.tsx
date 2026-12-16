import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { AdminUsersPage, adminRoleNames } from '../pages/AdminUsersPage';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
type Call = { url: string; search: string; method: string; body: Record<string, unknown> };

const row = (id: number, name: string, phone: string, roles: string[], status = 'ACTIVE', cities: number[] = []) => ({
  user: { id, phone, fullName: name, roles: ['CUSTOMER', ...roles] }, status, createdAt: '2026-12-14T10:00:00Z', adminCityIds: cities,
});

function setup() {
  const calls: Call[] = [];
  const answers: Record<string, (b: Record<string, unknown>) => unknown> = {
    '/api/me': () => ({ id: 1, phone: '9000000001', fullName: 'Me Super', roles: ['CUSTOMER', 'SUPER_ADMIN'] }),
    '/api/admin/cities': () => [{ id: 1, name: 'Hyderabad' }, { id: 2, name: 'Vijayawada' }],
    '/api/admin/users/admins': () => ({ content: [
      row(1, 'Me Super', '9000000001', ['SUPER_ADMIN']),
      row(2, 'Hyd Lead', '9000000002', ['CITY_ADMIN'], 'ACTIVE', [1, 2]),
      row(3, 'Desk', '9000000003', ['SUPPORT_ADMIN'], 'DEACTIVATED'),
    ], number: 0, totalPages: 1, totalElements: 3 }),
    '/api/admin/users/2/phone/send-otp': () => ({ sent: false, delivery: 'TEST', validMinutes: 5, resendAfterSeconds: 30, testOtp: '482913' }),
    '/api/admin/users/1/phone/send-otp': () => ({ sent: false, delivery: 'TEST', validMinutes: 5, resendAfterSeconds: 30, testOtp: '111222' }),
    '/api/auth/logout': () => ({}),
  };
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const u = new URL(url);
    const body = init?.body ? JSON.parse(String(init.body)) : {};
    calls.push({ url: u.pathname, search: u.search, method: init?.method ?? 'GET', body });
    const a = answers[u.pathname];
    return new Response(JSON.stringify(a ? a(body) : row(2, 'Hyd Lead', '9000000002', ['CITY_ADMIN'])), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const storage = memStorage();
  storage.setItem('t.access', 'a');
  storage.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Me Super', roles: ['CUSTOMER', 'SUPER_ADMIN'] }));
  const api = new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn });
  render(<MemoryRouter><ToastProvider><AuthProvider api={api}><AdminUsersPage /></AuthProvider></ToastProvider></MemoryRouter>);
  return calls;
}

describe('Admin User Management', () => {
  it('names admin roles only', () => {
    expect(adminRoleNames(['CUSTOMER', 'CITY_ADMIN', 'DRIVER'])).toEqual(['City Admin']);
    expect(adminRoleNames(['SUPPORT_ADMIN', 'SUPER_ADMIN'])).toEqual(['Super Admin', 'Support Admin']);
  });

  it('lists admin accounts with roles, city names and status; no actions on your own account', async () => {
    const calls = setup();
    const lead = (await screen.findByText('Hyd Lead')).closest('tr')!;
    expect(within(lead).getByText('City Admin')).toBeInTheDocument();
    expect(await within(lead).findByText('Hyderabad, Vijayawada')).toBeInTheDocument();
    expect(within(lead).getByRole('button', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(lead).getByRole('button', { name: 'Reset access' })).toBeInTheDocument();
    const desk = screen.getByText('Desk').closest('tr')!;
    expect(within(desk).getByRole('button', { name: 'Activate' })).toBeInTheDocument();
    const me = screen.getByText('Me Super').closest('tr')!;
    expect(within(me).queryByRole('button', { name: /Deactivate|Suspend|Reset access/ })).toBeNull();
    expect(calls.some((c) => c.url === '/api/admin/users/admins')).toBe(true);
  });

  it('deactivate and reset access need a reason and never show a password', async () => {
    const calls = setup();
    const lead = (await screen.findByText('Hyd Lead')).closest('tr')!;
    await userEvent.click(within(lead).getByRole('button', { name: 'Reset access' }));
    expect(screen.queryByLabelText(/password/i)).toBeNull();
    await userEvent.type(screen.getByLabelText('Reason (required)'), 'Lost phone');
    await userEvent.click(screen.getAllByRole('button', { name: 'Reset access' }).pop()!);
    await waitFor(() => expect(calls.some((c) => c.url === '/api/admin/users/2/reset-access' && c.body.reason === 'Lost phone')).toBe(true));

    await userEvent.click(within(screen.getByText('Hyd Lead').closest('tr')!).getByRole('button', { name: 'Deactivate' }));
    await userEvent.type(screen.getByLabelText('Reason (required)'), 'Left the team');
    await userEvent.click(screen.getAllByRole('button', { name: 'Deactivate' }).pop()!);
    await waitFor(() => expect(calls.some((c) => c.url === '/api/admin/users/2/deactivate' && c.body.reason === 'Left the team')).toBe(true));
  });

  it('edits name and email with a reason; the mobile number is read-only there; roles and cities are kept', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Hyd Lead')).closest('tr')!).getByRole('button', { name: 'Edit' }));
    expect(screen.getByLabelText(/Mobile number/)).toBeDisabled();
    expect(screen.getByLabelText('City Admin')).toBeChecked();
    expect(await screen.findByLabelText('Hyderabad')).toBeChecked();
    expect(screen.getByLabelText('Vijayawada')).toBeChecked();
    await userEvent.clear(screen.getByLabelText('Full name'));
    await userEvent.type(screen.getByLabelText('Full name'), 'Hyderabad Lead');
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'Name spelling');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/2/details')?.body)
      .toEqual({ fullName: 'Hyderabad Lead', email: '', reason: 'Name spelling', staffRoles: ['CITY_ADMIN'], cityIds: [1, 2] }));
  });

  it('edit changes the cities of a City Admin, and needs at least one city', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Hyd Lead')).closest('tr')!).getByRole('button', { name: 'Edit' }));
    await userEvent.click(await screen.findByLabelText('Hyderabad'));
    await userEvent.click(screen.getByLabelText('Vijayawada'));
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'Move city');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('City Admin needs at least one city')).toBeInTheDocument();
    expect(calls.some((c) => c.url === '/api/admin/users/2/details')).toBe(false);
    await userEvent.click(screen.getByLabelText('Vijayawada'));
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/2/details')?.body)
      .toMatchObject({ staffRoles: ['CITY_ADMIN'], cityIds: [2], reason: 'Move city' }));
  });

  it('edit can turn a Support Admin into a City Admin with cities', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Desk')).closest('tr')!).getByRole('button', { name: 'Edit' }));
    expect(screen.getByText('No city ticked: this Support Admin works on all cities.')).toBeInTheDocument();
    await userEvent.click(screen.getByLabelText('Support Admin'));
    await userEvent.click(screen.getByLabelText('City Admin'));
    await userEvent.click(await screen.findByLabelText('Vijayawada'));
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'New city');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/3/details')?.body)
      .toMatchObject({ staffRoles: ['CITY_ADMIN'], cityIds: [2] }));
  });

  it('Support Admin shows All cities and can be limited to chosen cities in Edit', async () => {
    const calls = setup();
    const desk = (await screen.findByText('Desk')).closest('tr')!;
    expect(within(desk).getByText('All cities')).toBeInTheDocument();
    await userEvent.click(within(desk).getByRole('button', { name: 'Edit' }));
    expect(screen.getByText('Cities this Support Admin works on')).toBeInTheDocument();
    await userEvent.click(screen.getByLabelText('Hyderabad'));
    expect(screen.getByText(/sees tickets, SOS, reports, payments and people of these cities only/)).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'Hyderabad desk');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/3/details')?.body)
      .toMatchObject({ staffRoles: ['SUPPORT_ADMIN'], cityIds: [1] }));
  });

  it('Super Admin never sends a city list', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Desk')).closest('tr')!).getByRole('button', { name: 'Edit' }));
    await userEvent.click(screen.getByLabelText('Hyderabad'));
    await userEvent.click(screen.getByLabelText('Super Admin'));
    expect(screen.queryByLabelText('Hyderabad')).toBeNull();
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'Promote');
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/3/details')?.body)
      .toMatchObject({ staffRoles: ['SUPER_ADMIN', 'SUPPORT_ADMIN'], cityIds: [] }));
  });

  it('changes an admin mobile number with a code sent to the new number and a reason', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Hyd Lead')).closest('tr')!).getByRole('button', { name: 'Change mobile' }));
    expect(screen.getByLabelText('Current mobile number')).toBeDisabled();
    await userEvent.type(screen.getByLabelText('New mobile number'), '12345');
    await userEvent.click(screen.getByRole('button', { name: 'Send code to new number' }));
    expect(await screen.findByText('Enter a valid 10-digit mobile number')).toBeInTheDocument();
    await userEvent.clear(screen.getByLabelText('New mobile number'));
    await userEvent.type(screen.getByLabelText('New mobile number'), '9876500001');
    await userEvent.click(screen.getByRole('button', { name: 'Send code to new number' }));
    expect(await screen.findByText('482913')).toBeInTheDocument();
    expect(calls.find((c) => c.url === '/api/admin/users/2/phone/send-otp')?.body).toEqual({ newPhone: '9876500001' });
    expect(screen.queryByLabelText('Your current password')).toBeNull();
    await userEvent.type(screen.getByLabelText('Code sent to 9876500001'), '482913');
    await userEvent.click(screen.getByRole('button', { name: 'Change number' }));
    expect(await screen.findByText('Please write a reason')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'New SIM');
    await userEvent.click(screen.getByRole('button', { name: 'Change number' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/2/phone' && c.method === 'PUT')?.body)
      .toEqual({ newPhone: '9876500001', otp: '482913', reason: 'New SIM' }));
  });

  it('a Super Admin changing their own number also gives the current password', async () => {
    const calls = setup();
    await userEvent.click(within((await screen.findByText('Me Super')).closest('tr')!).getByRole('button', { name: 'Change mobile' }));
    await userEvent.type(screen.getByLabelText('New mobile number'), '9876500002');
    await userEvent.click(screen.getByRole('button', { name: 'Send code to new number' }));
    await userEvent.type(await screen.findByLabelText('Code sent to 9876500002'), '111222');
    await userEvent.type(screen.getByLabelText('Reason (required, kept in the audit log)'), 'My new SIM');
    await userEvent.click(screen.getByRole('button', { name: 'Change number' }));
    expect(await screen.findByText('Enter your current password')).toBeInTheDocument();
    expect(calls.some((c) => c.url === '/api/admin/users/1/phone')).toBe(false);
    await userEvent.type(screen.getByLabelText('Your current password'), 'Secret@123');
    await userEvent.click(screen.getByRole('button', { name: 'Change number' }));
    await waitFor(() => expect(calls.find((c) => c.url === '/api/admin/users/1/phone')?.body)
      .toEqual({ newPhone: '9876500002', otp: '111222', reason: 'My new SIM', currentPassword: 'Secret@123' }));
  });
});
