import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { BoardingPage, CHOOSE_SEATS_KEY } from '../pages/PassengerPages';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
const seat = (n: string, name: string, result: string) => ({ seatNumber: n, passengerName: name, age: 30, gender: 'MALE', result, message: result === 'READY' ? 'Can board' : 'Boarded' });

function setup() {
  const sent: Record<string, unknown>[] = [];
  const s = memStorage();
  s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000010', fullName: 'Staff', roles: ['OPERATOR'] }));
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const u = String(url);
    if (u.includes('/api/operator/boarding/scan')) {
      const b = JSON.parse(String(init?.body ?? '{}'));
      sent.push(b);
      const body = b.preview
        ? { result: 'PREVIEW', message: '2 seats can board. Choose who is boarding now.', bookingRef: 'BT1', seats: [seat('U5', 'Arjun', 'READY'), seat('U6', 'Meena', 'READY')] }
        : { result: 'BOARDED', message: 'Boarded 1 seat: U5 (1 not boarded now)', bookingRef: 'BT1', seatNumber: 'U5', seats: [seat('U5', 'Arjun', 'BOARDED'), { ...seat('U6', 'Meena', 'NOT_SELECTED'), message: 'Not boarded now' }] };
      return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }
    return new Response('[]', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  render(<AuthProvider api={new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn })}><BoardingPage /></AuthProvider>);
  return sent;
}

describe('boarding scan: choose seats of a booking QR', () => {
  beforeEach(() => localStorage.removeItem(CHOOSE_SEATS_KEY));

  it('default: one scan boards all (no preview asked)', async () => {
    const sent = setup();
    await userEvent.type(screen.getByLabelText('Ticket QR code'), 'RBB:abc{enter}');
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0].preview).toBeUndefined();
    expect(sent[0].seats).toBeUndefined();
  });

  it('with the option on, staff ticks seats and only those board', async () => {
    const sent = setup();
    await userEvent.click(screen.getByLabelText('Booking QR: let me choose which seats board now'));
    expect(localStorage.getItem(CHOOSE_SEATS_KEY)).toBe('1');
    await userEvent.type(screen.getByLabelText('Ticket QR code'), 'RBB:abc{enter}');
    expect(await screen.findByText(/Choose seats/)).toBeInTheDocument();
    expect(sent[0].preview).toBe(true);
    // both ticked by default; untick Meena
    await userEvent.click(screen.getByLabelText(/Seat U6 – Meena/));
    await userEvent.click(screen.getByRole('button', { name: 'Board 1 selected' }));
    await waitFor(() => expect(sent).toHaveLength(2));
    expect(sent[1].seats).toEqual(['U5']);
    expect(await screen.findByText(/BOARDED – Boarded 1 seat/)).toBeInTheDocument();
  });
});
