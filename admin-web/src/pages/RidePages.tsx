import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { CITY, SUPER } from '../nav';
import { BoolBadge, DataTable, ErrorState, KeyValues, LoadingState, Modal, PageHeader, SelectField, StatusBadge, Tabs, dateTime, money, useAsync } from '../ui/components';
import { ActionButton, ApiTable, FormButton, FormField } from '../ui/resource';
import { BusBookings, BusCancellationPolicy, BusPricingRules, ResaleListings } from './BusPages';
import { useCityNames } from './DriverPages';
import { City } from './GeoPages';

// ---------------- LocalRide fares ----------------
export interface Fare {
  id: number; cityId: number; vehicleType: string; baseFare: number; perKm: number; perMinute: number; minimumFare: number; bookingFee: number;
  peakMultiplier: number; peakHours?: string; nightMultiplier: number; nightStart?: string; nightEnd?: string; waitingPerMinute: number; freeWaitingMinutes: number;
  discountPercent: number; customerCancelFee: number; freeCancelSeconds: number; driverCancelPenalty: number; active: boolean; updatedAt?: string;
  serviceStart?: string; serviceEnd?: string;
}

/** Peak hours text like "08:00-11:00,17:00-21:00" (empty = no peak). */
export function checkPeakHours(text: string): string | null {
  if (!text.trim()) return null;
  return text.split(',').every((p) => /^([01]\d|2[0-3]):[0-5]\d-([01]\d|2[0-3]):[0-5]\d$/.test(p.trim())) ? null : 'Use HH:MM-HH:MM, separated by commas';
}

export function fareFields(cities: City[]): FormField[] {
  return [
    { name: 'cityId', label: 'City', type: 'select', searchable: true, required: true, options: cities.map((c) => ({ value: String(c.id), label: c.name })) },
    { name: 'vehicleType', label: 'Vehicle type', type: 'select', required: true, options: ['BIKE', 'AUTO', 'CAB'].map((v) => ({ value: v, label: v })) },
    { name: 'baseFare', label: 'Base fare ₹', type: 'number', required: true, min: 0, step: '0.01' },
    { name: 'perKm', label: 'Per km ₹', type: 'number', required: true, min: 0, step: '0.01' },
    { name: 'perMinute', label: 'Per minute ₹', type: 'number', required: true, min: 0, step: '0.01' },
    { name: 'minimumFare', label: 'Minimum fare ₹', type: 'number', required: true, min: 0, step: '0.01' },
    { name: 'bookingFee', label: 'Booking fee ₹', type: 'number', min: 0, step: '0.01' },
    { name: 'peakMultiplier', label: 'Peak multiplier', type: 'number', min: 1, max: 5, step: '0.05' },
    { name: 'peakHours', label: 'Peak hours', hint: 'e.g. 08:00-11:00,17:00-21:00' },
    { name: 'nightMultiplier', label: 'Night multiplier', type: 'number', min: 1, max: 5, step: '0.05' },
    { name: 'nightStart', label: 'Night starts', type: 'time' },
    { name: 'nightEnd', label: 'Night ends', type: 'time' },
    { name: 'waitingPerMinute', label: 'Waiting ₹/min', type: 'number', min: 0, step: '0.01' },
    { name: 'freeWaitingMinutes', label: 'Free waiting minutes', type: 'number', min: 0, max: 60 },
    { name: 'discountPercent', label: 'Discount %', type: 'number', min: 0, max: 100, step: '0.1' },
    { name: 'customerCancelFee', label: 'Customer cancel fee ₹', type: 'number', min: 0, step: '0.01' },
    { name: 'freeCancelSeconds', label: 'Free cancel window (seconds)', type: 'number', min: 0, max: 3600 },
    { name: 'driverCancelPenalty', label: 'Driver cancel penalty ₹', type: 'number', min: 0, step: '0.01' },
    { name: 'serviceStart', label: 'Service starts', type: 'time', hint: 'Leave both empty for 24 hours' },
    { name: 'serviceEnd', label: 'Service ends', type: 'time', hint: 'An end before the start runs past midnight' },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
}

/** Service hours: both empty = open all day; one alone or the same time twice is a mistake. */
export function serviceHours(start: unknown, end: unknown): { serviceStart?: string; serviceEnd?: string; allDay?: boolean } {
  const s = start == null ? '' : String(start), e = end == null ? '' : String(end);
  if (!s && !e) return { allDay: true };
  if (!s || !e) throw new Error('Give both service start and end, or leave both empty for 24 hours');
  if (s === e) throw new Error('Service start and end must be different');
  return { serviceStart: s, serviceEnd: e };
}

export const hoursText = (f: Pick<Fare, 'serviceStart' | 'serviceEnd'>) =>
  f.serviceStart && f.serviceEnd ? `${String(f.serviceStart).slice(0, 5)}–${String(f.serviceEnd).slice(0, 5)}` : '24 hours';

function farePayload(p: Record<string, unknown>, reason: string) {
  const ph = checkPeakHours(String(p.peakHours ?? ''));
  if (ph) throw new Error(ph);
  if (Number(p.minimumFare) < Number(p.baseFare)) throw new Error('Minimum fare should not be lower than the base fare');
  if ((p.nightStart == null) !== (p.nightEnd == null)) throw new Error('Give both night start and night end, or neither');
  const { serviceStart: _s, serviceEnd: _e, ...rest } = p;
  return { ...rest, ...serviceHours(_s, _e), cityId: Number(p.cityId), peakHours: p.peakHours ?? '', reason };
}

export function LocalRideFares() {
  const { api } = useAuth();
  const canEdit = useCan(SUPER, CITY);
  const cityName = useCityNames();
  const { data: cities } = useAsync(() => api.get<City[]>('/api/admin/cities'), []);
  const { data, error, loading, reload } = useAsync(() => api.get<Fare[]>('/api/admin/localride/fares'), []);
  const fields = fareFields(cities ?? []);
  const toForm = (f: Fare) => Object.fromEntries(fields.map((x) => {
    const v = (f as unknown as Record<string, unknown>)[x.name];
    return [x.name, x.type === 'checkbox' ? !!v : v == null ? '' : x.type === 'time' ? String(v).slice(0, 5) : String(v)];
  }));
  return (
    <div className="card">
      <div className="card-head"><h2>LocalRide fares (per city and vehicle)</h2>
        {canEdit && <FormButton label="Add / replace fare" small primary title="LocalRide fare" fields={fields} reason initial={{ active: true, peakMultiplier: '1', nightMultiplier: '1' }}
          onSubmit={(p, r) => api.put('/api/admin/localride/fares', farePayload(p, r))} onDone={reload} />}
      </div>
      <DataTable<Fare> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(f) => f.id} caption="LocalRide fares" emptyText="No fares – LocalRide cannot quote prices"
        columns={[
          { key: 'city', header: 'City / vehicle', render: (f) => <><b>{cityName(f.cityId)}</b><div className="small muted">{f.vehicleType}</div></> },
          { key: 'base', header: 'Base + km + min', render: (f) => `${money(f.baseFare)} + ${money(f.perKm)}/km + ${money(f.perMinute)}/min` },
          { key: 'min', header: 'Minimum', render: (f) => money(f.minimumFare) },
          { key: 'peak', header: 'Peak / night', render: (f) => <span className="small">×{f.peakMultiplier} {f.peakHours ?? ''}<br />×{f.nightMultiplier} {f.nightStart ? `${String(f.nightStart).slice(0, 5)}–${String(f.nightEnd).slice(0, 5)}` : ''}</span> },
          { key: 'cancel', header: 'Cancel fee', render: (f) => `${money(f.customerCancelFee)} after ${f.freeCancelSeconds}s` },
          { key: 'hours', header: 'Service hours', render: (f) => <span className="small">{hoursText(f)}</span> },
          { key: 'active', header: 'Active', render: (f) => <BoolBadge value={f.active} /> },
          { key: 'act', header: '', render: (f) => canEdit && <FormButton label="Edit" small title="Edit fare" fields={fields} reason initial={toForm(f)}
            onSubmit={(p, r) => api.put('/api/admin/localride/fares', farePayload(p, r))} onDone={reload} /> },
        ]} />
    </div>
  );
}

export function PricingPage() {
  const [tab, setTab] = useState<'lr' | 'bus' | 'cancel'>('lr');
  return (
    <>
      <PageHeader title="Pricing" subtitle="Fares and rules. Every change needs a reason and is in the audit log. FriendlyRide seat prices are set by drivers inside the System Configuration limits." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'lr', label: 'LocalRide fares' }, { id: 'bus', label: 'Bus price rules' }, { id: 'cancel', label: 'Bus cancellation tiers' }]} />
      {tab === 'lr' ? <LocalRideFares /> : tab === 'bus' ? <BusPricingRules /> : <BusCancellationPolicy />}
    </>
  );
}

// ---------------- Rides & bookings ----------------
interface LocalRide {
  id: number; rideRef: string; customerUserId: number; driverUserId?: number; vehicleType: string; cityId: number; pickupAddress?: string; dropAddress?: string;
  estFare: number; finalFare?: number; paymentMethod?: string; paymentStatus: string; status: string; requestedAt: string; completedAt?: string; cancelledAt?: string; cancelledBy?: string; cancelReason?: string; cancellationFee?: number;
}
interface FrTrip { id: number; driverUserId: number; fromCityId: number; toCityId: number; fromText?: string; toText?: string; departureAt: string; totalSeats: number; availableSeats: number; seatPrice: number; status: string; cancelReason?: string }
interface FrSeatRequest { id: number; passengerUserId: number; seats: number; currentPricePerSeat: number; agreedPricePerSeat?: number; rounds: number; status: string; createdAt: string }

const LR_STATUSES = ['', 'REQUESTED', 'SEARCHING', 'ACCEPTED', 'ARRIVING', 'ARRIVED', 'STARTED', 'COMPLETED', 'CANCELLED', 'NO_DRIVER'];
const LR_ACTIVE = ['REQUESTED', 'SEARCHING', 'ACCEPTED', 'ARRIVING', 'ARRIVED', 'STARTED'];

export function BookingsPage() {
  const [tab, setTab] = useState<'bus' | 'lr' | 'fr' | 'resale'>('bus');
  return (
    <>
      <PageHeader title="Bookings & Rides" subtitle="Monitor bus bookings, LocalRide rides and FriendlyRide trips. Cancellations need a reason and are audited." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'bus', label: 'Bus bookings' }, { id: 'lr', label: 'LocalRide rides' }, { id: 'fr', label: 'FriendlyRide trips' }, { id: 'resale', label: 'Ticket resale' }]} />
      {tab === 'bus' ? <BusBookings /> : tab === 'lr' ? <LocalRides /> : tab === 'fr' ? <FriendlyTrips /> : <ResaleListings />}
    </>
  );
}

function LocalRides() {
  const { api } = useAuth();
  const cityName = useCityNames();
  const [status, setStatus] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  const detail = useAsync(async () => (open == null ? null : await api.get<{ ride: LocalRide; offers: Record<string, unknown>[]; route: unknown[] }>(`/api/admin/localride/rides/${open}`)), [open, tick]);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={LR_STATUSES.map((s) => ({ value: s, label: s ? s.replace('_', ' ') : 'Any' }))} />
      </div>
      <ApiTable<LocalRide> refreshKey={tick} path={(page) => '/api/admin/localride/rides' + query({ status, page })} caption="LocalRide rides" emptyText="No rides"
        columns={[
          { key: 'ref', header: 'Ride', render: (r) => <span className="mono">{r.rideRef}</span> },
          { key: 'city', header: 'City', render: (r) => `${cityName(r.cityId)} · ${r.vehicleType}` },
          { key: 'route', header: 'From → to', render: (r) => <span className="small">{r.pickupAddress ?? 'pickup'} → {r.dropAddress ?? 'drop'}</span> },
          { key: 'fare', header: 'Fare', render: (r) => money(r.finalFare ?? r.estFare) },
          { key: 'pay', header: 'Payment', render: (r) => <>{r.paymentMethod ?? '—'} <StatusBadge value={r.paymentStatus} /></> },
          { key: 'status', header: 'Status', render: (r) => <StatusBadge value={r.status} /> },
          { key: 'at', header: 'Requested', render: (r) => dateTime(r.requestedAt) },
          { key: 'act', header: '', render: (r) => <button className="btn btn-sm" onClick={() => setOpen(r.id)}>Open</button> },
        ]} />
      {open != null && (
        <Modal title="Ride" onClose={() => setOpen(null)} footer={detail.data && LR_ACTIVE.includes(detail.data.ride.status) ? (
          <ActionButton label="Cancel ride" danger small={false} title="Cancel ride (admin)" description="The customer and driver are told. No cancellation fee is charged for an admin cancellation."
            run={(reason) => api.post(`/api/admin/localride/rides/${open}/cancel`, { reason })} onDone={() => setTick(tick + 1)} />) : undefined}>
          {detail.error ? <ErrorState error={detail.error} onRetry={detail.reload} /> : !detail.data ? <LoadingState /> : (
            <div className="stack">
              <KeyValues data={{ Ride: detail.data.ride.rideRef, Status: detail.data.ride.status, Customer: '#' + detail.data.ride.customerUserId,
                Driver: detail.data.ride.driverUserId ? '#' + detail.data.ride.driverUserId : 'not assigned', 'Estimated fare': money(detail.data.ride.estFare),
                'Final fare': money(detail.data.ride.finalFare), Cancelled: detail.data.ride.cancelledAt ? `${dateTime(detail.data.ride.cancelledAt)} by ${detail.data.ride.cancelledBy}: ${detail.data.ride.cancelReason ?? ''}` : undefined,
                'Route points recorded': detail.data.route.length }} />
              <DataTable rows={detail.data.offers} caption="Offers sent to drivers" emptyText="No offers" rowKey={(o) => String(o.id)}
                columns={[
                  { key: 'driver', header: 'Driver', render: (o) => '#' + String(o.driverUserId ?? '') },
                  { key: 'status', header: 'Status', render: (o) => <StatusBadge value={o.status} /> },
                  { key: 'at', header: 'Offered', render: (o) => dateTime(o.offeredAt) },
                ]} />
            </div>
          )}
        </Modal>
      )}
    </div>
  );
}

function FriendlyTrips() {
  const { api } = useAuth();
  const cityName = useCityNames();
  const [status, setStatus] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  const detail = useAsync(async () => (open == null ? null : await api.get<{ trip: FrTrip; requests: FrSeatRequest[] }>(`/api/admin/friendlyride/trips/${open}`)), [open, tick]);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'OPEN', 'FULL', 'STARTED', 'COMPLETED', 'CANCELLED'].map((s) => ({ value: s, label: s || 'Any' }))} />
      </div>
      <ApiTable<FrTrip> refreshKey={tick} path={(page) => '/api/admin/friendlyride/trips' + query({ status, page })} caption="FriendlyRide trips" emptyText="No trips"
        columns={[
          { key: 'route', header: 'Route', render: (t) => <><b>{cityName(t.fromCityId)} → {cityName(t.toCityId)}</b><div className="small muted">{t.fromText} → {t.toText}</div></> },
          { key: 'dep', header: 'Departure', render: (t) => dateTime(t.departureAt) },
          { key: 'driver', header: 'Driver', render: (t) => <span className="mono">#{t.driverUserId}</span> },
          { key: 'seats', header: 'Seats free', render: (t) => `${t.availableSeats} / ${t.totalSeats}` },
          { key: 'price', header: 'Seat price', render: (t) => money(t.seatPrice) },
          { key: 'status', header: 'Status', render: (t) => <StatusBadge value={t.status} /> },
          { key: 'act', header: '', render: (t) => <button className="btn btn-sm" onClick={() => setOpen(t.id)}>Open</button> },
        ]} />
      {open != null && (
        <Modal title="FriendlyRide trip" onClose={() => setOpen(null)} footer={detail.data && ['OPEN', 'FULL'].includes(detail.data.trip.status) ? (
          <ActionButton label="Cancel trip" danger small={false} title="Cancel trip (admin)" description="All passengers are told; their requests end."
            run={(reason) => api.post(`/api/admin/friendlyride/trips/${open}/cancel`, { reason })} onDone={() => setTick(tick + 1)} />) : undefined}>
          {detail.error ? <ErrorState error={detail.error} onRetry={detail.reload} /> : !detail.data ? <LoadingState /> : (
            <DataTable<FrSeatRequest> rows={detail.data.requests} rowKey={(r) => r.id} caption="Seat requests and negotiation" emptyText="No requests"
              columns={[
                { key: 'p', header: 'Passenger', render: (r) => '#' + r.passengerUserId }, { key: 'seats', header: 'Seats' },
                { key: 'price', header: 'Price / seat', render: (r) => money(r.agreedPricePerSeat ?? r.currentPricePerSeat) },
                { key: 'rounds', header: 'Rounds' }, { key: 'status', header: 'Status', render: (r) => <StatusBadge value={r.status} /> },
                { key: 'at', header: 'Created', render: (r) => dateTime(r.createdAt) },
              ]} />
          )}
        </Modal>
      )}
    </div>
  );
}
