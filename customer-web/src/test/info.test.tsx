import { cleanup, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { companyFrom, tierRows } from '../lib/company';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

function renderAt(path: string, appConfig: Record<string, unknown> = {}, tiers: unknown = [{ hoursBeforeMin: 72, refundPercent: 95 }, { hoursBeforeMin: 0, refundPercent: 10 }]) {
  const fetchFn = (async (input: RequestInfo | URL) => {
    const url = String(input);
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING', ...appConfig });
    if (url.includes('/api/public/bus/cancellation-rules')) return json(tiers);
    return json([]);
  }) as typeof fetch;
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
}

describe('company and policy pages', () => {
  it('refund tiers read as plain time ranges', () => {
    expect(tierRows([{ hoursBeforeMin: 0, refundPercent: 0 }, { hoursBeforeMin: 48, refundPercent: 90 }, { hoursBeforeMin: 24, refundPercent: 75 }]).map((r) => r.label))
      .toEqual(['48 hours or more', '24 to 48 hours', 'Less than 24 hours']);
  });

  it('business details missing in Admin show as marked placeholders, never invented', () => {
    const c = companyFrom({ supportPhone: '+91 90000 00000', company: { legalName: '  ' } });
    expect(c.legalName.missing).toBe(true);
    expect(c.phone).toEqual({ value: '+91 90000 00000', missing: false });
    expect(c.refundDays).toBe('5-7');
  });

  it('refund policy shows the server tiers and the operator-cancel promise', async () => {
    renderAt('/refund-policy', { company: { refundDays: '3-5' } });
    expect(await screen.findByText('72 hours or more')).toBeInTheDocument();
    expect(screen.getByText('95%')).toBeInTheDocument();
    expect(screen.getByText('Less than 72 hours')).toBeInTheDocument();
    expect(screen.getByText(/100% refund/)).toBeInTheDocument();
    expect(await screen.findByText('3-5 working days')).toBeInTheDocument();
  });

  it('contact page shows set details and placeholders for the rest', async () => {
    renderAt('/contact', { company: { legalName: 'Test Travels Pvt Ltd', email: 'help@example.com' } });
    expect((await screen.findAllByText('Test Travels Pvt Ltd')).length).toBeGreaterThan(0);
    expect(screen.getAllByRole('link', { name: 'help@example.com' })[0]).toHaveAttribute('href', 'mailto:help@example.com');
    expect(screen.getByText('Registered business address (to be added)').tagName).toBe('MARK');
  });

  it('footer shows the developer line from Admin, and nothing when it is off', async () => {
    renderAt('/about', { developerCredit: 'Made by Nissy, Pothavaram' });
    expect(within(await screen.findByRole('contentinfo')).getByText('Made by Nissy, Pothavaram')).toBeInTheDocument();
    cleanup();
    renderAt('/about', { developerCredit: '', company: { legalName: 'Test Travels Pvt Ltd' } });
    const foot = await screen.findByRole('contentinfo');
    await within(foot).findByText(/Test Travels Pvt Ltd/);
    expect(foot.querySelectorAll('.foot-bottom span')).toHaveLength(1);
  });

  it('footer links every company and policy page', async () => {
    renderAt('/');
    const foot = await screen.findByRole('contentinfo');
    for (const name of ['About us', 'Contact us', 'FAQ', 'Terms & Conditions', 'Privacy Policy', 'Cancellation & Refund Policy', 'Service Delivery Policy']) {
      expect(within(foot).getByRole('link', { name })).toBeInTheDocument();
    }
  });

  it('home page has refund promise, live tracking, download QR and FAQ', async () => {
    renderAt('/');
    expect(await screen.findByRole('heading', { name: 'Our refund promise' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Track your bus live' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'QR code to download the RideBooking app' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Bus booking' })).toHaveAttribute('aria-selected', 'true');
  });
});
