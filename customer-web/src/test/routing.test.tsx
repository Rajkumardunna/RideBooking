import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { CUSTOMER_STATIC_ROUTES } from '../staticRoutes';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
const fetchFn = (async () => new Response(JSON.stringify({}), { status: 200, headers: { 'Content-Type': 'application/json' } })) as unknown as typeof fetch;

describe('direct links and refresh (static entry pages)', () => {
  it.each(CUSTOMER_STATIC_ROUTES)('%s is a real page, not "Page not found"', async (path) => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
    render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
    await new Promise((r) => setTimeout(r, 10));
    expect(screen.queryByText('Page not found')).toBeNull();
  });
  it('an unknown address still shows "Page not found"', async () => {
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
    render(<AuthProvider api={api}><MemoryRouter initialEntries={['/no-such-page']}><AppRoutes /></MemoryRouter></AuthProvider>);
    expect(await screen.findByText('Page not found')).toBeInTheDocument();
  });
});
