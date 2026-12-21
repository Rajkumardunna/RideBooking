import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { BusSearchForm, placeLabel, placeParam } from '../pages/SearchForms';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

const CITIES = [{ id: 1, name: 'Hyderabad', state: 'Telangana', latitude: 17.38, longitude: 78.48, busEnabled: true }];
const PLACES = [
  { cityId: 1, name: 'Hyderabad', state: 'Telangana', kind: 'CITY', busesRun: true },
  { name: 'Pothavaram', subDistrict: 'Nallajerla', district: 'East Godavari', state: 'Andhra Pradesh', kind: 'VILLAGE', busesRun: false },
];

function server(calls: string[]) {
  return (async (input: RequestInfo | URL) => {
    const url = String(input);
    calls.push(url);
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.endsWith('/api/public/cities')) return json(CITIES);
    if (url.includes('/api/public/bus/places')) {
      const q = new URL(url).searchParams.get('q')!.toLowerCase();
      return json(PLACES.filter((p) => p.name.toLowerCase().startsWith(q)));
    }
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING' });
    return json([]);
  }) as typeof fetch;
}

function Where() { const l = useLocation(); return <div data-testid="where">{l.pathname + l.search}</div>; }

function setup(path: string, ui: 'form' | 'app') {
  const calls: string[] = [];
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn: server(calls) });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}>
    {ui === 'form' ? <Routes><Route path="*" element={<><BusSearchForm /><Where /></>} /></Routes> : <AppRoutes />}
  </MemoryRouter></AuthProvider>);
  return calls;
}

describe('bus From / To: any place in India', () => {
  it('labels and links a village that has no buses by its name', () => {
    const v = PLACES[1] as Parameters<typeof placeLabel>[0];
    expect(placeLabel(v)).toBe('Pothavaram, Nallajerla, East Godavari, Andhra Pradesh');
    expect(placeParam('from', v)).toBe('fromPlace=Pothavaram%2C%20Nallajerla%2C%20East%20Godavari%2C%20Andhra%20Pradesh');
    expect(placeParam('to', PLACES[0] as Parameters<typeof placeLabel>[0])).toBe('to=1');
  });

  it('typing shows villages from the all-India list and the search opens with them', async () => {
    const calls = setup('/', 'form');
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('From'), 'pot');
    await user.click(await screen.findByRole('option', { name: /Pothavaram/ }));
    expect(screen.getByLabelText('From')).toHaveValue('Pothavaram, Nallajerla, East Godavari, Andhra Pradesh');
    await user.type(screen.getByLabelText('To'), 'hyd');
    const hyd = await screen.findByRole('option', { name: /Hyderabad/ });
    expect(hyd).toHaveTextContent('Buses');
    await user.click(hyd);
    await user.click(screen.getByRole('button', { name: /search buses/i }));
    await waitFor(() => expect(screen.getByTestId('where').textContent).toMatch(/^\/bus\/search\?fromPlace=Pothavaram.*&to=1&date=/));
    expect(calls.some((c) => c.includes('/api/public/bus/places?q=pot'))).toBe(true);
    expect(calls.some((c) => c.includes('q=p&') || c.endsWith('q=p'))).toBe(false); // nothing is searched for 1 letter
  });

  it('a route with a village that has no buses says No buses found without asking the server for trips', async () => {
    const calls = setup('/bus/search?fromPlace=Pothavaram%2C%20Nallajerla&to=1&date=2030-01-01&pax=1', 'app');
    expect(await screen.findByText('No buses found')).toBeInTheDocument();
    expect(screen.getByTestId('no-route')).toHaveTextContent('from Pothavaram to Hyderabad');
    expect(calls.some((c) => c.includes('/api/public/bus/search'))).toBe(false);
  });
});
