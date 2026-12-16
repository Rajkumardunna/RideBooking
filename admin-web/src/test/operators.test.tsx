import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { NAV } from '../nav';
import { OperatorsPage } from '../pages/BusPages';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

const op = (id: number, name: string, status: string, baseCityId: number | null) => ({
  id, name, contactPhone: '9876543210', status, supportsTransfer: false, ratingAvg: 0, ratingCount: 0, ownerUserId: 9, createdAt: '2026-12-16T10:00:00Z', baseCityId,
});

function setup(roles: string[], cityAdminCanApprove = true) {
  const user = { id: 1, phone: '9000000002', fullName: 'Me', roles: ['CUSTOMER', ...roles] };
  const answers: Record<string, unknown> = {
    '/api/me': user,
    '/api/admin/cities': [{ id: 1, name: 'Hyderabad' }],
    '/api/admin/bus/operators/approval-policy': { cityAdminCanApprove },
    '/api/admin/bus/operators': [op(1, 'New Travels', 'PENDING', 1), op(2, 'Live Travels', 'APPROVED', 1), op(3, 'Paused Travels', 'SUSPENDED', 1), op(4, 'Old Travels', 'APPROVED', null)],
  };
  const fetchFn = (async (url: string) => {
    const a = answers[new URL(url).pathname];
    return new Response(JSON.stringify(a ?? []), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const storage = memStorage();
  storage.setItem('t.access', 'a');
  storage.setItem('t.user', JSON.stringify(user));
  const api = new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn });
  render(<MemoryRouter><ToastProvider><AuthProvider api={api}><OperatorsPage /></AuthProvider></ToastProvider></MemoryRouter>);
}

const rowOf = async (name: string) => (await screen.findByText(name)).closest('tr')!;

describe('Bus Operators page', () => {
  it('is in the menu for City Admin too', () => {
    const item = NAV.flatMap((g) => g.items).find((i) => i.path === '/operators')!;
    expect(item.roles).toEqual(expect.arrayContaining(['SUPER_ADMIN', 'CITY_ADMIN', 'SUPPORT_ADMIN']));
  });

  it('City Admin can approve or reject, but not suspend, reinstate or change city', async () => {
    setup(['CITY_ADMIN']);
    const pending = await rowOf('New Travels');
    expect(within(pending).getByRole('button', { name: 'Approve' })).toBeInTheDocument();
    expect(within(pending).getByRole('button', { name: 'Reject' })).toBeInTheDocument();
    expect(within(pending).getByText('Hyderabad')).toBeInTheDocument();
    expect(within(await rowOf('Live Travels')).queryByRole('button', { name: 'Suspend' })).toBeNull();
    expect(within(await rowOf('Paused Travels')).queryByRole('button', { name: 'Reinstate' })).toBeNull();
    expect(screen.queryByRole('button', { name: /city/i })).toBeNull();
    expect(screen.queryByRole('tab', { name: 'Corporate accounts' })).toBeNull();
  });

  it('City Admin cannot approve when Super Admin turned it off', async () => {
    setup(['CITY_ADMIN'], false);
    expect(await screen.findByText(/approval by City Admin is turned off/)).toBeInTheDocument();
    const pending = await rowOf('New Travels');
    expect(within(pending).queryByRole('button', { name: 'Approve' })).toBeNull();
    expect(within(pending).queryByRole('button', { name: 'Reject' })).toBeNull();
  });

  it('Super Admin also suspends, reinstates and sets the base city', async () => {
    setup(['SUPER_ADMIN'], false);
    expect(within(await rowOf('New Travels')).getByRole('button', { name: 'Approve' })).toBeInTheDocument();
    expect(within(await rowOf('Live Travels')).getByRole('button', { name: 'Suspend' })).toBeInTheDocument();
    expect(within(await rowOf('Paused Travels')).getByRole('button', { name: 'Reinstate' })).toBeInTheDocument();
    const old = await rowOf('Old Travels');
    expect(within(old).getByText('Not set')).toBeInTheDocument();
    expect(within(old).getByRole('button', { name: 'Set city' })).toBeInTheDocument();
  });

  it('Support Admin only looks', async () => {
    setup(['SUPPORT_ADMIN']);
    const pending = await rowOf('New Travels');
    expect(within(pending).queryByRole('button', { name: 'Approve' })).toBeNull();
    expect(within(pending).getByRole('button', { name: 'Staff' })).toBeInTheDocument();
  });
});
