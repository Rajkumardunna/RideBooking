import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { AdminUser, DateOfBirthDialog } from '../pages/UsersPages';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

describe('correct a date of birth', () => {
  it('sends the new date with the reason', async () => {
    const calls: { url: string; method?: string; body?: string }[] = [];
    const fetchFn = (async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), method: init?.method, body: init?.body as string });
      return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
    const row: AdminUser = { user: { id: 7, phone: '9000000020', fullName: 'Ravi', roles: ['CUSTOMER'], dateOfBirth: '1990-06-15' }, status: 'ACTIVE', createdAt: '2026-01-01T00:00:00Z', adminCityIds: [] };
    const saved = vi.fn();
    render(<ToastProvider><AuthProvider api={api}><DateOfBirthDialog row={row} onClose={() => undefined} onSaved={saved} /></AuthProvider></ToastProvider>);
    expect(screen.getByText('Saved now: 15-06-1990')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Date of birth'), { target: { value: '1991-06-15' } });
    fireEvent.change(screen.getByLabelText(/reason/i), { target: { value: 'Checked Aadhaar' } });
    fireEvent.click(screen.getByRole('button', { name: /confirm|save/i }));
    await waitFor(() => expect(saved).toHaveBeenCalled());
    const put = calls.find((c) => c.method === 'PUT')!;
    expect(put.url).toContain('/api/admin/users/7/date-of-birth');
    expect(JSON.parse(put.body!)).toEqual({ dateOfBirth: '1991-06-15', reason: 'Checked Aadhaar' });
  });
});
