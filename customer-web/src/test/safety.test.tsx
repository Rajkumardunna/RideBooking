import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { ReportBlockButton, SafetyPage } from '../pages/SafetyPages';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

function setup(responses: (url: string, method: string) => unknown) {
  const calls: { url: string; method: string; body?: string }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET';
    calls.push({ url, method, body: init?.body as string | undefined });
    return new Response(JSON.stringify(responses(url, method) ?? {}), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
  return { api, calls };
}

describe('customer safety', () => {
  it('lists blocked people and unblocks by the blocked user id', async () => {
    const { api, calls } = setup((url, method) => {
      if (url.endsWith('/api/safety/blocks') && method === 'GET') return [{ id: 5, blockedId: 77, reason: 'FRAUD', createdAt: '2026-12-01T10:00:00Z' }];
      if (url.endsWith('/api/safety/trusted-contacts') || url.endsWith('/api/safety/reports')) return [];
      return { ok: true };
    });
    render(<AuthProvider api={api}><MemoryRouter><SafetyPage /></MemoryRouter></AuthProvider>);
    await userEvent.click(await screen.findByRole('button', { name: 'Unblock' }));
    await waitFor(() => expect(calls.some((c) => c.method === 'DELETE' && c.url.endsWith('/api/safety/blocks/77'))).toBe(true));
  });

  it('rejects an invalid trusted-contact phone without calling the server', async () => {
    const { api, calls } = setup((url) => (url.includes('/api/safety/') ? [] : {}));
    render(<AuthProvider api={api}><MemoryRouter><SafetyPage /></MemoryRouter></AuthProvider>);
    await userEvent.type(await screen.findByLabelText(/^Name/), 'Asha');
    await userEvent.type(screen.getByLabelText(/^Mobile/), '12345');
    await userEvent.click(screen.getByRole('button', { name: /Add contact/ }));
    expect(await screen.findByText(/valid 10-digit mobile/)).toBeInTheDocument();
    expect(calls.some((c) => c.method === 'POST' && c.url.endsWith('/api/safety/trusted-contacts'))).toBe(false);
  });

  it('reports and blocks the driver of a ride', async () => {
    const { api, calls } = setup(() => ({ id: 1 }));
    render(<AuthProvider api={api}><MemoryRouter><ReportBlockButton userId={42} rideType="LOCAL_RIDE" rideId={9} who="driver" /></MemoryRouter></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: /Report \/ block driver/ }));
    await userEvent.selectOptions(screen.getByLabelText('Reason'), 'HARASSMENT');
    await userEvent.click(screen.getByRole('button', { name: 'Send report' }));
    await waitFor(() => expect(calls.some((c) => c.url.endsWith('/api/safety/blocks'))).toBe(true));
    const rep = calls.find((c) => c.url.endsWith('/api/safety/reports') && c.method === 'POST')!;
    expect(JSON.parse(rep.body!)).toMatchObject({ reportedUserId: 42, rideType: 'LOCAL_RIDE', rideId: 9, reason: 'HARASSMENT' });
    const blk = calls.find((c) => c.url.endsWith('/api/safety/blocks') && c.method === 'POST')!;
    expect(JSON.parse(blk.body!)).toEqual({ userId: 42, reason: 'HARASSMENT' });
  });
});
