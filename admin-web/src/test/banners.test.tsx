import { render, screen, within } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { visibleNav } from '../nav';
import { BannersPage, bannerPayload, bannerState, Banner } from '../pages/BannersPage';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

const base: Banner = { id: 1, title: 'Diwali sale', imageUrl: 'https://cdn.x/d.jpg', service: 'ALL', sortOrder: 0,
  validFrom: '2026-12-01T00:00:00Z', validTo: '2026-12-31T00:00:00Z', active: true, clickCount: 4, cityId: 7, advertiser: 'Raj Travels' };

describe('banner ads', () => {
  it('only Super Admin sees Banner Ads', () => {
    const labels = (roles: string[]) => visibleNav(roles).flatMap((g) => g.items.map((i) => i.label));
    expect(labels(['SUPER_ADMIN'])).toContain('Banner Ads');
    expect(labels(['CITY_ADMIN'])).not.toContain('Banner Ads');
    expect(labels(['SUPPORT_ADMIN'])).not.toContain('Banner Ads');
  });

  it('status follows active flag and dates', () => {
    const now = new Date('2026-12-17T10:00:00Z');
    expect(bannerState(base, now)).toBe('Live');
    expect(bannerState({ ...base, active: false }, now)).toBe('Off');
    expect(bannerState({ ...base, validFrom: '2026-12-20T00:00:00Z' }, now)).toBe('Scheduled');
    expect(bannerState({ ...base, validTo: '2026-12-10T00:00:00Z' }, now)).toBe('Ended');
  });

  it('payload: empty city = all cities, cleared link is sent as empty', () => {
    const p = bannerPayload({ title: 'x', cityId: null, linkUrl: null, sortOrder: null, service: 'BUS' }, 'new ad');
    expect(p.cityId).toBeNull();
    expect(p.linkUrl).toBe('');
    expect(p.sortOrder).toBe(0);
    expect(bannerPayload({ cityId: '7' }, 'r').cityId).toBe(7);
  });

  it('lists banners with city name and taps', async () => {
    const s = memStorage();
    s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles: ['SUPER_ADMIN'] }));
    const fetchFn = (async (url: string) => {
      const u = String(url);
      const body = u.includes('/api/admin/banners') ? [base] : u.includes('/api/admin/cities') ? [{ id: 7, name: 'Hyderabad' }] : {};
      return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn });
    render(<ToastProvider><AuthProvider api={api}><BannersPage /></AuthProvider></ToastProvider>);
    const table = await screen.findByRole('table', { name: 'Banner ads' });
    expect(await within(table).findByText('Diwali sale')).toBeInTheDocument();
    expect(await within(table).findByText(/Hyderabad · All services/)).toBeInTheDocument();
    expect(within(table).getByText('0 / 4')).toBeInTheDocument();
  });
});
