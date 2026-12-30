import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { launchText, rememberedLaunch } from '../lib/launch';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

const launch = {
  title: { en: 'Drive or run your bus' }, text: { en: 'Drivers and bus operators first.' },
  driver: { open: true, left: 990, offer: { en: 'First 999 drivers: 9 months free', te: 'TE offer' }, spotsLeft: { en: '990 spots left' }, text: { en: 'Bring your licence.' },
    price: { en: 'Monthly price: Bike ₹199' }, counts: { en: '12 registered · 5 in process · 2 rejected' } },
  bus: { open: false, text: { en: 'Register your travels.' } },
};

function renderAt(path: string, customerBooking: boolean | undefined) {
  const fetchFn = (async (input: RequestInfo | URL) => {
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    return String(input).includes('/api/public/app-config')
      ? json({ environment: 'TESTING', customerBooking, launch, portals: { operator: 'https://op.example' } }) : json([]);
  }) as typeof fetch;
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
  return render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
}

describe('customer booking switch (Admin > Launch offer)', () => {
  beforeEach(() => localStorage.clear());

  it('off: home shows only the two sign-ups, with the offer and spots left', async () => {
    renderAt('/', false);
    expect(await screen.findByRole('heading', { name: 'Driver sign-up' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Bus operator sign-up' })).toBeInTheDocument();
    expect(screen.getByText('First 999 drivers: 9 months free')).toBeInTheDocument();
    expect(screen.getByText('990 spots left')).toBeInTheDocument();
    expect(screen.getByText('Monthly price: Bike ₹199')).toBeInTheDocument();
    expect(screen.getByText('12 registered · 5 in process · 2 rejected')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign up as bus operator' })).toHaveAttribute('href', 'https://op.example/?signup=1');
    for (const t of ['BookTheBus', 'FriendlyRide', 'LocalRide', 'Create account', 'My trips']) expect(screen.queryByText(t)).not.toBeInTheDocument();
    expect(rememberedLaunch().customerBooking).toBe(false);
  });

  it.each(['/bus/search', '/carpool', '/ride', '/bus/trip/1', '/register'])('off: %s goes to the sign-up page', async (path) => {
    renderAt(path, false);
    expect(await screen.findByRole('heading', { name: 'Driver sign-up' })).toBeInTheDocument();
  });

  it('off: sign-in stays, without guest browsing or customer sign-up', async () => {
    renderAt('/login', false);
    expect(await screen.findByRole('link', { name: 'Driver or bus operator sign-up' })).toBeInTheDocument();
    expect(screen.queryByText('Continue as guest')).not.toBeInTheDocument();
  });

  it.each([true, undefined])('on (%s): the normal booking site', async (on) => {
    localStorage.setItem('rb.web.launch', JSON.stringify({ customerBooking: false }));
    renderAt('/', on);
    expect((await screen.findAllByText('BookTheBus')).length).toBeGreaterThan(0);
    await waitFor(() => expect(rememberedLaunch()).toEqual({}));
    expect(screen.queryByRole('heading', { name: 'Driver sign-up' })).not.toBeInTheDocument();
  });

  it('a missing language shows English', () => {
    expect(launchText({ en: 'A', te: 'B' }, 'te')).toBe('B');
    expect(launchText({ en: 'A' }, 'hi')).toBe('A');
  });
});
