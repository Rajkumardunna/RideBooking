import { render, screen } from '@testing-library/react';
import { checkOffer, checkOverride } from '../pages/BusPages';
import { checkDecision } from '../pages/DriverPages';
import { checkPeakHours, hoursText, serviceHours } from '../pages/RidePages';
import { parseImport } from '../pages/SupportPages';
import { ROUTES } from '../routes';
import { ALL_NAV_ITEMS } from '../nav';
import { checkTiers } from '../ui/policy';
import { ToastProvider } from '../ui/components';
import { AuthProvider } from '../lib/auth';
import { ApiClient } from '../lib/api';
import { InsurancePage } from '../pages/BusPages';

describe('module pages are wired', () => {
  it('every menu item has a page', () => {
    for (const item of ALL_NAV_ITEMS) expect(ROUTES[item.path], item.path).toBeTruthy();
  });
});

describe('module form rules', () => {
  it('driver/vehicle decisions need a reason unless approving', () => {
    expect(checkDecision('APPROVE', '')).toBeNull();
    expect(checkDecision('REJECT', '')).toMatch(/reason/);
    expect(checkDecision('MORE_INFO', 'Licence photo is blurred')).toBeNull();
    expect(checkDecision('', '')).toBe('Choose a decision');
  });
  it('bus cancellation override limits', () => {
    expect(checkOverride('101', 1)).toMatch(/0 to 100/);
    expect(checkOverride('12.5', 1)).toMatch(/whole number/);
    expect(checkOverride('50', 0)).toBe('Choose at least one passenger');
    expect(checkOverride('100', 2)).toBeNull();
  });
  it('offers: percent 1–100, flat > 0, end after start', () => {
    expect(checkOffer({ discountType: 'PERCENT', discountValue: 150 })).toMatch(/1–100/);
    expect(checkOffer({ discountType: 'FLAT', discountValue: 0 })).toMatch(/more than zero/);
    expect(checkOffer({ discountType: 'FLAT', discountValue: 50, validFrom: '2026-12-10T00:00', validTo: '2026-12-01T00:00' })).toMatch(/after start/);
    expect(checkOffer({ discountType: 'PERCENT', discountValue: 10, validFrom: '2026-12-01T00:00', validTo: '2026-12-31T00:00' })).toBeNull();
  });
  it('LocalRide peak hours format', () => {
    expect(checkPeakHours('')).toBeNull();
    expect(checkPeakHours('08:00-11:00,17:00-21:00')).toBeNull();
    expect(checkPeakHours('8-11')).toMatch(/HH:MM/);
  });
  it('translation import must be a flat key → text object', () => {
    expect(parseImport('{"home.title":"హోమ్"}')).toEqual({ 'home.title': 'హోమ్' });
    expect(() => parseImport('[1]')).toThrow(/object/);
    expect(() => parseImport('{"a":1}')).toThrow(/must be text/);
    expect(() => parseImport('nope')).toThrow(/valid JSON/);
  });
  it('platform refund tiers', () => {
    expect(checkTiers([{ hoursBeforeMin: '48', refundPercent: '90' }, { hoursBeforeMin: '0', refundPercent: '0' }])).toEqual([]);
    expect(checkTiers([])).toContain('Add at least one tier');
  });
});

describe('insurance shows its BLOCKED state', () => {
  it('renders the blocked banner even with no partners', async () => {
    const me = JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Super', roles: ['SUPER_ADMIN'] });
    const fetchFn = (async (url: string) => new Response(String(url).endsWith('/api/me') ? me : '[]', { status: 200 })) as unknown as typeof fetch;
    const mem = new Map<string, string>([['t.access', 'x'], ['t.user', me]]);
    const storage = { getItem: (k: string) => mem.get(k) ?? null, setItem: (k: string, v: string) => void mem.set(k, v), removeItem: (k: string) => void mem.delete(k) };
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage, fetchFn });
    render(<ToastProvider><AuthProvider api={api}><InsurancePage /></AuthProvider></ToastProvider>);
    expect(await screen.findByText(/BLOCKED – insurance is not sold/)).toBeInTheDocument();
  });
});

describe('LocalRide service hours', () => {
  it('both empty means 24 hours; one alone or equal times are refused', () => {
    expect(serviceHours('', '')).toEqual({ allDay: true });
    expect(serviceHours(undefined, undefined)).toEqual({ allDay: true });
    expect(serviceHours('06:00', '23:00')).toEqual({ serviceStart: '06:00', serviceEnd: '23:00' });
    expect(serviceHours('22:00', '05:00')).toEqual({ serviceStart: '22:00', serviceEnd: '05:00' });
    expect(() => serviceHours('06:00', '')).toThrow(/both/);
    expect(() => serviceHours('06:00', '06:00')).toThrow(/different/);
    expect(hoursText({})).toBe('24 hours');
    expect(hoursText({ serviceStart: '06:00:00', serviceEnd: '23:00:00' })).toBe('06:00–23:00');
  });
});

describe('driver document requirements', () => {
  it('keeps documents waiting for review out of "still needed"', async () => {
    const { requirementSummary } = await import('../pages/DriverPages');
    const vehicles = [{ id: 7, ownerUserId: 1, vehicleType: 'AUTO', registrationNumber: 'TS09AB1234', seats: 3, status: 'PENDING', createdAt: '' }];
    const s = requirementSummary([
      { ownerType: 'DRIVER', ownerId: 1, docType: 'IDENTITY', state: 'PENDING_REVIEW' },
      { ownerType: 'DRIVER', ownerId: 1, docType: 'DRIVING_LICENCE', state: 'REJECTED', note: 'Blurred' },
      { ownerType: 'VEHICLE', ownerId: 7, docType: 'INSURANCE', state: 'NOT_UPLOADED' },
      { ownerType: 'VEHICLE', ownerId: 7, docType: 'VEHICLE_RC', state: 'APPROVED' },
    ], [], vehicles);
    expect(s.waiting).toBe('Identity proof');
    expect(s.needed).toContain('Driving licence – rejected');
    expect(s.needed).toContain('Insurance (TS09AB1234)');
    expect(s.needed).not.toContain('Identity');
    expect(s.needed).not.toContain('Vehicle RC');
  });
  it('falls back to the old missing list for older servers', async () => {
    const { requirementSummary } = await import('../pages/DriverPages');
    expect(requirementSummary(undefined, ['PERMIT']).needed).toBe('PERMIT');
  });
});

describe('admin portal entry pages', () => {
  it('maps each portal path to exactly one role', async () => {
    const { PORTALS, portalForPath } = await import('../Login');
    expect(PORTALS.map((p) => p.path)).toEqual(['/super-admin', '/city-admin', '/support-admin']);
    expect(portalForPath('/city-admin/')?.role).toBe('CITY_ADMIN');
    expect(portalForPath('/support-admin')?.role).toBe('SUPPORT_ADMIN');
    expect(portalForPath('/')).toBeUndefined();
  });
});
