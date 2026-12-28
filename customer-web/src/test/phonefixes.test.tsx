import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';

function open(path: string, answers: Record<string, unknown>) {
  const calls: string[] = [];
  const fetchFn = (async (input: RequestInfo | URL) => {
    const url = String(input);
    calls.push(url);
    const hit = Object.keys(answers).find((k) => url.includes(k));
    return new Response(JSON.stringify(hit ? answers[hit] : []), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as typeof fetch;
  const m = new Map<string, string>([['t.access', 'a'], ['t.refresh', 'r'], ['t.user', JSON.stringify({ id: 5, phone: '9000000020', fullName: 'Nissy', roles: ['CUSTOMER'] })]]);
  const storage: Storage = { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage, fetchFn });
  const view = render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
  return { calls, ...view };
}

const ride = { ride: { id: 9, rideRef: 'LR9', status: 'COMPLETED', vehicleType: 'BIKE', estFare: 117, finalFare: 93, paymentMethod: 'CASH', paymentStatus: 'PAID',
  pickupLat: 17.49, pickupLng: 78.4, dropLat: 17.5, dropLng: 78.42, requestedAt: '2026-12-28T10:00:00Z' } };

describe('fixes from the phone test', () => {
  it('a finished bus trip shows Completed, a coming one Confirmed', async () => {
    const trip = { tripId: 1, fromCity: 'Pothavaram', toCity: 'Hyderabad', departureAt: '2026-12-22T15:30:00Z', arrivalAt: '2026-12-22T21:30:00Z', operatorName: 'Nissy Travels', tripStatus: 'ARRIVED', delayMinutes: 0 };
    const b = { id: 1, bookingRef: 'BT1', status: 'CONFIRMED', trip, passengers: [], totalAmount: 600 };
    open('/trips?tab=bus', { '/api/bus/bookings': [{ ...b, displayStatus: 'COMPLETED' }, { ...b, id: 2, bookingRef: 'BT2', displayStatus: 'CONFIRMED' }] });
    await userEvent.click(await screen.findByRole('button', { name: /^all$/i }));
    expect(await screen.findByText('completed')).toBeInTheDocument();
    expect(screen.getAllByText('confirmed')).toHaveLength(1);
  });

  it('the ride map draws the road when the server knows it', async () => {
    const { container, calls } = open('/trips/local/9', { '/places/route': { points: [[17.49, 78.4], [17.5, 78.41], [17.5, 78.42]] }, '/api/localride/rides/9': ride });
    await waitFor(() => expect(container.querySelector('.map-line polyline:not(.straight)')).not.toBeNull());
    expect(container.querySelector('.map-line polyline')!.getAttribute('points')!.split(' ')).toHaveLength(3);
    expect(calls.filter((u) => u.includes('/places/route'))).toHaveLength(1);
    expect(screen.getByText('Fix the map')).toBeInTheDocument();
  });

  it('without a road line it stays a dashed straight line', async () => {
    const { container } = open('/trips/local/9', { '/places/route': { points: [] }, '/api/localride/rides/9': ride });
    await waitFor(() => expect(container.querySelector('.map-line polyline.straight')).not.toBeNull());
    expect(container.querySelector('.map-line polyline')!.getAttribute('points')!.split(' ')).toHaveLength(2);
  });

  it('bus facilities use the Super Admin names, never the code', async () => {
    const card = { tripId: 1, operatorName: 'Nissy Travels', operatorRating: 0, ratingCount: 0, ac: true, seatType: 'SLEEPER', amenities: ['READING_LIGHT', 'WIFI', 'WATER'],
      departureAt: '2027-01-05T15:30:00Z', arrivalAt: '2027-01-05T21:30:00Z', durationMinutes: 360, availableSeats: 20, totalSeats: 30, fromPrice: 600, status: 'SCHEDULED', delayMinutes: 0 };
    open('/bus/search?from=1&to=2&date=2027-01-05', {
      '/api/public/app-config': { amenityLabels: { READING_LIGHT: 'Night lamp', WIFI: 'Wi-Fi' } },
      '/api/bus/search': [card], '/api/public/cities': [{ id: 1, name: 'Pothavaram', busEnabled: true }, { id: 2, name: 'Hyderabad', busEnabled: true }] });
    expect(await screen.findByText('Night lamp · Wi-Fi · Water')).toBeInTheDocument();
  });
});
