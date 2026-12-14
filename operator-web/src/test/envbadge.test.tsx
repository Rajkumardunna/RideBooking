import { render, screen } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { EnvBadge, resetEnvironmentCache } from '../ui/EnvBadge';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
const api = (fetchFn: typeof fetch) => new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
const answer = (env: string) => (async () => new Response(JSON.stringify({ environment: env }), { status: 200, headers: { 'Content-Type': 'application/json' } })) as unknown as typeof fetch;

describe('connection notice (no environment label for users)', () => {
  beforeEach(() => resetEnvironmentCache());
  it.each(['DEV', 'TESTING', 'PRODUCTION'])('shows nothing on a reachable %s server', async (env) => {
    const { container } = render(<EnvBadge api={api(answer(env))} />);
    await new Promise((r) => setTimeout(r, 20));
    expect(container.textContent).toBe('');
  });
  it('says clearly when the server cannot be reached', async () => {
    render(<EnvBadge api={api((async () => { throw new TypeError('Failed to fetch'); }) as unknown as typeof fetch)} />);
    expect(await screen.findByText('Server unreachable')).toBeInTheDocument();
  });
});
