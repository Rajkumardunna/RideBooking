import { render, screen, waitFor } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { useNewSosWatch } from '../pages/SupportPages';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

function Probe({ onNew }: { onNew: () => void }) {
  const fresh = useNewSosWatch(onNew, 30);
  return <div data-testid="fresh">{fresh}</div>;
}

describe('SOS page auto-refresh (gap C7)', () => {
  it('notices a new open SOS without a manual refresh', async () => {
    let open = 1;
    const fetchFn = (async () => new Response(JSON.stringify({ totalElements: open, content: [] }),
      { status: 200, headers: { 'Content-Type': 'application/json' } })) as unknown as typeof fetch;
    const storage = memStorage();
    storage.setItem('t.access', 'a');
    storage.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000003', fullName: 'Support', roles: ['SUPPORT_ADMIN'] }));
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn });
    const onNew = vi.fn();
    render(<AuthProvider api={api}><Probe onNew={onNew} /></AuthProvider>);
    await new Promise((r) => setTimeout(r, 80));
    expect(onNew).not.toHaveBeenCalled();
    open = 3;
    await waitFor(() => expect(screen.getByTestId('fresh').textContent).toBe('2'));
    expect(onNew).toHaveBeenCalled();
  });
});
