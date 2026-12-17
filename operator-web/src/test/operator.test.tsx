import { render, screen } from '@testing-library/react';
import { ALL_NAV_ITEMS, visibleNav } from '../nav';
import { OperatorProvider, RequireStaff } from '../op';
import { checkRoute } from '../pages/FleetPages';
import { normaliseQr } from '../pages/PassengerPages';
import { checkBulk, isPublished } from '../pages/TripsPage';
import { checkRule, checkTiers } from '../ui/policy';

const labels = (role: string) => visibleNav(role).flatMap((g) => g.items.map((i) => i.label));
const op = { id: 1, name: 'Test Travels', contactPhone: '9000000010', status: 'APPROVED', supportsTransfer: true, ratingAvg: 4, ratingCount: 1, createdAt: '' };

describe('staff-role menu and guard', () => {
  it('owner sees every page', () => {
    expect(labels('OWNER').length).toBe(ALL_NAV_ITEMS.length);
  });
  it('boarding staff sees boarding but not bookings, staff or settlements', () => {
    const l = labels('BOARDING_STAFF');
    expect(l).toContain('Boarding Scan');
    expect(l).toContain('Trips & Schedules');
    expect(l).not.toContain('Bookings');
    expect(l).not.toContain('Staff');
    expect(l).not.toContain('Settlements');
  });
  it('booking staff sees bookings but not boarding', () => {
    const l = labels('BOOKING_STAFF');
    expect(l).toContain('Bookings');
    expect(l).not.toContain('Boarding Scan');
    expect(l).not.toContain('Analytics & Reports');
  });
  it('no staff role → empty menu', () => {
    expect(visibleNav(undefined)).toEqual([]);
  });
  it('RequireStaff blocks other roles', () => {
    render(<OperatorProvider value={{ operator: op, staffRole: 'BOARDING_STAFF', reload: () => {} }}>
      <RequireStaff roles={['OWNER', 'MANAGER']}><p>secret</p></RequireStaff>
    </OperatorProvider>);
    expect(screen.queryByText('secret')).toBeNull();
    expect(screen.getByText('No permission')).toBeInTheDocument();
  });
});

describe('operator form checks', () => {
  const stop = (t: 'BOARDING' | 'DROPPING', m = '0') => ({ name: 'Stop', address: '', latitude: '', longitude: '', stopType: t, minutesFromStart: m });
  it('route needs different cities, boarding and dropping points', () => {
    expect(checkRoute({ fromCityId: '1', toCityId: '1', distanceKm: '10', durationMinutes: '60', stops: [stop('BOARDING')] }))
      .toEqual(expect.arrayContaining(['From and to cities must be different', 'Add at least one dropping point']));
    expect(checkRoute({ fromCityId: '1', toCityId: '2', distanceKm: '270', durationMinutes: '330', stops: [stop('BOARDING'), stop('DROPPING', '320')] })).toEqual([]);
  });
  it('bulk schedule checks dates, weekdays and fare', () => {
    expect(checkBulk({ fromDate: '2026-12-20', toDate: '2026-12-10', departureTime: '21:00', days: [], baseFare: '0' }))
      .toEqual(['Last date must be on or after the first date', 'Pick at least one weekday', 'Base fare must be more than zero']);
    expect(checkBulk({ fromDate: '2026-12-10', toDate: '2026-12-20', departureTime: '21:00', days: ['MONDAY'], baseFare: '650' })).toEqual([]);
  });
  it('refund tiers: 0–100 %, unique hours, earlier never refunds less', () => {
    expect(checkTiers([{ hoursBeforeMin: '24', refundPercent: '75' }, { hoursBeforeMin: '4', refundPercent: '25' }])).toEqual([]);
    expect(checkTiers([{ hoursBeforeMin: '24', refundPercent: '120' }])).toContain('Tier 1: refund must be 0–100 %');
    expect(checkTiers([{ hoursBeforeMin: '24', refundPercent: '20' }, { hoursBeforeMin: '4', refundPercent: '50' }])).toContain('Cancelling earlier must never give a smaller refund');
    expect(checkTiers([{ hoursBeforeMin: '4', refundPercent: '20' }, { hoursBeforeMin: '4', refundPercent: '20' }])).toContain('Two tiers have the same hours');
  });
  it('price rules need type-specific fields', () => {
    expect(checkRule({ ruleType: 'FESTIVAL' })).toMatch(/start and end dates/);
    expect(checkRule({ ruleType: 'EARLY_BIRD', minDaysBefore: 10 })).toBeNull();
    expect(checkRule({ ruleType: 'WEEKEND' })).toBeNull();
  });
  it('QR input is normalised to RBT:token', () => {
    expect(normaliseQr('  RBT:abc123 \n')).toBe('RBT:abc123');
    expect(normaliseQr('rbt: abc')).toBe('RBT:abc');
    expect(normaliseQr('abc')).toBe('RBT:abc');
    expect(normaliseQr(' https://rb.example/t/abc ')).toBe('https://rb.example/t/abc');
    expect(normaliseQr('   ')).toBe('');
    expect(normaliseQr(' rbb: xyz ')).toBe('RBB:xyz');
    expect(normaliseQr('https://rb.example/b/xyz')).toBe('https://rb.example/b/xyz');
  });
});

describe('menu icons', () => {
  it('every menu item has a drawn icon', async () => {
    const { ICON_NAMES } = await import('../ui/Icon');
    const { NAV } = await import('../nav');
    for (const g of NAV) for (const i of g.items) expect(ICON_NAMES).toContain(i.icon);
  });
});

describe('trip publishing', () => {
  it('treats trips as published unless the backend says they are hidden', () => {
    expect(isPublished({})).toBe(true);
    expect(isPublished({ published: true })).toBe(true);
    expect(isPublished({ published: false })).toBe(false);
  });
});

describe('live location', () => {
  it('sends the first position at once, then at most every 20 seconds', async () => {
    const { shouldSend, SEND_EVERY_MS } = await import('../pages/LiveLocation');
    expect(shouldSend(null, 1000)).toBe(true);
    expect(shouldSend(1000, 1000 + SEND_EVERY_MS - 1)).toBe(false);
    expect(shouldSend(1000, 1000 + SEND_EVERY_MS)).toBe(true);
  });
});

describe('selling on RideBooking and on your own website', () => {
  it('bus seat quota: no list means every seat', async () => {
    const { appSeatSet, pickable } = await import('../pages/SeatSalesPages');
    expect([...appSeatSet({ appSeats: null }, ['L1', 'L2'])]).toEqual(['L1', 'L2']);
    expect([...appSeatSet({ appSeats: 'L2, U1' }, ['L1', 'L2', 'U1'])]).toEqual(['L2', 'U1']);
    expect(pickable('AVAILABLE')).toBe(true);
    expect(pickable('SOLD_OUTSIDE')).toBe(true);
    expect(pickable('BOOKED')).toBe(false);
    expect(pickable('ON_HOLD')).toBe(false);
  });
  it('route place picker lists villages with their mandal, then towns', async () => {
    const { placeOptions } = await import('../pages/PlacePicker');
    const v = { district: 'Krishna', state: 'Andhra Pradesh', mandals: [['Nandigama', ['Ambarupeta', 'Chandarlapadu']], ['Kanchikacherla', ['Keesara']]] as [string, string[]][] };
    expect(placeOptions(v, 'Kanchikacherla', ['Vijayawada'])).toEqual([
      { value: 'V|Kanchikacherla|Keesara', label: 'Keesara (village, Kanchikacherla mandal)' },
      { value: 'T|Vijayawada', label: 'Vijayawada (town)' },
    ]);
    expect(placeOptions(v, '', []).length).toBe(3);
  });
});
