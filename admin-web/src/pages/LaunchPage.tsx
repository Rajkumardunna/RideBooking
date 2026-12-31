import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { BoolBadge, DataTable, ErrorState, LoadingState, PageHeader, dateOnly, money, useAsync } from '../ui/components';
import { ActionButton, FormButton, FormField } from '../ui/resource';
import type { Setting } from './SystemPages';

interface Offer { enabled: boolean; slots: number; taken: number; left: number; months: Record<string, number>; prices: Record<string, number>;
  counts: { registered: number; pending: number; rejected: number } }
interface Grant { id: number; kind: 'DRIVER' | 'BUS' | 'OPERATOR'; subjectId: number; name?: string; operatorName?: string; startAt: string; endAt: string }
export interface LaunchStatus { customerBooking: boolean; driver: Offer; bus: Offer; busCountBy: 'BUS' | 'OPERATOR'; latest: Grant[] }

const BOOKING = 'customer.booking.enabled';
const IMAGE_HINT = 'Upload a wide photo (1200 × 600, JPG/PNG, max 2 MB) or paste a link starting with https://. - = the built-in icon.';
const LABELS: [string, string, string][] = [
  ['launch.driver.enabled', 'Driver offer', 'OFF = no new driver gets it. Drivers who already have it keep it.'],
  ['launch.driver.slots', 'Driver offer: how many drivers', 'A spot is taken when the driver and a Bike, Auto or Cab are both approved.'],
  ['launch.driver.months.bike', 'Driver offer: free months, Bike', 'No subscription fee for these months. Changing it does not change offers already given.'],
  ['launch.driver.months.auto', 'Driver offer: free months, Auto', 'The same for Auto drivers.'],
  ['launch.driver.months.cab', 'Driver offer: free months, Car', 'The same for Car (Cab) drivers.'],
  ['driver.signup.vehicle_required', 'Driver sign-up: vehicle needed', 'ON = a driver must add a vehicle and upload its papers before submitting. OFF = the vehicle can be added later.'],
  ['launch.bus.enabled', 'Bus offer', 'OFF = no new bus gets it. Buses that already have it keep it.'],
  ['launch.bus.count_by', 'Bus offer: count by', 'Each bus = every bus takes one spot. Each company = one spot per bus company, and all its buses are free.'],
  ['launch.bus.slots', 'Bus offer: how many', 'A spot is taken when the operator is approved, or when an approved operator adds a new bus.'],
  ['launch.bus.months', 'Bus offer: free months', 'No monthly bus fee in these months.'],
  ['bus.subscription.monthly_fee', 'Monthly fee per bus', 'In rupees, taken in bus operator settlements, per day. Not charged in the free months. 0 = no fee.'],
  ['bus.subscription.from', 'Bus fee starts on', 'No bus fee for days before this date (year-month-day).'],
  ['localride.first_ride_free.enabled', 'First ride free (LocalRide)', 'ON = the first LocalRide of each customer is free. The driver gets no money for that ride and RideBooking pays nothing. Not for buses.'],
  ['localride.first_ride_free.max_amount', 'First ride free: most taken off', 'In rupees. 0 = the whole fare is free.'],
  ['localride.first_ride_free.text', 'First ride free: text for the customer', 'Shown with the price and on the ride.'],
  ['localride.first_ride_free.driver_text', 'First ride free: text for the driver', 'Shown before the driver accepts. {earn} = rupees the driver still gets.'],
  ['launch.counts.enabled', 'Show sign-up counts', 'ON = the sign-up pages show how many registered and how many are in process.'],
  ['launch.counts.rejected_enabled', 'Show rejected count', 'ON = the sign-up pages also show how many were rejected.'],
  ['launch.counts.text', 'Sign-up counts line', '{registered} = everyone who signed up, {pending} = papers not finished or waiting for approval.'],
  ['launch.counts.rejected', 'Rejected count text', 'Added to that line. {rejected} is the number.'],
  ['launch.page.title', 'Page heading', 'Shown while customer booking is off.'],
  ['launch.page.text', 'Page line', 'Under the heading.'],
  ['launch.driver.offer', 'Driver offer line', '{slots} and {left} are numbers of drivers; {bike}, {auto}, {cab} are the free months.'],
  ['launch.driver.price', 'Driver price line', '{bike}, {auto}, {cab} are the 30-day prices from Subscriptions. Change the prices there.'],
  ['launch.driver.text', 'Driver card text', 'What a driver needs. Always shown.'],
  ['launch.driver.image', 'Driver card photo', IMAGE_HINT],
  ['launch.bus.offer', 'Bus offer line', '{slots}, {months}, {left} are numbers; {who} becomes "buses" or "bus companies".'],
  ['launch.bus.price', 'Bus price line', '{price} is the monthly fee per bus.'],
  ['launch.bus.text', 'Bus card text', 'What a bus operator needs. Always shown.'],
  ['launch.bus.image', 'Bus card photo', IMAGE_HINT],
  ['launch.spots_left', 'Spots left counter', '{left} = spots still free.'],
  ['launch.booking_closed', 'Booking closed message', 'Shown when someone tries to book while customer booking is off.'],
];
const TYPES: Record<string, string> = { BIKE: 'Bike', AUTO: 'Auto', CAB: 'Car', BUS: 'Bus' };
const list = (m: Record<string, number>, f: (n: number) => string) => Object.entries(m).map(([k, v]) => <div key={k}>{TYPES[k] ?? k}: {f(Number(v))}</div>);
const LANGS = [{ id: '', name: 'English' }, { id: '.te', name: 'Telugu' }, { id: '.hi', name: 'Hindi' }];

/** Super Admin: customer booking on/off, the launch offer for the first drivers and bus companies, prices, counts and first ride free. */
export function LaunchPage() {
  const { api } = useAuth();
  const status = useAsync(() => api.get<LaunchStatus>('/api/admin/launch-offer'), []);
  const settings = useAsync(() => api.get<Setting[]>('/api/admin/settings?category=LAUNCH'), []);
  const [lang, setLang] = useState('');
  const reload = () => { status.reload(); settings.reload(); };
  const s = status.data;
  const byKey = new Map((settings.data ?? []).map((x) => [x.key, x]));
  // A text row shows the chosen language; numbers, switches and photos are the same in every language.
  const rows = LABELS.map(([key, label, hint]) => ({ setting: byKey.get(byKey.has(key + '.te') ? key + lang : key), text: byKey.has(key + '.te'), label, hint }))
    .filter((r): r is { setting: Setting; text: boolean; label: string; hint: string } => !!r.setting);
  const field = (r: (typeof rows)[number]): FormField => {
    const base = { name: 'value', label: r.label, required: true, hint: r.hint };
    if (r.setting.valueType === 'BOOLEAN') return { ...base, type: 'select', options: [{ value: 'true', label: 'ON' }, { value: 'false', label: 'OFF' }] };
    if (r.setting.key === 'launch.bus.count_by') return { ...base, type: 'select', options: [{ value: 'BUS', label: 'Each bus' }, { value: 'OPERATOR', label: 'Each bus company' }] };
    if (r.setting.key.endsWith('.image')) {
      return { ...base, type: 'image', upload: (f) => api.upload<{ url: string }>('/api/ads/images', f).then((x) => x.url), preview: (u) => (u === '-' ? '' : api.abs(u)) };
    }
    return base;
  };
  const show = (x: Setting) => {
    if (x.valueType === 'BOOLEAN') return <BoolBadge value={x.value === 'true'} yes="ON" no="OFF" />;
    if (x.key === 'launch.bus.count_by') return x.value === 'OPERATOR' ? 'Each bus company' : 'Each bus';
    if (x.key.endsWith('.image') && x.value !== '-') return <img src={api.abs(x.value)} alt="" style={{ width: 160, height: 80, objectFit: 'cover', borderRadius: 8 }} />;
    return x.value;
  };
  const on = s?.customerBooking !== false;
  return (
    <>
      <PageHeader title="Launch offer" subtitle="Open or close customer booking, set the free months and prices, and see how many signed up. Changes work at once, without a new app." />
      {status.error ? <div className="card"><ErrorState error={status.error} onRetry={status.reload} /></div> : !s ? <div className="card"><LoadingState /></div> : (
        <>
          <section className="card" style={{ marginBottom: 16 }} aria-label="Customer booking switch">
            <div className="card-head filters">
              <div style={{ flex: 1, minWidth: 220 }}>
                <b>Customer booking</b> <BoolBadge value={on} yes="ON" no="OFF" />
                <div className="small muted">{on
                  ? 'Customers can search and book on the app and website.'
                  : 'The app and website show only Driver sign-up and Bus operator sign-up. New bookings are refused.'}</div>
              </div>
              <ActionButton small={false} danger={on} label={on ? 'Turn off customer booking' : 'Turn on customer booking'}
                description={on
                  ? 'Customers can no longer search, book or create a customer account. Tickets already booked still work: customers can open, pay for and cancel them.'
                  : 'Customers can search and book again on the app and website.'}
                run={(reason) => api.put(`/api/admin/settings/${BOOKING}`, { value: String(!on), reason })} onDone={reload} />
            </div>
          </section>
          <div className="card" style={{ marginBottom: 16 }}>
            <DataTable rows={[{ id: 'Drivers', o: s.driver }, { id: s.busCountBy === 'OPERATOR' ? 'Bus companies' : 'Buses', o: s.bus }]} rowKey={(r) => r.id} caption="Spots"
              columns={[
                { key: 'who', header: 'Offer for', render: (r) => <b>{r.id}</b> },
                { key: 'on', header: 'Offer', render: (r) => <BoolBadge value={r.o.enabled} yes="ON" no="OFF" /> },
                { key: 'months', header: 'Free months', render: (r) => list(r.o.months, String) },
                { key: 'price', header: 'Monthly price', render: (r) => <>{list(r.o.prices, money)}{r.id === 'Drivers' && <div className="small muted">Change in Subscriptions</div>}</> },
                { key: 'reg', header: 'Registered', render: (r) => String(r.o.counts.registered) },
                { key: 'pen', header: 'In process', render: (r) => String(r.o.counts.pending) },
                { key: 'rej', header: 'Rejected', render: (r) => String(r.o.counts.rejected) },
                { key: 'taken', header: 'Taken', render: (r) => `${r.o.taken} of ${r.o.slots}` },
                { key: 'left', header: 'Spots left', render: (r) => <b>{r.o.left}</b> },
              ]} />
          </div>
        </>
      )}
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="card-head filters" role="group" aria-label="Language of the texts">
          <span className="small muted">Texts in:</span>
          {LANGS.map((l) => <button key={l.id} type="button" aria-pressed={lang === l.id} className={'btn btn-sm' + (lang === l.id ? ' btn-primary' : '')} onClick={() => setLang(l.id)}>{l.name}</button>)}
          {lang && <span className="small muted">Write - to show the English text instead.</span>}
        </div>
        <DataTable rows={rows} loading={settings.loading} error={settings.error} onRetry={settings.reload} rowKey={(r) => r.setting.key} caption="Launch offer settings"
          columns={[
            { key: 'k', header: 'Setting', render: (r) => <div><b>{r.label}</b><div className="small muted">{r.hint}</div></div> },
            { key: 'v', header: 'Value', render: (r) => show(r.setting) },
            { key: 'act', header: '', render: (r) => <FormButton label="Change" small title={r.label} fields={[field(r)]} reason initial={{ value: r.setting.value }}
              onSubmit={(v, reason) => api.put(`/api/admin/settings/${r.setting.key}`, { value: String(v.value), reason })} onDone={reload} /> },
          ]} />
      </div>
      <h2 className="section-title">Who has the offer (newest 100)</h2>
      <div className="card">
        <DataTable<Grant> rows={s?.latest} loading={status.loading} error={status.error} onRetry={status.reload} rowKey={(g) => g.id} caption="Offers given" emptyText="Nobody yet"
          columns={[
            { key: 'kind', header: 'Type', render: (g) => ({ DRIVER: 'Driver', BUS: 'Bus', OPERATOR: 'Bus company' })[g.kind] },
            { key: 'name', header: 'Name', render: (g) => <><b>{g.name ?? '#' + g.subjectId}</b>{g.kind === 'BUS' && g.operatorName && <div className="small muted">{g.operatorName}</div>}</> },
            { key: 'from', header: 'Free from', render: (g) => dateOnly(g.startAt) },
            { key: 'to', header: 'Free until', render: (g) => dateOnly(g.endAt) },
          ]} />
      </div>
    </>
  );
}
