import { render, screen } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { BusFeeReport } from '../pages/BusPages';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

describe('bus convenience fee & GST report', () => {
  it('shows fee, GST, refunds and what RideBooking keeps', async () => {
    const s = memStorage();
    s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles: ['SUPER_ADMIN'] }));
    const urls: string[] = [];
    const fetchFn = (async (url: string) => {
      urls.push(String(url));
      return new Response(JSON.stringify({ from: '2026-12-01', to: '2026-12-21', bookings: 3, feeCollected: 90, gstCollected: 16.2, feeRefunded: 15,
        gstRefunded: 2.7, netFee: 75, netGst: 13.5,
        ticketGstCollected: 50, ticketGstRefunded: 10, netTicketGst: 40, netCgst: 26.75, netSgst: 26.75, netIgst: 0, netUnsplitGst: 0 }), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn });
    render(<ToastProvider><AuthProvider api={api}><BusFeeReport /></AuthProvider></ToastProvider>);
    expect(await screen.findByText('Bookings with a fee')).toBeInTheDocument();
    expect(screen.getByText('GST on the fee')).toBeInTheDocument();
    expect(screen.getByText('CGST to pay')).toBeInTheDocument();
    expect(screen.getAllByText('₹26.75')).toHaveLength(2);
    expect(screen.getByText('₹128.50')).toBeInTheDocument();
    expect(screen.queryByText('GST not split')).toBeNull();
    expect(screen.getByText(/Settings → BUS_FEES/)).toBeInTheDocument();
    expect(urls.some((u) => u.includes('/api/admin/bus/fee-report?from='))).toBe(true);
  });
});
