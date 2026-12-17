import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { BookingTicketPage, ChatbotPanel, DevicesSection, NotificationsPage, RateRideButton, SharedTripPage, ShareTripButton } from '../pages/MorePages';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

function setup(respond: (url: string, method: string) => unknown) {
  const calls: { url: string; method: string; body?: string }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET';
    if (!url.includes('/app-config')) calls.push({ url, method, body: init?.body as string | undefined });
    return new Response(JSON.stringify(respond(url, method) ?? {}), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  return { api: new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn }), calls };
}
const body = (c?: { body?: string }) => JSON.parse(c!.body!);

describe('customer website parity', () => {
  it('notifications: unread items can be marked read', async () => {
    const { api, calls } = setup((url) => (url.endsWith('/api/notifications')
      ? { content: [{ id: 3, title: 'Ride booked', body: 'Your auto is on the way', createdAt: '2026-12-14T10:00:00Z', readAt: null }], number: 0, totalPages: 1, totalElements: 1 }
      : { id: 3 }));
    render(<AuthProvider api={api}><MemoryRouter><NotificationsPage /></MemoryRouter></AuthProvider>);
    await userEvent.click(await screen.findByRole('button', { name: 'Unread: Ride booked' }));
    await waitFor(() => expect(calls.some((c) => c.method === 'POST' && c.url.endsWith('/api/notifications/3/read'))).toBe(true));
  });

  it('devices: other devices can be logged out, this one cannot', async () => {
    const { api, calls } = setup((url, m) => (url.endsWith('/api/me/sessions') && m === 'GET' ? [
      { id: 'a', deviceName: 'Chrome', ipAddress: '1.2.3.4', active: true, current: true },
      { id: 'b', deviceName: 'Pixel', ipAddress: '5.6.7.8', active: true, current: false },
      { id: 'c', deviceName: 'Old phone', active: false, current: false }] : { ok: true }));
    render(<AuthProvider api={api}><MemoryRouter><DevicesSection /></MemoryRouter></AuthProvider>);
    expect(await screen.findByText('Pixel', { exact: false })).toBeInTheDocument();
    expect(screen.queryByText('Old phone', { exact: false })).toBeNull();
    const buttons = screen.getAllByRole('button', { name: 'Log out' });
    expect(buttons).toHaveLength(1);
    await userEvent.click(buttons[0]);
    await waitFor(() => expect(calls.some((c) => c.method === 'DELETE' && c.url.endsWith('/api/me/sessions/b'))).toBe(true));
  });

  it('share trip: uses the server link and validates the phone', async () => {
    const { api, calls } = setup(() => ({ token: 'tok', expiresAt: '2026-12-14T18:00:00Z', shareUrl: 'https://dev.example.test/share/tok' }));
    render(<AuthProvider api={api}><MemoryRouter><ShareTripButton rideType="LOCAL" rideId={7} /></MemoryRouter></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: /Share trip/ }));
    await userEvent.type(screen.getByLabelText(/Send by SMS to/), '12345');
    await userEvent.click(screen.getByRole('button', { name: 'Create link' }));
    expect(await screen.findByText(/valid 10-digit/)).toBeInTheDocument();
    expect(calls).toHaveLength(0);
    await userEvent.clear(screen.getByLabelText(/Send by SMS to/));
    await userEvent.click(screen.getByRole('button', { name: 'Create link' }));
    expect(await screen.findByDisplayValue('https://dev.example.test/share/tok')).toBeInTheDocument();
    expect(body(calls[0])).toEqual({ rideType: 'LOCAL', rideId: 7 });
  });

  it('rating: sends the chosen stars', async () => {
    const { api, calls } = setup(() => ({ id: 1 }));
    render(<AuthProvider api={api}><MemoryRouter><RateRideButton rideType="LOCAL" rideId={4} who="driver" /></MemoryRouter></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: /Rate driver/ }));
    await userEvent.click(screen.getByRole('radio', { name: '4 stars' }));
    await userEvent.click(screen.getByRole('button', { name: 'Send rating' }));
    await waitFor(() => expect(calls).toHaveLength(1));
    expect(body(calls[0])).toEqual({ rideType: 'LOCAL', rideId: 4, rating: 4 });
  });

  it('chatbot: offers a ticket with the suggested topic', async () => {
    const { api } = setup(() => ({ matched: false, answer: 'I could not find that.', offerTicket: true, suggestedCategory: 'REFUND', topics: [] }));
    const onTicket = vi.fn();
    render(<AuthProvider api={api}><MemoryRouter><ChatbotPanel onTicket={onTicket} /></MemoryRouter></AuthProvider>);
    await userEvent.type(screen.getByLabelText('Your question'), 'where is my money');
    await userEvent.click(screen.getByRole('button', { name: 'Ask' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Open a support ticket' }));
    expect(onTicket).toHaveBeenCalledWith('REFUND');
  });

  it('shared trip page loads without signing in', async () => {
    const { api, calls } = setup(() => ({ rideType: 'LOCAL', rideRef: 'LR123', status: 'STARTED', driver: { firstName: 'Ravi', vehicle: 'AUTO TS09 yellow' }, linkExpiresAt: '2026-12-14T18:00:00Z' }));
    render(<AuthProvider api={api}><MemoryRouter initialEntries={['/share/abc']}><Routes><Route path="/share/:token" element={<SharedTripPage />} /></Routes></MemoryRouter></AuthProvider>);
    expect(await screen.findByText(/Driver Ravi/)).toBeInTheDocument();
    expect(calls.some((c) => c.url.endsWith('/api/public/share/abc'))).toBe(true);
  });

  it('booking ticket page lists every seat with one QR and one PDF', async () => {
    const t = (seat: string, name: string, valid = true) => ({ bookingRef: 'BTB1', ticketNo: 'TKT' + seat, status: valid ? 'CONFIRMED' : 'CANCELLED', valid, passengerName: name,
      age: 30, gender: 'MALE', seatNumber: seat, fare: 500, fromCity: 'Hyderabad', toCity: 'Vijayawada', departureAt: '2026-12-20T15:30:00Z', arrivalAt: '2026-12-20T21:30:00Z',
      operatorName: 'Raj Travels', ac: true, tripStatus: 'SCHEDULED', delayMinutes: 0 });
    const { api, calls } = setup(() => ({ bookingRef: 'BTB1', status: 'CONFIRMED', valid: true, validSeats: 2, boardedSeats: 0, fromCity: 'Hyderabad', toCity: 'Vijayawada',
      departureAt: '2026-12-20T15:30:00Z', arrivalAt: '2026-12-20T21:30:00Z', operatorName: 'Raj Travels', ac: true, tripStatus: 'SCHEDULED', delayMinutes: 0,
      tickets: [t('L5', 'Arjun'), t('L6', 'Meena'), t('L7', 'Kiran', false)] }));
    render(<AuthProvider api={api}><MemoryRouter initialEntries={['/b/xyz']}><Routes><Route path="/b/:token" element={<BookingTicketPage />} /></Routes></MemoryRouter></AuthProvider>);
    expect(await screen.findByText('Meena')).toBeInTheDocument();
    expect(screen.getByText('Kiran')).toBeInTheDocument();
    expect(screen.getAllByRole('img', { name: /QR code for all seats/ })).toHaveLength(1);
    expect(screen.getByRole('link', { name: 'Download PDF (all seats)' })).toHaveAttribute('href', expect.stringContaining('/api/public/booking-tickets/xyz/tickets.pdf'));
    const wa = decodeURIComponent(screen.getByRole('link', { name: 'Share on WhatsApp' }).getAttribute('href')!.split('text=')[1]);
    expect(wa).toContain('seats L5, L6');
    expect(calls.some((c) => c.url.endsWith('/api/public/booking-tickets/xyz'))).toBe(true);
  });
});
