import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { MANAGE } from '../nav';
import { useStaffCan } from '../op';
import { BoolBadge, DataTable, EmptyState, Modal, PageHeader, SelectField, TextField, errorText, useAsync, useToast } from '../ui/components';
import { useAmenityName } from '../ui/EnvBadge';
import { ActionButton, FormButton, FormField, toValues } from '../ui/resource';
import { AppSeatsDialog } from './SeatSalesPages';
import { NEW_FROM, NEW_TO, NewPlace, PlaceField } from './PlacePicker';
import { BUS_TYPES, BusPlan, DeckPlan, EditorSeat, SeatKind, SeatMap, buildBusLayout, toSeatSpec, validateLayout } from '../ui/SeatEditor';

export const AMENITIES = ['WIFI', 'CHARGING', 'WATER', 'BLANKET', 'READING_LIGHT', 'AC', 'TOILET', 'ENTERTAINMENT', 'GPS'];
const SEAT_TYPES = [{ value: 'SEATER', label: 'Seater' }, { value: 'SEMI_SLEEPER', label: 'Semi-sleeper' }, { value: 'SLEEPER', label: 'Sleeper' }];

export interface City { id: number; name: string; code: string }
export interface Bus { id: number; registrationNumber: string; name: string; ac: boolean; seatType: string; layoutId: number; amenities: string; gpsEnabled: boolean; active: boolean; appSeats?: string | null }
interface LayoutSeat { seatNumber: string; deck: 'LOWER' | 'UPPER'; rowNo: number; colNo: number; seatType: SeatKind; position: EditorSeat['position']; ladiesOnly: boolean }
export interface LayoutView { layout: { id: number; name: string }; seats: LayoutSeat[] }
interface RouteStop { id: number; cityId: number; name: string; address?: string; latitude?: number; longitude?: number; stopType: string; minutesFromStart: number }
export interface RouteView { route: { id: number; fromCityId: number; toCityId: number; distanceKm: number; durationMinutes: number; active: boolean }; stops: RouteStop[] }

export function useCities() {
  const { api } = useAuth();
  return useAsync(() => api.get<City[]>('/api/public/cities'), []);
}
export const cityName = (cities: City[] | undefined, id: number) => cities?.find((c) => c.id === id)?.name ?? '#' + id;
export function routeLabel(r: RouteView['route'], cities?: City[]) { return cityName(cities, r.fromCityId) + ' → ' + cityName(cities, r.toCityId); }

// ---------------- Buses ----------------

export function BusesPage() {
  const { api } = useAuth();
  const canManage = useStaffCan(MANAGE);
  const amenityName = useAmenityName(api);
  const { data, error, loading, reload } = useAsync(() => api.get<Bus[]>('/api/operator/buses'), []);
  const { data: layouts } = useAsync(() => api.get<LayoutView[]>('/api/operator/layouts'), []);
  const fields: FormField[] = [
    { name: 'registrationNumber', label: 'Registration number', required: true, pattern: /^[A-Za-z]{2}\s?[0-9]{1,2}\s?[A-Za-z]{0,3}\s?[0-9]{1,4}$/, patternMessage: 'Like TS09UB1234' },
    { name: 'name', label: 'Bus name', required: true, hint: 'e.g. Volvo Multi-Axle Sleeper' },
    { name: 'layoutId', label: 'Seat layout', type: 'select', required: true, options: (layouts ?? []).map((l) => ({ value: String(l.layout.id), label: `${l.layout.name} (${l.seats.length} seats)` })) },
    { name: 'seatType', label: 'Main seat type', type: 'select', required: true, options: SEAT_TYPES },
    { name: 'ac', label: 'AC bus', type: 'checkbox' },
    { name: 'gpsEnabled', label: 'GPS tracking device', type: 'checkbox' },
    { name: 'active', label: 'Active', type: 'checkbox' },
    ...AMENITIES.map((a): FormField => ({ name: 'am_' + a, label: amenityName(a), type: 'checkbox' })),
  ];
  const payload = (p: Record<string, unknown>) => {
    const out: Record<string, unknown> = { amenities: AMENITIES.filter((a) => p['am_' + a]) };
    for (const [k, v] of Object.entries(p)) if (!k.startsWith('am_')) out[k] = v;
    out.registrationNumber = String(p.registrationNumber ?? '').replace(/\s/g, '').toUpperCase();
    return out;
  };
  const initialOf = (b: Bus) => {
    const v = toValues(b as unknown as Record<string, unknown>, fields);
    for (const a of (b.amenities ?? '').split(',').filter(Boolean)) v['am_' + a.trim()] = true;
    return v;
  };
  const layoutName = (id: number) => layouts?.find((l) => l.layout.id === id)?.layout.name ?? '#' + id;
  const [quotaOf, setQuotaOf] = useState<Bus | null>(null);
  const layoutOf = (id: number) => layouts?.find((l) => l.layout.id === id);
  const onAppCount = (b: Bus) => { const n = layoutOf(b.layoutId)?.seats.length ?? 0; return b.appSeats ? `${b.appSeats.split(',').length} of ${n}` : `All ${n}`; };
  return (
    <>
      <PageHeader title="Buses" subtitle="Every bus needs a seat layout. Create the layout first in Seat Layouts."
        actions={canManage && <FormButton label="Add bus" primary title="Add bus" fields={fields} initial={{ active: true, ac: true, seatType: 'SEATER' }}
          onSubmit={(p) => api.post('/api/operator/buses', payload(p))} onDone={reload} />} />
      <div className="card">
        <DataTable<Bus> rows={data} loading={loading} error={error} onRetry={reload} caption="Buses" rowKey={(b) => b.id} emptyText="No buses yet"
          columns={[
            { key: 'reg', header: 'Number', render: (b) => <span className="mono">{b.registrationNumber}</span> },
            { key: 'name', header: 'Name' },
            { key: 'layout', header: 'Layout', render: (b) => layoutName(b.layoutId) },
            { key: 'seatType', header: 'Seat type' },
            { key: 'ac', header: 'AC', render: (b) => <BoolBadge value={b.ac} /> },
            { key: 'gps', header: 'GPS', render: (b) => <BoolBadge value={b.gpsEnabled} /> },
            { key: 'amenities', header: 'Amenities', render: (b) => <span className="small">{(b.amenities ?? '').split(',').filter(Boolean).map((a) => amenityName(a.trim())).join(', ') || '—'}</span> },
            { key: 'active', header: 'Active', render: (b) => <BoolBadge value={b.active} /> },
            { key: 'app', header: 'Seats on RideBooking', render: (b) => <span className="small">{onAppCount(b)}</span> },
            { key: 'act', header: '', render: (b) => canManage && <div className="row" style={{ gap: 4 }}>
              <FormButton label="Edit" small title={'Edit ' + b.registrationNumber} fields={fields}
                initial={initialOf(b)} onSubmit={(p) => api.put(`/api/operator/buses/${b.id}`, payload(p))} onDone={reload} />
              <button className="btn btn-sm" onClick={() => setQuotaOf(b)}>Seats on RideBooking</button>
            </div> },
          ]} />
      </div>
      {quotaOf && <AppSeatsDialog bus={quotaOf} layout={layoutOf(quotaOf.layoutId)} onClose={() => setQuotaOf(null)} onSaved={() => { setQuotaOf(null); reload(); }} />}
    </>
  );
}

// ---------------- Seat layouts ----------------

export function LayoutsPage() {
  const { api } = useAuth();
  const canManage = useStaffCan(MANAGE);
  const { data, error, loading, reload } = useAsync(() => api.get<LayoutView[]>('/api/operator/layouts'), []);
  const [creating, setCreating] = useState(false);
  const [view, setView] = useState<LayoutView | null>(null);
  return (
    <>
      <PageHeader title="Seat Layouts" subtitle="Design the seat plan once and reuse it for many buses. Saved layouts cannot be changed (bookings depend on them) – create a new one instead."
        actions={canManage && <button className="btn btn-primary" onClick={() => setCreating(true)}>New layout</button>} />
      {creating ? <LayoutEditor onClose={() => setCreating(false)} onSaved={() => { setCreating(false); reload(); }} /> : (
        <div className="card">
          <DataTable<LayoutView> rows={data} loading={loading} error={error} onRetry={reload} caption="Seat layouts" rowKey={(l) => l.layout.id} emptyText="No layouts yet"
            columns={[
              { key: 'name', header: 'Layout', render: (l) => <b>{l.layout.name}</b> },
              { key: 'seats', header: 'Seats', render: (l) => l.seats.length },
              { key: 'decks', header: 'Decks', render: (l) => new Set(l.seats.map((s) => s.deck)).size },
              { key: 'ladies', header: 'Ladies seats', render: (l) => l.seats.filter((s) => s.ladiesOnly).length },
              { key: 'act', header: '', render: (l) => <button className="btn btn-sm" onClick={() => setView(l)}>View</button> },
            ]} />
        </div>
      )}
      {view && (
        <Modal title={view.layout.name} onClose={() => setView(null)}>
          <SeatMap seats={view.seats as EditorSeat[]} readOnly />
        </Modal>
      )}
    </>
  );
}

const copyPlan = (p: BusPlan): BusPlan => ({ ...p, decks: p.decks.map((d) => ({ ...d })) });
const SIDE_COUNTS = [{ value: '1', label: '1 seat' }, { value: '2', label: '2 seats' }, { value: '3', label: '3 seats' }];

/** Plain words for a deck plan, e.g. "Lower deck: 1 sleeper | walkway | 2 seaters". */
export function describeDeck(d: DeckPlan): string {
  const kind = (k: SeatKind, n: number) => n + ' ' + (k === 'SLEEPER' ? 'sleeper' : k === 'SEMI_SLEEPER' ? 'semi-sleeper' : 'seater') + (n > 1 ? 's' : '');
  return `${kind(d.leftKind, d.left)} | walkway | ${kind(d.rightKind, d.right)}`;
}

function LayoutEditor({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [name, setName] = useState('');
  const [busType, setBusType] = useState(BUS_TYPES[0].id);
  const [plan, setPlan] = useState<BusPlan>(copyPlan(BUS_TYPES[0].plan));
  const [seats, setSeats] = useState<EditorSeat[]>([]);
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const chooseType = (id: string) => {
    setBusType(id);
    const t = BUS_TYPES.find((x) => x.id === id);
    if (t) setPlan(copyPlan(t.plan));
  };
  const setDeck = (i: number, patch: Partial<DeckPlan>) => { setBusType('CUSTOM'); setPlan({ ...plan, decks: plan.decks.map((d, j) => (j === i ? { ...d, ...patch } : d)) }); };
  const setDecks = (v: string) => {
    setBusType('CUSTOM');
    const lower = { ...plan.decks[0], deck: 'LOWER' as const };
    setPlan({ ...plan, decks: v === 'BOTH' ? [lower, { ...(plan.decks[1] ?? lower), deck: 'UPPER' }] : [lower] });
  };
  const generate = () => {
    const len = Number(plan.length);
    if (!(len >= 2 && len <= 20)) { setErrs(['Bus length must be 2 to 20 seat rows']); return; }
    const built = buildBusLayout({ ...plan, length: len });
    if (built.length > 80) { setErrs([`This makes ${built.length} seats; a layout can have at most 80. Make the bus shorter.`]); return; }
    setErrs([]);
    setSeats(built);
    if (!name.trim()) setName(BUS_TYPES.find((t) => t.id === busType)?.label.replace(/ \(.*\)$/, '') + ' ' + built.length);
  };
  const save = async () => {
    const e = validateLayout(seats);
    if (!name.trim()) e.unshift('Layout name is required');
    setErrs(e);
    if (e.length) return;
    setBusy(true);
    try { await api.post('/api/operator/layouts', { name: name.trim(), seats: seats.map(toSeatSpec) }); toast('Layout saved'); onSaved(); }
    catch (x) { setErrs([errorText(x)]); }
    finally { setBusy(false); }
  };
  return (
    <div className="card card-pad stack">
      <h2>New seat layout</h2>
      <div className="form-grid">
        <SelectField label="Bus type" value={busType} onChange={chooseType}
          options={[...BUS_TYPES.map((t) => ({ value: t.id, label: t.label })), { value: 'CUSTOM', label: 'Custom (choose below)' }]} />
        <TextField label="Bus length (seat rows)" type="number" value={String(plan.length)} onChange={(v) => { setBusType('CUSTOM'); setPlan({ ...plan, length: Number(v) }); }} min={2} max={20} />
        <SelectField label="Decks" value={plan.decks.length > 1 ? 'BOTH' : 'LOWER'} onChange={setDecks}
          options={[{ value: 'LOWER', label: 'Single deck' }, { value: 'BOTH', label: 'Lower + upper' }]} />
        <label className="check" style={{ alignSelf: 'end' }}><input type="checkbox" checked={plan.backRow}
          onChange={(e) => { setBusType('CUSTOM'); setPlan({ ...plan, backRow: e.target.checked }); }} />Full back row (seat in the walkway)</label>
      </div>
      {plan.decks.map((d, i) => (
        <fieldset key={d.deck} className="card card-pad" style={{ border: '1px solid var(--border)' }}>
          <legend className="small"><b>{d.deck === 'UPPER' ? 'Upper deck' : plan.decks.length > 1 ? 'Lower deck' : 'Seats'}</b> · {describeDeck(d)}</legend>
          <div className="form-grid">
            <SelectField label="Left of walkway" value={String(d.left)} onChange={(v) => setDeck(i, { left: Number(v) })} options={SIDE_COUNTS} />
            <SelectField label="Left seat type" value={d.leftKind} onChange={(v) => setDeck(i, { leftKind: v as SeatKind })} options={SEAT_TYPES} />
            <SelectField label="Right of walkway" value={String(d.right)} onChange={(v) => setDeck(i, { right: Number(v) })} options={SIDE_COUNTS} />
            <SelectField label="Right seat type" value={d.rightKind} onChange={(v) => setDeck(i, { rightKind: v as SeatKind })} options={SEAT_TYPES} />
          </div>
        </fieldset>
      ))}
      <div className="row"><button className="btn" onClick={generate}>Generate seats</button>
        <span className="small muted">A sleeper berth is two seat rows long. After generating, click a seat to rename it, change its type, mark it for ladies or remove it; click an empty place to add a seat.</span></div>
      {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((e) => <div key={e}>{e}</div>)}</div>}
      <TextField label="Layout name *" value={name} onChange={setName} placeholder="e.g. 2+1 Sleeper 36" />
      {seats.length > 0 ? <SeatMap seats={seats} onChange={setSeats} /> : <EmptyState title="No seats yet" text="Choose the bus type and press Generate seats." />}
      <div className="row" style={{ justifyContent: 'flex-end' }}>
        <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Saving…' : `Save layout (${seats.length} seats)`}</button>
      </div>
    </div>
  );
}

// ---------------- Routes & stops ----------------

const inIndia = (lat: number, lng: number) => lat >= 6 && lat <= 37.6 && lng >= 68 && lng <= 97.5;
interface StopDraft { name: string; address: string; latitude: string; longitude: string; stopType: 'BOARDING' | 'DROPPING'; minutesFromStart: string }
const emptyStop = (t: StopDraft['stopType'], m: string): StopDraft => ({ name: '', address: '', latitude: '', longitude: '', stopType: t, minutesFromStart: m });

/** "17.385, 78.4867", or a Google Maps / OpenStreetMap link, to { lat, lng }. Null when no place is found. */
export function parseLocation(text: string): { lat: string; lng: string } | null {
  const t = decodeURIComponent(text.trim());
  const pats = [/@(-?\d{1,2}\.\d+),\s*(-?\d{1,3}\.\d+)/, /[?&](?:q|query|ll|center|destination)=(-?\d{1,2}\.\d+),\s*(-?\d{1,3}\.\d+)/,
    /!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)/, /#map=\d+\/(-?\d{1,2}\.\d+)\/(-?\d{1,3}\.\d+)/, /^(-?\d{1,2}(?:\.\d+)?)\s*[,\s]\s*(-?\d{1,3}(?:\.\d+)?)$/];
  for (const p of pats) {
    const m = t.match(p);
    if (m && Math.abs(Number(m[1])) <= 90 && Math.abs(Number(m[2])) <= 180) return { lat: m[1], lng: m[2] };
  }
  return null;
}

/** Minutes after the start for a clock time, counting forward past midnight from the previous stop. */
export function minutesAfterStart(start: string, time: string, notBefore = 0): number | null {
  const toMin = (x: string) => { const m = /^(\d{1,2}):(\d{2})$/.exec(x); return m ? Number(m[1]) * 60 + Number(m[2]) : null; };
  const a = toMin(start), b = toMin(time);
  if (a === null || b === null) return null;
  let d = b - a;
  while (d < notBefore) d += 24 * 60;
  return d;
}

/** Clock time of a stop for a start time, e.g. start 22:00 + 150 minutes = "00:30 (next day)". */
export function clockAfter(start: string, minutes: number): string {
  const m = /^(\d{1,2}):(\d{2})$/.exec(start);
  if (!m) return '';
  const total = Number(m[1]) * 60 + Number(m[2]) + minutes;
  const day = Math.floor(total / 1440), mm = ((total % 1440) + 1440) % 1440;
  return `${String(Math.floor(mm / 60)).padStart(2, '0')}:${String(mm % 60).padStart(2, '0')}` + (day > 0 ? (day === 1 ? ' (next day)' : ` (day ${day + 1})`) : '');
}

export const hoursMinutes = (min: number) => `${Math.floor(min / 60)} h ${min % 60} min`;

/** Checks a new route before it is sent. Returns a list of problems. */
export function checkRoute(r: { fromCityId: string; toCityId: string; distanceKm: string; durationMinutes: string; stops: StopDraft[] }): string[] {
  const e: string[] = [];
  if (!r.fromCityId || !r.toCityId) e.push('Choose both cities');
  else if (r.fromCityId === r.toCityId) e.push('From and to cities must be different');
  if (!(Number(r.distanceKm) > 0)) e.push('Distance must be more than 0 km');
  if (!(Number(r.durationMinutes) > 0)) e.push('Duration must be more than 0 minutes');
  if (!r.stops.some((s) => s.stopType === 'BOARDING')) e.push('Add at least one boarding point');
  if (!r.stops.some((s) => s.stopType === 'DROPPING')) e.push('Add at least one dropping point');
  r.stops.forEach((s, i) => {
    if (!s.name.trim()) e.push(`Stop ${i + 1}: name is required`);
    const m = Number(s.minutesFromStart);
    if (s.minutesFromStart === '' || isNaN(m) || m < 0) e.push(`Stop ${i + 1}: minutes from start must be 0 or more`);
    if ((s.latitude && isNaN(Number(s.latitude))) || (s.longitude && isNaN(Number(s.longitude)))) e.push(`Stop ${i + 1}: location must be numbers`);
    else if ((s.latitude || s.longitude) && !inIndia(Number(s.latitude), Number(s.longitude))) e.push(`Stop ${i + 1}: location must be in India (latitude 6 to 37.6, longitude 68 to 97.5)`);
  });
  return e;
}

export function RoutesPage() {
  const { api } = useAuth();
  const canManage = useStaffCan(MANAGE);
  const { data: cities } = useCities();
  const { data, error, loading, reload } = useAsync(() => api.get<RouteView[]>('/api/operator/routes'), []);
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState<RouteView | null>(null);
  return (
    <>
      <PageHeader title="Routes & Stops" subtitle="A route has boarding points (start city) and dropping points (end city) with minutes from the start."
        actions={canManage && <button className="btn btn-primary" onClick={() => setCreating(true)}>New route</button>} />
      <div className="card">
        <DataTable<RouteView> rows={data} loading={loading} error={error} onRetry={reload} caption="Routes" rowKey={(r) => r.route.id} emptyText="No routes yet"
          columns={[
            { key: 'route', header: 'Route', render: (r) => <b>{routeLabel(r.route, cities)}</b> },
            { key: 'km', header: 'Distance', render: (r) => r.route.distanceKm + ' km' },
            { key: 'dur', header: 'Duration', render: (r) => Math.floor(r.route.durationMinutes / 60) + 'h ' + (r.route.durationMinutes % 60) + 'm' },
            { key: 'b', header: 'Boarding', render: (r) => r.stops.filter((s) => s.stopType === 'BOARDING').length },
            { key: 'd', header: 'Dropping', render: (r) => r.stops.filter((s) => s.stopType === 'DROPPING').length },
            { key: 'active', header: 'Active', render: (r) => <BoolBadge value={r.route.active} /> },
            { key: 'act', header: '', render: (r) => <div className="row" style={{ gap: 4 }}>
              <button className="btn btn-sm" onClick={() => setOpen(r)}>Stops</button>
              {canManage && <ActionButton label={r.route.active ? 'Turn off' : 'Turn on'} danger={r.route.active} title={r.route.active ? 'Turn this route off' : 'Turn this route on'}
                description={r.route.active ? 'No new trips can be added on this route. Trips already scheduled stay as they are.' : 'New trips can be added on this route again.'}
                run={(reason) => api.put(`/api/operator/routes/${r.route.id}/active`, { active: !r.route.active, reason })} onDone={reload} />}
            </div> },
          ]} />
      </div>
      {open && (
        <Modal title={routeLabel(open.route, cities)} onClose={() => setOpen(null)}>
          <DataTable<RouteStop> rows={open.stops} rowKey={(s) => s.id} caption="Stops"
            columns={[
              { key: 'stopType', header: 'Type', render: (s) => <span className={'badge ' + (s.stopType === 'BOARDING' ? 'badge-ok' : 'badge-info')}>{s.stopType}</span> },
              { key: 'name', header: 'Stop' }, { key: 'address', header: 'Address' },
              { key: 'm', header: 'Time after start', render: (s) => hoursMinutes(s.minutesFromStart) },
            ]} />
        </Modal>
      )}
      {creating && <RouteForm cities={cities ?? []} onClose={() => setCreating(false)} onSaved={() => { setCreating(false); reload(); }} />}
    </>
  );
}

function RouteForm({ cities, onClose, onSaved }: { cities: City[]; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [f, setF] = useState({ fromCityId: '', toCityId: '', distanceKm: '', hours: '', minutes: '' });
  const [start, setStart] = useState('');
  const [times, setTimes] = useState<string[]>(['', '']);
  const [stops, setStops] = useState<StopDraft[]>([emptyStop('BOARDING', '0'), emptyStop('DROPPING', '')]);
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [locating, setLocating] = useState<number | null>(null);
  const [fromPlace, setFromPlace] = useState<NewPlace | null>(null);
  const [toPlace, setToPlace] = useState<NewPlace | null>(null);
  const cityName = (id: string) => (id === NEW_FROM ? fromPlace?.name : id === NEW_TO ? toPlace?.name : cities.find((c) => String(c.id) === id)?.name) ?? '';
  const durationMinutes = (Number(f.hours) || 0) * 60 + (Number(f.minutes) || 0);
  const setStop = (i: number, patch: Partial<StopDraft>) => setStops(stops.map((s, j) => (j === i ? { ...s, ...patch } : s)));
  const setTime = (i: number, t: string) => {
    const nt = times.map((x, j) => (j === i ? t : x));
    setTimes(nt);
    const m = start ? minutesAfterStart(start, t) : null;
    if (m !== null) setStop(i, { minutesFromStart: String(m) });
  };
  const changeStart = (v: string) => {
    setStart(v);
    // Keep the minutes; show each stop's clock time for the new start.
    setTimes(stops.map((s) => (s.minutesFromStart === '' ? '' : clockAfter(v, Number(s.minutesFromStart)).slice(0, 5))));
  };
  const setLocationText = (i: number, which: 'latitude' | 'longitude', v: string) => {
    const loc = parseLocation(v);
    if (loc && (v.includes(',') || v.includes('/') || v.includes(' '))) setStop(i, { latitude: loc.lat, longitude: loc.lng });
    else setStop(i, { [which]: v } as Partial<StopDraft>);
  };
  const mapSearch = (s: StopDraft) => {
    const q = s.latitude && s.longitude ? `${s.latitude},${s.longitude}` : [s.name, s.address, cityName(s.stopType === 'BOARDING' ? f.fromCityId : f.toCityId)].filter(Boolean).join(', ');
    return 'https://www.google.com/maps/search/?api=1&query=' + encodeURIComponent(q || 'bus stand');
  };
  const locateMe = (i: number) => {
    if (!navigator.geolocation) { setErrs(['This browser cannot share your location. Paste the location from Google Maps instead.']); return; }
    setLocating(i);
    navigator.geolocation.getCurrentPosition(
      (p) => { setStop(i, { latitude: p.coords.latitude.toFixed(6), longitude: p.coords.longitude.toFixed(6) }); setLocating(null); },
      () => { setErrs(['Location not shared. Allow location for this site, or paste the location from Google Maps.']); setLocating(null); },
      { enableHighAccuracy: true, timeout: 15000 });
  };
  const save = async () => {
    const e = checkRoute({ ...f, durationMinutes: String(durationMinutes), stops });
    setErrs(e);
    if (e.length) return;
    setBusy(true);
    try {
      // A town or village that is not a RideBooking city yet is added first (located at its stop when the stop has a map location).
      const resolve = async (id: string, p: NewPlace | null, type: 'BOARDING' | 'DROPPING') => {
        if (id !== NEW_FROM && id !== NEW_TO) return Number(id);
        if (!p) throw new Error('Choose the town or village');
        const st = stops.find((s) => s.stopType === type && s.latitude && s.longitude);
        const body = { ...p, latitude: st ? Number(st.latitude) : p.latitude, longitude: st ? Number(st.longitude) : p.longitude };
        return (await api.post<{ id: number }>('/api/operator/places', body)).id;
      };
      const fromCityId = await resolve(f.fromCityId, fromPlace, 'BOARDING');
      const toCityId = await resolve(f.toCityId, toPlace, 'DROPPING');
      await api.post('/api/operator/routes', {
        fromCityId, toCityId, distanceKm: Math.round(Number(f.distanceKm)), durationMinutes,
        stops: stops.map((s) => ({ name: s.name.trim(), address: s.address.trim() || null, stopType: s.stopType, minutesFromStart: Number(s.minutesFromStart),
          latitude: s.latitude ? Number(s.latitude) : null, longitude: s.longitude ? Number(s.longitude) : null })),
      });
      toast('Route saved');
      onSaved();
    } catch (x) { setErrs([errorText(x)]); } finally { setBusy(false); }
  };
  const addStop = (t: StopDraft['stopType']) => { setStops([...stops, emptyStop(t, t === 'BOARDING' ? '0' : '')]); setTimes([...times, t === 'BOARDING' ? start : '']); };
  const removeStop = (i: number) => { setStops(stops.filter((_, j) => j !== i)); setTimes(times.filter((_, j) => j !== i)); };
  return (
    <Modal title="New route" onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Saving…' : 'Save route'}</button>
    </>}>
      <div className="stack">
        {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((e) => <div key={e}>{e}</div>)}</div>}
        <div className="alert alert-info small" style={{ margin: 0 }}>A route is the road and its stops, used again and again. The <b>travel date</b> and the
          <b> departure time</b> of each bus are set in <b>Trips &amp; Schedules</b>. Here, give the usual start time and the time at each stop.</div>
        <div className="form-grid">
          <PlaceField label="From *" cities={cities} value={f.fromCityId} onChange={(v) => setF((x) => ({ ...x, fromCityId: v }))} place={fromPlace} onPlace={setFromPlace} newKey={NEW_FROM} />
          <PlaceField label="To *" cities={cities} value={f.toCityId} onChange={(v) => setF((x) => ({ ...x, toCityId: v }))} place={toPlace} onPlace={setToPlace} newKey={NEW_TO} />
          <TextField label="Distance (km) *" type="number" value={f.distanceKm} onChange={(v) => setF({ ...f, distanceKm: v })} min={1} />
          <TextField label="Journey time: hours *" type="number" value={f.hours} onChange={(v) => setF({ ...f, hours: v })} min={0} max={72} />
          <TextField label="Journey time: minutes" type="number" value={f.minutes} onChange={(v) => setF({ ...f, minutes: v })} min={0} max={59} />
          <TextField label="Usual start time" type="time" value={start} onChange={changeStart} />
        </div>
        <h3>Stops</h3>
        {stops.map((s, i) => (
          <div key={i} className="form-grid" style={{ borderTop: '1px solid var(--border)', paddingTop: 8 }}>
            <SelectField label={`Stop ${i + 1} type`} value={s.stopType} onChange={(v) => setStop(i, { stopType: v as StopDraft['stopType'] })}
              options={[{ value: 'BOARDING', label: 'Boarding point' }, { value: 'DROPPING', label: 'Dropping point' }]} />
            <TextField label="Name *" value={s.name} onChange={(v) => setStop(i, { name: v })} />
            <TextField label="Address" value={s.address} onChange={(v) => setStop(i, { address: v })} />
            {start ? (
              <TextField label={`Time at this stop *${s.minutesFromStart !== '' ? ' (' + hoursMinutes(Number(s.minutesFromStart)) + ' after start)' : ''}`}
                type="time" value={times[i] ?? ''} onChange={(v) => setTime(i, v)} />
            ) : (
              <TextField label="Minutes after start *" type="number" value={s.minutesFromStart} onChange={(v) => setStop(i, { minutesFromStart: v })} min={0} />
            )}
            <TextField label="Latitude (or paste a Google Maps link)" value={s.latitude} onChange={(v) => setLocationText(i, 'latitude', v)} />
            <TextField label="Longitude" value={s.longitude} onChange={(v) => setLocationText(i, 'longitude', v)} />
            <div className="field" style={{ justifyContent: 'flex-end' }}>
              <div className="row" style={{ gap: 6 }}>
                <a className="btn btn-sm" href={mapSearch(s)} target="_blank" rel="noopener noreferrer">Open map</a>
                <button className="btn btn-sm" onClick={() => locateMe(i)} disabled={locating === i}>{locating === i ? 'Finding…' : 'Use my location'}</button>
                <button className="btn btn-sm btn-danger" onClick={() => removeStop(i)} disabled={stops.length <= 2}>Remove stop</button>
              </div>
            </div>
          </div>
        ))}
        <div className="small muted">Location: press <b>Open map</b>, find the stop in Google Maps, copy the link (Share → Copy link) or the numbers it shows
          (for example 17.3850, 78.4867) and paste them in Latitude. Both boxes fill in.</div>
        <div className="row">
          <button className="btn btn-sm" onClick={() => addStop('BOARDING')}>+ Boarding point</button>
          <button className="btn btn-sm" onClick={() => addStop('DROPPING')}>+ Dropping point</button>
        </div>
      </div>
    </Modal>
  );
}
