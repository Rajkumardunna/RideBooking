import { fireEvent, render, screen } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { visibleNav } from '../nav';
import { LaunchPage } from '../pages/LaunchPage';
import { ToastProvider } from '../ui/components';

const status = {
  customerBooking: false, busCountBy: 'OPERATOR',
  driver: { enabled: true, slots: 999, taken: 9, left: 990, months: { BIKE: 7, AUTO: 5, CAB: 4 }, prices: { BIKE: 199, AUTO: 299, CAB: 399 }, counts: { registered: 120, pending: 34, rejected: 6 } },
  bus: { enabled: true, slots: 25, taken: 1, left: 24, months: { BUS: 3 }, prices: { BUS: 599 }, counts: { registered: 11, pending: 8, rejected: 2 } },
  latest: [{ id: 1, kind: 'BUS', subjectId: 5, name: 'AP39TA1234', operatorName: 'Nissy Travels', startAt: '2026-12-30T00:00:00Z', endAt: '2027-06-30T00:00:00Z' }],
};
const st = (key: string, value: string, valueType = 'STRING') => ({ key, value, valueType, category: 'LAUNCH' });
const settings = [st('customer.booking.enabled', 'false', 'BOOLEAN'), st('launch.driver.slots', '999', 'INT'),
  st('launch.page.title', 'English title'), st('launch.page.title.te', 'Telugu title'), st('launch.page.title.hi', '-')];

function setup() {
  const m = new Map<string, string>([['t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles: ['SUPER_ADMIN'] })]]);
  const storage: Storage = { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
  const calls: { url: string; method: string; body?: string }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    calls.push({ url: String(url), method: init?.method ?? 'GET', body: init?.body as string });
    const body = String(url).includes('launch-offer') ? status : String(url).includes('settings') ? settings : {};
    return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const api = new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn });
  render(<ToastProvider><AuthProvider api={api}><LaunchPage /></AuthProvider></ToastProvider>);
  return calls;
}

describe('Launch offer page', () => {
  it('only Super Admin sees it', () => {
    const labels = (r: string) => visibleNav([r]).flatMap((g) => g.items.map((i) => i.label));
    expect(labels('SUPER_ADMIN')).toContain('Launch offer');
    expect(labels('CITY_ADMIN')).not.toContain('Launch offer');
  });

  it('shows spots, who has the offer, and texts per language', async () => {
    setup();
    expect(await screen.findByText('990')).toBeInTheDocument();
    expect(screen.getByText('1 of 25')).toBeInTheDocument();
    expect(screen.getByText('Bike: 7')).toBeInTheDocument();
    expect(screen.getByText(/Bus: ₹\s?599/)).toBeInTheDocument();
    expect(screen.getByText('34')).toBeInTheDocument(); // in process
    expect(screen.getByText('AP39TA1234')).toBeInTheDocument();
    expect(await screen.findByText('English title')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Telugu' }));
    expect(screen.getByText('Telugu title')).toBeInTheDocument();
    expect(screen.getByText('999')).toBeInTheDocument(); // numbers stay
  });

  it('turns customer booking on with a reason', async () => {
    const calls = setup();
    fireEvent.click(await screen.findByRole('button', { name: 'Turn on customer booking' }));
    fireEvent.change(await screen.findByLabelText(/reason/i), { target: { value: 'Opening day' } });
    const buttons = screen.getAllByRole('button', { name: /Turn on customer booking|Confirm/ });
    fireEvent.click(buttons[buttons.length - 1]);
    await vi.waitFor(() => expect(calls.find((c) => c.method === 'PUT')).toMatchObject({ url: 'http://x/api/admin/settings/customer.booking.enabled' }));
    expect(calls.find((c) => c.method === 'PUT')!.body).toContain('"true"');
  });
});
