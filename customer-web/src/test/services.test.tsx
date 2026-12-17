import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { ALL_SERVICES, City, servicesOf } from '../lib/data';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

const city = (id: number, f: Partial<City>): City => ({ id, name: 'C' + id, latitude: 17, longitude: 78, busEnabled: true, friendlyRideEnabled: true, localRideEnabled: true, ...f });

// Admin > Cities: only BookTheBus is on (LocalRide and FriendlyRide off in every city).
const BUS_ONLY = [city(1, { friendlyRideEnabled: false, localRideEnabled: false }), city(2, { friendlyRideEnabled: false, localRideEnabled: false })];

function renderAt(path: string) {
  const fetchFn = (async (input: RequestInfo | URL) => {
    const url = String(input);
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.endsWith('/api/public/cities')) return json(BUS_ONLY);
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING' });
    return json([]);
  }) as typeof fetch;
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
}

describe('services turned off in Admin > Cities', () => {
  it('a service shows while at least one active city has it on', () => {
    expect(servicesOf([])).toEqual(ALL_SERVICES);
    expect(servicesOf(BUS_ONLY)).toEqual({ bus: true, carpool: false, local: false });
    expect(servicesOf([...BUS_ONLY, city(3, { localRideEnabled: true })])).toEqual({ bus: true, carpool: true, local: true });
    expect(servicesOf([city(4, { localRideEnabled: undefined })]).local).toBe(true);
  });

  it('home page and menu hide LocalRide and FriendlyRide when no city has them on', async () => {
    renderAt('/');
    expect((await screen.findAllByText('BookTheBus')).length).toBeGreaterThan(0);
    await screen.findByText('Book intercity buses.', { exact: false });
    expect(screen.queryByText('LocalRide')).not.toBeInTheDocument();
    expect(screen.queryByText('FriendlyRide')).not.toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /LocalRide/ })).not.toBeInTheDocument();
  });
});
