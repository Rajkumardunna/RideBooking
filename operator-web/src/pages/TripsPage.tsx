import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { BOOKINGS, MANAGE } from '../nav';
import { useStaffCan } from '../op';
import { Check, DataTable, Modal, PageHeader, StatusBadge, TextField, dateTime, money, useAsync, useToast, errorText } from '../ui/components';
import { ActionButton, FormButton, FormField } from '../ui/resource';
import { Bus, RouteView, routeLabel, useCities } from './FleetPages';
import { LiveLocationButton } from './LiveLocation';
import { TripSeatsDialog } from './SeatSalesPages';

export interface Trip {
  id: number; routeId: number; busId: number; departureAt: string; arrivalAt: string; baseFare: number; status: string;
  delayMinutes: number; statusMessage?: string; currentLat?: number; currentLng?: number; locationUpdatedAt?: string; cancelReason?: string;
  /** false = hidden from customers (draft or paused); older backends leave it out, which means published. */
  published?: boolean;
}
interface PassengerRow {
  passengerId: number; bookingRef: string; seatNumber: string; name: string; age: number; gender: string; assistance?: string;
  lowerBerthPref: boolean; ticketNo: string; boardedAt?: string; contactPhone?: string; boardingPoint?: string;
}

export const TRIP_STATUSES = ['SCHEDULED', 'BOARDING', 'DEPARTED', 'DELAYED', 'ARRIVED'];
const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const istDate = (d: Date) => d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });

/** Bulk schedule checks: dates in order, at most 92 days, at least one weekday, fare > 0. */
/** Trips are published unless the backend says otherwise. */
export const isPublished = (t: { published?: boolean }) => t.published !== false;

export function checkBulk(v: { fromDate: string; toDate: string; departureTime: string; days: string[]; baseFare: string }): string[] {
  const e: string[] = [];
  if (!v.fromDate || !v.toDate) e.push('Choose the first and last date');
  else if (v.toDate < v.fromDate) e.push('Last date must be on or after the first date');
  else if ((Date.parse(v.toDate) - Date.parse(v.fromDate)) / 86400000 > 92) e.push('Create at most 3 months at a time');
  if (!/^\d{2}:\d{2}$/.test(v.departureTime)) e.push('Enter the departure time');
  if (v.days.length === 0) e.push('Pick at least one weekday');
  if (!(Number(v.baseFare) > 0)) e.push('Base fare must be more than zero');
  return e;
}

export function TripsPage() {
  const { api } = useAuth();
  const canManage = useStaffCan(MANAGE);
  const canSell = useStaffCan(BOOKINGS);
  const [seatsOf, setSeatsOf] = useState<Trip | null>(null);
  const { data: cities } = useCities();
  const { data: routes } = useAsync(() => api.get<RouteView[]>('/api/operator/routes'), []);
  const { data: buses } = useAsync(() => api.get<Bus[]>('/api/operator/buses'), []);
  const [from, setFrom] = useState(istDate(new Date()));
  const [to, setTo] = useState(istDate(new Date(Date.now() + 7 * 86400000)));
  const { data, error, loading, reload } = useAsync(() => api.get<Trip[]>('/api/operator/trips' + query({ from, to })), [from, to]);
  const [passengersOf, setPassengersOf] = useState<Trip | null>(null);
  const [bulk, setBulk] = useState(false);
  const routeOpts = (routes ?? []).map((r) => ({ value: String(r.route.id), label: routeLabel(r.route, cities) }));
  const busOpts = (buses ?? []).filter((b) => b.active).map((b) => ({ value: String(b.id), label: `${b.registrationNumber} · ${b.name}` }));
  const routeOf = (id: number) => routes?.find((r) => r.route.id === id);
  const busOf = (id: number) => buses?.find((b) => b.id === id);
  const tripFields: FormField[] = [
    { name: 'routeId', label: 'Route', type: 'select', required: true, options: routeOpts },
    { name: 'busId', label: 'Bus', type: 'select', required: true, options: busOpts },
    { name: 'departureAt', label: 'Departure (your local time)', type: 'datetime', required: true },
    { name: 'baseFare', label: 'Base fare (₹)', type: 'number', required: true, min: 1, step: '0.01' },
  ];
  const statusFields: FormField[] = [
    { name: 'status', label: 'Status', type: 'select', required: true, options: TRIP_STATUSES.map((s) => ({ value: s, label: s })) },
    { name: 'delayMinutes', label: 'Delay (minutes)', type: 'number', min: 0, max: 1440 },
    { name: 'message', label: 'Message to passengers', type: 'textarea' },
  ];
  const locFields: FormField[] = [
    { name: 'lat', label: 'Latitude', type: 'number', required: true, min: -90, max: 90, step: 'any' },
    { name: 'lng', label: 'Longitude', type: 'number', required: true, min: -180, max: 180, step: 'any' },
  ];
  return (
    <>
      <PageHeader title="Trips & Schedules" subtitle="Create single trips or a schedule, update status / delay / bus location (Share live location sends this device's GPS while the page is open), see passenger lists. Trips are never cancelled silently: every passenger is refunded 100%."
        actions={canManage && <>
          <FormButton label="Add trip" primary title="Add one trip" fields={tripFields}
            onSubmit={(p) => api.post('/api/operator/trips', { ...p, routeId: Number(p.routeId), busId: Number(p.busId) })} onDone={reload} />
          <button className="btn" onClick={() => setBulk(true)}>Create schedule</button>
        </>} />
      <div className="card">
        <div className="card-head filters">
          <TextField label="From" type="date" value={from} onChange={setFrom} />
          <TextField label="To" type="date" value={to} onChange={setTo} />
        </div>
        <DataTable<Trip> rows={data} loading={loading} error={error} onRetry={reload} caption="Trips" rowKey={(t) => t.id} emptyText="No trips in these dates"
          columns={[
            { key: 'dep', header: 'Departure', render: (t) => <><b>{dateTime(t.departureAt)}</b><div className="small muted">arrives {dateTime(t.arrivalAt)}</div></> },
            { key: 'route', header: 'Route', render: (t) => { const r = routeOf(t.routeId); return r ? routeLabel(r.route, cities) : '#' + t.routeId; } },
            { key: 'bus', header: 'Bus', render: (t) => <span className="mono">{busOf(t.busId)?.registrationNumber ?? '#' + t.busId}</span> },
            { key: 'fare', header: 'Base fare', render: (t) => money(t.baseFare) },
            { key: 'status', header: 'Status', render: (t) => <><StatusBadge value={t.status} />{t.status !== 'CANCELLED' && <div className="small">{isPublished(t) ? <span className="muted">Visible to customers</span> : <b>Hidden from customers</b>}</div>}{t.delayMinutes > 0 && <div className="small">+{t.delayMinutes} min</div>}</> },
            { key: 'loc', header: 'Location', render: (t) => t.locationUpdatedAt ? <span className="small">{dateTime(t.locationUpdatedAt)}</span> : <span className="muted small">—</span> },
            { key: 'act', header: '', render: (t) => t.status === 'CANCELLED' ? <span className="small muted">{t.cancelReason}</span> : (
              <div className="row" style={{ gap: 4, flexWrap: 'wrap' }}>
                <button className="btn btn-sm" onClick={() => setPassengersOf(t)}>Passengers</button>
                {canSell && <button className="btn btn-sm" onClick={() => setSeatsOf(t)} title="Mark seats sold on your website or counter">Seats</button>}
                <FormButton label="Status" small title="Update trip status" fields={statusFields}
                  initial={{ status: t.status, delayMinutes: String(t.delayMinutes ?? 0), message: t.statusMessage ?? '' }}
                  onSubmit={(p) => api.post(`/api/operator/trips/${t.id}/status`, p)} onDone={reload} />
                {t.status !== 'ARRIVED' && <LiveLocationButton tripId={t.id} onSent={reload} />}
                <FormButton label="Location" small title="Type the bus location by hand" fields={locFields}
                  initial={t.currentLat != null ? { lat: String(t.currentLat), lng: String(t.currentLng) } : {}}
                  onSubmit={(p) => api.post(`/api/operator/trips/${t.id}/location`, p)} onDone={reload} />
                {canManage && t.status === 'SCHEDULED' && <FormButton label="Edit" small title="Edit trip"
                  fields={[
                    { name: 'departureAt', label: 'New departure (your local time) – leave empty to keep; only while no seat is booked', type: 'datetime' },
                    { name: 'baseFare', label: 'Base fare (₹) – new bookings only', type: 'number', min: 1, step: '0.01' },
                    { name: 'reason', label: 'Reason', type: 'textarea' },
                  ]}
                  initial={{ baseFare: String(t.baseFare) }}
                  onSubmit={(p) => api.put(`/api/operator/trips/${t.id}`, p)}
                  onDone={reload} />}
                {canManage && (isPublished(t)
                  ? <ActionButton label="Unpublish" title="Hide this trip from customers"
                      description="Customers will no longer find or book this trip. Seats already booked stay booked. You can publish it again at any time."
                      run={(reason) => api.post(`/api/operator/trips/${t.id}/publish`, { published: false, reason })} onDone={reload} />
                  : <ActionButton label="Publish" title="Show this trip to customers"
                      description="Customers on the website and the app can find and book this trip again."
                      run={(reason) => api.post(`/api/operator/trips/${t.id}/publish`, { published: true, reason })} onDone={reload} />)}
                {canManage && <ActionButton label="Cancel trip" danger title="Cancel this trip"
                  description="All confirmed passengers get a 100% refund and are told at once. This cannot be undone."
                  run={(reason) => api.post(`/api/operator/trips/${t.id}/cancel`, { reason })} onDone={reload} />}
              </div>) },
          ]} />
      </div>
      {passengersOf && <PassengerList trip={passengersOf} onClose={() => setPassengersOf(null)} />}
      {seatsOf && <TripSeatsDialog tripId={seatsOf.id} title={`${dateTime(seatsOf.departureAt)} · ${routeOf(seatsOf.routeId) ? routeLabel(routeOf(seatsOf.routeId)!.route, cities) : '#' + seatsOf.routeId}`}
        onClose={() => { setSeatsOf(null); reload(); }} />}
      {bulk && <BulkSchedule routeOpts={routeOpts} busOpts={busOpts} onClose={() => setBulk(false)} onDone={() => { setBulk(false); reload(); }} />}
    </>
  );
}

export function PassengerList({ trip, onClose }: { trip: Trip; onClose: () => void }) {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<PassengerRow[]>(`/api/operator/trips/${trip.id}/passengers`), [trip.id]);
  const boarded = (data ?? []).filter((p) => p.boardedAt).length;
  return (
    <Modal title={'Passenger list · ' + dateTime(trip.departureAt)} onClose={onClose} footer={<>
      <span className="small muted" style={{ marginRight: 'auto' }}>{data ? `${data.length} passengers · ${boarded} boarded` : ''}</span>
      <button className="btn" onClick={() => window.print()}>Print</button>
      <button className="btn btn-primary" onClick={onClose}>Close</button>
    </>}>
      <DataTable<PassengerRow> rows={data} loading={loading} error={error} onRetry={reload} caption="Passengers" rowKey={(p) => p.passengerId} emptyText="No confirmed passengers yet"
        columns={[
          { key: 'seat', header: 'Seat', render: (p) => <b>{p.seatNumber}</b> },
          { key: 'name', header: 'Name', render: (p) => <>{p.name}<div className="small muted">{p.gender}, {p.age}</div></> },
          { key: 'phone', header: 'Phone', render: (p) => <span className="mono">{p.contactPhone ?? '—'}</span> },
          { key: 'bp', header: 'Boarding point', render: (p) => p.boardingPoint ?? '—' },
          { key: 'help', header: 'Assistance', render: (p) => [p.assistance, p.lowerBerthPref ? 'lower berth' : ''].filter(Boolean).join(', ') || '—' },
          { key: 'ticket', header: 'Ticket', render: (p) => <span className="mono small">{p.ticketNo}</span> },
          { key: 'boarded', header: 'Boarded', render: (p) => p.boardedAt ? <span className="badge badge-ok">{dateTime(p.boardedAt)}</span> : <span className="badge">Not yet</span> },
        ]} />
    </Modal>
  );
}

function BulkSchedule({ routeOpts, busOpts, onClose, onDone }: {
  routeOpts: { value: string; label: string }[]; busOpts: { value: string; label: string }[]; onClose: () => void; onDone: () => void;
}) {
  const { api } = useAuth();
  const toast = useToast();
  const [v, setV] = useState({ routeId: '', busId: '', fromDate: '', toDate: '', departureTime: '21:00', baseFare: '' });
  const [days, setDays] = useState<string[]>([...DAYS]);
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const save = async () => {
    const e = checkBulk({ ...v, days });
    if (!v.routeId || !v.busId) e.unshift('Choose the route and the bus');
    setErrs(e);
    if (e.length) return;
    setBusy(true);
    try {
      const made = await api.post<unknown[]>('/api/operator/trips/bulk', {
        routeId: Number(v.routeId), busId: Number(v.busId), fromDate: v.fromDate, toDate: v.toDate, departureTime: v.departureTime, daysOfWeek: days, baseFare: Number(v.baseFare),
      });
      toast(`${Array.isArray(made) ? made.length : 0} trips created`);
      onDone();
    } catch (x) { setErrs([errorText(x)]); } finally { setBusy(false); }
  };
  const opt = (o: { value: string; label: string }[]) => [{ value: '', label: '— choose —' }, ...o];
  return (
    <Modal title="Create schedule (many trips)" onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Creating…' : 'Create trips'}</button>
    </>}>
      <div className="stack">
        {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((e) => <div key={e}>{e}</div>)}</div>}
        <div className="form-grid">
          <label className="field"><span>Route *</span><select className="input" value={v.routeId} onChange={(e) => setV({ ...v, routeId: e.target.value })}>{opt(routeOpts).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select></label>
          <label className="field"><span>Bus *</span><select className="input" value={v.busId} onChange={(e) => setV({ ...v, busId: e.target.value })}>{opt(busOpts).map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select></label>
          <TextField label="First date *" type="date" value={v.fromDate} onChange={(x) => setV({ ...v, fromDate: x })} />
          <TextField label="Last date *" type="date" value={v.toDate} onChange={(x) => setV({ ...v, toDate: x })} />
          <TextField label="Departure time (India) *" type="time" value={v.departureTime} onChange={(x) => setV({ ...v, departureTime: x })} />
          <TextField label="Base fare (₹) *" type="number" value={v.baseFare} onChange={(x) => setV({ ...v, baseFare: x })} min={1} step="0.01" />
        </div>
        <div className="row" style={{ flexWrap: 'wrap' }} role="group" aria-label="Weekdays">
          {DAYS.map((d) => <Check key={d} label={d.slice(0, 3)} checked={days.includes(d)} onChange={(c) => setDays(c ? [...days, d] : days.filter((x) => x !== d))} />)}
        </div>
      </div>
    </Modal>
  );
}
