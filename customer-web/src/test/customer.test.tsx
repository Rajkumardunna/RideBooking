import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider, staffPortal } from '../lib/auth';
import { addDays, bookingTicketLink, ladiesViolations, MAX_SEATS, neighbourViolations, Seat, seatSelectable, seatTotal, ticketLink, toggleSeat, whatsappBookingUrl, whatsappTicketUrl } from '../lib/format';
import { safeNext } from '../pages/AuthPages';
import { project, unproject } from '../ui/TileMap';
import { bannerTarget, visibleBanners } from '../ui/BannerAds';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

const CITIES = [
  { id: 1, name: 'Hyderabad', latitude: 17.38, longitude: 78.48, busEnabled: true, friendlyRideEnabled: true, localRideEnabled: true },
  { id: 2, name: 'Vijayawada', latitude: 16.5, longitude: 80.6, busEnabled: true, friendlyRideEnabled: true, localRideEnabled: true },
];

/** Fake backend: records calls; public endpoints answer, protected ones need a token. */
function fakeServer(calls: { url: string; auth?: string }[]) {
  return (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const auth = (init?.headers as Record<string, string> | undefined)?.Authorization;
    calls.push({ url, auth });
    const json = (b: unknown, status = 200) => new Response(JSON.stringify(b), { status, headers: { 'Content-Type': 'application/json' } });
    if (url.endsWith('/api/public/cities')) return json(CITIES);
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING', paymentSandbox: true });
    if (url.includes('/api/public/bus/popular-routes')) return json([{ fromCityId: 1, fromCity: 'Hyderabad', toCityId: 2, toCity: 'Vijayawada' }]);
    if (url.includes('/api/public/bus/offers')) return json([]);
    if (url.includes('/api/public/banners')) return json([
      { id: 3, title: 'Sankranti bus sale', imageUrl: 'https://cdn.test/s.jpg', linkUrl: '/bus/search', service: 'BUS' },
      { id: 4, title: 'Cab ad', imageUrl: 'https://cdn.test/c.jpg', linkUrl: 'https://ads.test/cab', service: 'LOCAL_RIDE' },
    ]);
    if (url.includes('/api/public/bus/search')) return json([{ tripId: 7, operatorName: 'Test Travels', operatorRating: 4.2, ratingCount: 3, ac: true, seatType: 'SEATER', departureAt: '2030-01-01T01:30:00Z', arrivalAt: '2030-01-01T07:00:00Z', durationMinutes: 330, availableSeats: 20, totalSeats: 40, fromPrice: 650, status: 'SCHEDULED', delayMinutes: 0 }]);
    if (url.includes('/api/public/bus/alternative-dates')) return json([]);
    if (url.includes('/api/auth/login')) return json({ code: 'BAD_CREDENTIALS', message: 'Wrong mobile number or password' }, 401);
    if (!auth) return json({ code: 'UNAUTHORIZED', message: 'Login required' }, 401);
    return json([]);
  }) as typeof fetch;
}

function renderAt(path: string, calls: { url: string; auth?: string }[] = []) {
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn: fakeServer(calls) });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
  return { api, calls };
}

describe('customer website: guest access', () => {
  it('guests can open the home page and search buses without signing in', async () => {
    const { calls } = renderAt('/bus/search?from=1&to=2&date=2030-01-01&pax=1');
    expect(await screen.findByText('Test Travels')).toBeInTheDocument();
    const search = calls.find((c) => c.url.includes('/bus/search'))!;
    expect(search.url).toContain('/api/public/bus/search');
    expect(search.auth).toBeUndefined();
    expect(screen.getAllByText('Sign in').length).toBeGreaterThan(0);
  });

  it('protected pages send guests to sign in and remember where they were going', async () => {
    renderAt('/trips?tab=local');
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /continue as guest/i })).toBeInTheDocument();
  });

  it('login validates the phone and password before calling the server', async () => {
    const { calls } = renderAt('/login');
    await screen.findByRole('heading', { name: 'Sign in' });
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByText('Enter a valid 10-digit mobile number')).toBeInTheDocument();
    expect(screen.getByText('Use 8 to 72 characters')).toBeInTheDocument();
    expect(calls.some((c) => c.url.includes('/api/auth/login'))).toBe(false);
  });

  it('shows the server message when sign-in fails', async () => {
    renderAt('/login');
    await screen.findByRole('heading', { name: 'Sign in' });
    await userEvent.type(screen.getByLabelText('Mobile number'), '9000000020');
    await userEvent.type(screen.getByLabelText('Password'), 'wrongpass1');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Wrong mobile number or password'));
  });
});

describe('customer website: rules', () => {
  const seat = (n: string, extra: Partial<Seat> = {}): Seat => ({ seatNumber: n, deck: 'LOWER', row: 0, col: 0, seatType: 'SEATER', ladiesOnly: false, status: 'AVAILABLE', lockedByMe: false, price: 500, ...extra });

  it('seat selection: toggles, refuses booked seats, stops at the maximum', () => {
    expect(toggleSeat([], seat('A1')).next).toEqual(['A1']);
    expect(toggleSeat(['A1'], seat('A1')).next).toEqual([]);
    expect(toggleSeat([], seat('A2', { status: 'BOOKED' })).result).toBe('unavailable');
    const full = Array.from({ length: MAX_SEATS }, (_, i) => 'S' + i);
    expect(toggleSeat(full, seat('X')).result).toBe('limit');
    expect(seatTotal([seat('A1'), seat('A2', { price: 700 })], ['A1', 'A2'])).toBe(1200);
  });

  it('women-only seats need a female passenger', () => {
    expect(ladiesViolations({ L1: 'MALE', L2: 'FEMALE', A3: 'MALE' }, { L1: true, L2: true, A3: false })).toEqual(['L1']);
    // A lady sits next to a lady and a man next to a man when the next seat is another customer's
    expect(neighbourViolations({ L4: 'MALE', L6: 'FEMALE', L7: 'MALE', L9: 'FEMALE' }, { L4: 'FEMALE', L6: 'FEMALE', L7: 'MALE', L9: null })).toEqual(['L4']);
    expect(neighbourViolations({ L5: 'FEMALE' }, { L5: 'NONE' })).toEqual(['L5']);
  });

  it('sign-in only returns to pages on this site', () => {
    expect(safeNext('/trips')).toBe('/trips');
    expect(safeNext('https://evil.example')).toBe('/');
    expect(safeNext('//evil.example')).toBe('/');
    expect(safeNext(null)).toBe('/');
  });

  it('staff are pointed to their own portal', () => {
    expect(staffPortal(['CUSTOMER', 'CITY_ADMIN'])).toBe('Admin Portal');
    expect(staffPortal(['CUSTOMER', 'OPERATOR'])).toBe('Operator Portal');
    expect(staffPortal(['CUSTOMER', 'DRIVER'])).toBeNull();
  });

  it('dates and map maths', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    const p = project({ lat: 17.385, lng: 78.4867 }, 13);
    const back = unproject(p.x, p.y, 13);
    expect(back.lat).toBeCloseTo(17.385, 5);
    expect(back.lng).toBeCloseTo(78.4867, 5);
  });
});

describe('Indian time', () => {
  it('shows bus times and today in India, whatever the device time zone is', async () => {
    const { time, date, today, rating } = await import('../lib/format');
    expect(time('2030-01-01T01:30:00Z')).toMatch(/^0?7:00/);
    // 23:30 in India is still the same day there
    expect(date('2030-01-01T20:00:00Z')).toContain('2 Jan');
    expect(date('2030-01-01')).toContain('1 Jan');
    vi.useFakeTimers();
    try {
      vi.setSystemTime(new Date('2026-12-28T18:29:00Z'));
      expect(today()).toBe('2026-12-28');
      vi.setSystemTime(new Date('2026-12-28T18:31:00Z'));
      expect(today()).toBe('2026-12-29');
    } finally {
      vi.useRealTimers();
    }
    expect(rating(4.2, 3)).toBe('4.2 (3)');
    expect(rating(0, 0)).toBe('New');
  });
});

describe('own unpaid booking', () => {
  it('says so instead of "taken by someone else", and lets the customer cancel it', async () => {
    const posts: string[] = [];
    const seat7 = { seatNumber: 'A1', deck: 'LOWER', row: 0, col: 0, seatType: 'SEATER', position: 'WINDOW', ladiesOnly: false, status: 'LOCKED', lockedByMe: true, price: 650 };
    const storage = new MemStorage();
    const fetchFn = (async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const json = (b: unknown, status = 200) => new Response(JSON.stringify(b), { status, headers: { 'Content-Type': 'application/json' } });
      if (init?.method === 'POST') posts.push(url.replace('http://test', ''));
      if (url.includes('/api/auth/login')) return json({ accessToken: 'a', refreshToken: 'r', user: { id: 5, fullName: 'Nissy', phone: '9000000020', roles: ['CUSTOMER'] } });
      if (url.endsWith('/api/public/cities')) return json(CITIES);
      if (url.includes('/seats')) return json([seat7]);
      if (url.endsWith('/lock')) return json({ code: 'UNPAID_BOOKING_EXISTS', message: 'You already have an unpaid booking for seat A1.', details: { bookingId: '41' } }, 409);
      if (url.endsWith('/api/public/bus/trips/7')) return json({ card: { tripId: 7, operatorName: 'Test Travels', ac: true, seatType: 'SEATER', departureAt: '2030-01-01T01:30:00Z', arrivalAt: '2030-01-01T07:00:00Z', durationMinutes: 330 }, boardingPoints: [], droppingPoints: [], cancellationPolicy: [] });
      if (url.includes('/api/me') || url.includes('/api/users/me')) return json({ id: 5, fullName: 'Nissy', phone: '9000000020', roles: ['CUSTOMER'] });
      return json({});
    }) as typeof fetch;
    const api = new ApiClient({ base: 'http://test', storageKey: 't', storage, fetchFn });
    await api.login('9000000020', 'x');
    render(<AuthProvider api={api}><MemoryRouter initialEntries={['/bus/trip/7?pax=1']}><AppRoutes /></MemoryRouter></AuthProvider>);
    await userEvent.click(await screen.findByRole('button', { name: 'Continue' }));
    expect(await screen.findByRole('dialog', { name: 'You have an unpaid booking' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Pay now' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Cancel that booking' }));
    await waitFor(() => expect(posts).toContain('/api/bus/bookings/41/release'));
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'You have an unpaid booking' })).toBeNull());
  });
});

describe('LocalRide vehicle notes', () => {
  it('shows closed vehicles with their hours, open ones with drivers nearby', async () => {
    const { optionNote, isOpen } = await import('../pages/LocalRidePages');
    const fare = { total: 100 } as never;
    expect(isOpen({})).toBe(true);
    expect(optionNote({ vehicleType: 'CAB', fare, availableDrivers: 0, open: false, serviceHours: '06:00-23:00' })).toBe('Not running now · 06:00 to 23:00');
    expect(optionNote({ vehicleType: 'BIKE', fare, availableDrivers: 2, pickupEtaMinutes: 4, open: true })).toBe('2 nearby · 4 min away');
    expect(optionNote({ vehicleType: 'AUTO', fare, availableDrivers: 0 })).toBe('No drivers nearby now');
  });
});

describe('ticket links', () => {
  it('uses the server QR link or this site, and builds a WhatsApp message', () => {
    expect(ticketLink('https://rb.example/t/abc', 'abc', 'https://site')).toBe('https://rb.example/t/abc');
    expect(ticketLink('RBT:abc', 'abc', 'https://site/')).toBe('https://site/t/abc');
    const wa = whatsappTicketUrl({ from: 'Hyderabad', to: 'Vijayawada', when: 'Mon 9 PM', seat: 'L5', ticketNo: 'TKT1', link: 'https://site/t/abc', pdf: 'https://api/x.pdf' });
    expect(wa.startsWith('https://wa.me/?text=')).toBe(true);
    expect(decodeURIComponent(wa.split('text=')[1])).toContain('seat L5');
  });
  it('booking link and WhatsApp message carry all seats with one link', () => {
    expect(bookingTicketLink('https://rb.example/b/xyz', 'xyz', 'https://site')).toBe('https://rb.example/b/xyz');
    expect(bookingTicketLink('RBB:xyz', 'xyz', 'https://site/')).toBe('https://site/b/xyz');
    const wa = whatsappBookingUrl({ from: 'Hyderabad', to: 'Vijayawada', when: 'Mon 9 PM', seats: ['L5', 'L6', 'L7'], bookingRef: 'BTB1', link: 'https://site/b/xyz', pdf: 'https://api/all.pdf' });
    const text = decodeURIComponent(wa.split('text=')[1]);
    expect(text).toContain('3 seats');
    expect(text).toContain('seats L5, L6, L7');
    expect(text).toContain('https://site/b/xyz');
  });
  it('a seat between a lady and a man cannot be picked', () => {
    const s = { seatNumber: 'L5', deck: 'LOWER', row: 1, col: 1, seatType: 'SLEEPER', ladiesOnly: false, status: 'AVAILABLE', lockedByMe: false, price: 500 } as Seat;
    expect(seatSelectable(s)).toBe(true);
    expect(seatSelectable({ ...s, genderOnly: 'NONE' })).toBe(false);
  });
});

describe('home banner ads', () => {
  it('home shows the live banners with an Ad label, linking inside the site', async () => {
    renderAt('/');
    const img = await screen.findByAltText('Sankranti bus sale');
    expect(img.closest('a')?.getAttribute('href')).toBe('/bus/search');
    expect(screen.getAllByText('Ad').length).toBeGreaterThan(0);
    const cab = await screen.findByAltText('Cab ad');
    expect(cab.closest('a')?.getAttribute('rel')).toContain('noopener');
  });
  it('hides banners of services that are off and refuses unsafe links', () => {
    const list = [{ id: 1, title: 'a', imageUrl: 'https://x/a.jpg', service: 'LOCAL_RIDE' }, { id: 2, title: 'b', imageUrl: 'https://x/b.jpg', service: 'ALL' }];
    expect(visibleBanners(list, { bus: true, carpool: true, local: false }).map((b) => b.id)).toEqual([2]);
    expect(bannerTarget('javascript:alert(1)')).toEqual({});
    expect(bannerTarget('//evil.test/x')).toEqual({});
    expect(bannerTarget('/ride')).toEqual({ internal: '/ride' });
    expect(bannerTarget('https://ads.test/x')).toEqual({ external: 'https://ads.test/x' });
  });
});
