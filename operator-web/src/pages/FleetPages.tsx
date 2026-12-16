import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { MANAGE } from '../nav';
import { useStaffCan } from '../op';
import { BoolBadge, DataTable, EmptyState, Modal, PageHeader, SearchSelect, SelectField, TextField, errorText, useAsync, useToast } from '../ui/components';
import { ActionButton, FormButton, FormField, toValues } from '../ui/resource';
import { Deck, EditorSeat, SeatKind, SeatMap, generateLayout, toSeatSpec, validateLayout } from '../ui/SeatEditor';

export const AMENITIES = ['WIFI', 'CHARGING', 'WATER', 'BLANKET', 'READING_LIGHT', 'AC', 'TOILET', 'ENTERTAINMENT', 'GPS'];
const SEAT_TYPES = [{ value: 'SEATER', label: 'Seater' }, { value: 'SEMI_SLEEPER', label: 'Semi-sleeper' }, { value: 'SLEEPER', label: 'Sleeper' }];

export interface City { id: number; name: string; code: string }
export interface Bus { id: number; registrationNumber: string; name: string; ac: boolean; seatType: string; layoutId: number; amenities: string; gpsEnabled: boolean; active: boolean }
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
    ...AMENITIES.map((a): FormField => ({ name: 'am_' + a, label: a.replace('_', ' ').toLowerCase(), type: 'checkbox' })),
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
            { key: 'amenities', header: 'Amenities', render: (b) => <span className="small">{(b.amenities ?? '').split(',').filter(Boolean).join(', ') || '—'}</span> },
            { key: 'active', header: 'Active', render: (b) => <BoolBadge value={b.active} /> },
            { key: 'act', header: '', render: (b) => canManage && <FormButton label="Edit" small title={'Edit ' + b.registrationNumber} fields={fields}
              initial={initialOf(b)} onSubmit={(p) => api.put(`/api/operator/buses/${b.id}`, payload(p))} onDone={reload} /> },
          ]} />
      </div>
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

function LayoutEditor({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [name, setName] = useState('');
  const [rows, setRows] = useState('10');
  const [cols, setCols] = useState('5');
  const [aisle, setAisle] = useState('2');
  const [decks, setDecks] = useState('LOWER');
  const [kind, setKind] = useState<SeatKind>('SEATER');
  const [seats, setSeats] = useState<EditorSeat[]>([]);
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const generate = () => {
    const r = Number(rows), c = Number(cols), a = Number(aisle);
    if (!(r >= 1 && r <= 20 && c >= 2 && c <= 6 && a >= 0 && a < c)) { setErrs(['Rows 1–20, columns 2–6, aisle column inside the columns']); return; }
    setErrs([]);
    setSeats(generateLayout({ rows: r, cols: c, aisleCol: a, decks: (decks === 'BOTH' ? ['LOWER', 'UPPER'] : ['LOWER']) as Deck[], kind }));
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
        <TextField label="Layout name *" value={name} onChange={setName} placeholder="e.g. 2+1 Sleeper 30" />
        <TextField label="Rows" type="number" value={rows} onChange={setRows} min={1} max={20} />
        <TextField label="Columns (incl. aisle)" type="number" value={cols} onChange={setCols} min={2} max={6} />
        <TextField label="Aisle column (0 = first)" type="number" value={aisle} onChange={setAisle} min={0} max={5} />
        <SelectField label="Decks" value={decks} onChange={setDecks} options={[{ value: 'LOWER', label: 'Single deck' }, { value: 'BOTH', label: 'Lower + upper' }]} />
        <SelectField label="Seat type" value={kind} onChange={(v) => setKind(v as SeatKind)} options={SEAT_TYPES} />
      </div>
      <div className="row"><button className="btn" onClick={generate}>Generate seats</button><span className="small muted">Then click a seat to rename it, change type, mark ladies-only or remove it.</span></div>
      {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((e) => <div key={e}>{e}</div>)}</div>}
      {seats.length > 0 ? <SeatMap seats={seats} onChange={setSeats} /> : <EmptyState title="No seats yet" text="Choose the size and press Generate seats." />}
      <div className="row" style={{ justifyContent: 'flex-end' }}>
        <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
        <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Saving…' : `Save layout (${seats.length} seats)`}</button>
      </div>
    </div>
  );
}

// ---------------- Routes & stops ----------------

interface StopDraft { name: string; address: string; latitude: string; longitude: string; stopType: 'BOARDING' | 'DROPPING'; minutesFromStart: string }
const emptyStop = (t: StopDraft['stopType'], m: string): StopDraft => ({ name: '', address: '', latitude: '', longitude: '', stopType: t, minutesFromStart: m });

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
              { key: 'm', header: 'Minutes from start', render: (s) => s.minutesFromStart },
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
  const [f, setF] = useState({ fromCityId: '', toCityId: '', distanceKm: '', durationMinutes: '' });
  const [stops, setStops] = useState<StopDraft[]>([emptyStop('BOARDING', '0'), emptyStop('DROPPING', '')]);
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const cityOpts = [{ value: '', label: '— choose —' }, ...cities.map((c) => ({ value: String(c.id), label: c.name }))];
  const setStop = (i: number, patch: Partial<StopDraft>) => setStops(stops.map((s, j) => (j === i ? { ...s, ...patch } : s)));
  const save = async () => {
    const e = checkRoute({ ...f, stops });
    setErrs(e);
    if (e.length) return;
    setBusy(true);
    try {
      await api.post('/api/operator/routes', {
        fromCityId: Number(f.fromCityId), toCityId: Number(f.toCityId), distanceKm: Math.round(Number(f.distanceKm)), durationMinutes: Math.round(Number(f.durationMinutes)),
        stops: stops.map((s) => ({ name: s.name.trim(), address: s.address.trim() || null, stopType: s.stopType, minutesFromStart: Number(s.minutesFromStart),
          latitude: s.latitude ? Number(s.latitude) : null, longitude: s.longitude ? Number(s.longitude) : null })),
      });
      toast('Route saved');
      onSaved();
    } catch (x) { setErrs([errorText(x)]); } finally { setBusy(false); }
  };
  return (
    <Modal title="New route" onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Saving…' : 'Save route'}</button>
    </>}>
      <div className="stack">
        {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((e) => <div key={e}>{e}</div>)}</div>}
        <div className="form-grid">
          <SearchSelect label="From city *" value={f.fromCityId} onChange={(v) => setF({ ...f, fromCityId: v })} options={cityOpts} />
          <SearchSelect label="To city *" value={f.toCityId} onChange={(v) => setF({ ...f, toCityId: v })} options={cityOpts} />
          <TextField label="Distance (km) *" type="number" value={f.distanceKm} onChange={(v) => setF({ ...f, distanceKm: v })} min={1} />
          <TextField label="Duration (minutes) *" type="number" value={f.durationMinutes} onChange={(v) => setF({ ...f, durationMinutes: v })} min={1} />
        </div>
        <h3>Stops</h3>
        {stops.map((s, i) => (
          <div key={i} className="form-grid" style={{ borderTop: '1px solid var(--border)', paddingTop: 8 }}>
            <SelectField label={`Stop ${i + 1} type`} value={s.stopType} onChange={(v) => setStop(i, { stopType: v as StopDraft['stopType'] })}
              options={[{ value: 'BOARDING', label: 'Boarding point' }, { value: 'DROPPING', label: 'Dropping point' }]} />
            <TextField label="Name *" value={s.name} onChange={(v) => setStop(i, { name: v })} />
            <TextField label="Address" value={s.address} onChange={(v) => setStop(i, { address: v })} />
            <TextField label="Minutes from start *" type="number" value={s.minutesFromStart} onChange={(v) => setStop(i, { minutesFromStart: v })} min={0} />
            <TextField label="Latitude" value={s.latitude} onChange={(v) => setStop(i, { latitude: v })} />
            <TextField label="Longitude" value={s.longitude} onChange={(v) => setStop(i, { longitude: v })} />
            <div className="field" style={{ justifyContent: 'flex-end' }}>
              <button className="btn btn-sm btn-danger" onClick={() => setStops(stops.filter((_, j) => j !== i))} disabled={stops.length <= 2}>Remove stop</button>
            </div>
          </div>
        ))}
        <div className="row">
          <button className="btn btn-sm" onClick={() => setStops([...stops, emptyStop('BOARDING', '0')])}>+ Boarding point</button>
          <button className="btn btn-sm" onClick={() => setStops([...stops, emptyStop('DROPPING', '')])}>+ Dropping point</button>
        </div>
      </div>
    </Modal>
  );
}
