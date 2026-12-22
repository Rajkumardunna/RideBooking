import { useEffect, useState } from 'react';
import { Check, Modal, SearchSelect, SelectField, TextArea, TextField, errorText, useToast } from '../ui/components';
import {
  DistrictVillages, INDIA, LocationData, Option, citiesOf, countryOptions, districtsOf, findPlace, loadLocations, loadVillages, mandalsOf,
  stateOptions, suggestCode, villagesOf, withCurrent,
} from '../lib/locations';

export interface CityValues {
  country?: string; state?: string; district?: string; subDistrict?: string; village?: string; name?: string; code?: string; latitude?: number | string; longitude?: number | string;
  defaultLanguage?: string; active?: boolean; popular?: boolean; busEnabled?: boolean; friendlyRideEnabled?: boolean; localRideEnabled?: boolean;
}

const LANGS = [{ value: 'en', label: 'English' }, { value: 'te', label: 'Telugu' }, { value: 'hi', label: 'Hindi' }];
const OTHER = '__other__';
const SEP = '\u0001';
const FLAGS: [keyof CityValues, string][] = [
  ['active', 'City active'], ['popular', 'Popular (shown first)'], ['busEnabled', 'BookTheBus on'],
  ['friendlyRideEnabled', 'FriendlyRide on'], ['localRideEnabled', 'LocalRide on'],
];

type V = Record<string, string | boolean>;

function initialValues(c?: CityValues): V {
  const v: V = {
    country: c?.country || INDIA, state: c?.state ?? '', district: c?.district ?? '', subDistrict: c?.subDistrict ?? '', village: c?.village ?? '', name: c?.name ?? '', code: c?.code ?? '',
    latitude: c?.latitude != null ? String(c.latitude) : '', longitude: c?.longitude != null ? String(c.longitude) : '',
    defaultLanguage: c?.defaultLanguage ?? 'en',
  };
  for (const [k] of FLAGS) v[k] = !!c?.[k];
  if (!c) Object.assign(v, { active: true, busEnabled: true, friendlyRideEnabled: true });
  return v;
}

/** Validates the form; district is required when adding a city in India (lists exist there). */
export function validateCity(v: V, isNew: boolean, why: string): Record<string, string> {
  const e: Record<string, string> = {};
  const s = (k: string) => String(v[k] ?? '').trim();
  if (!s('country')) e.country = 'Country is required';
  if (!s('state')) e.state = 'State is required';
  if (isNew && s('country') === INDIA && !s('district')) e.district = 'District is required';
  if (!s('name')) e.name = 'City name is required';
  if (!/^[A-Za-z]{2,10}$/.test(s('code'))) e.code = s('code') ? '2–10 letters' : 'Code is required';
  for (const [k, lim, label] of [['latitude', 90, 'Latitude'], ['longitude', 180, 'Longitude']] as const) {
    const n = Number(s(k));
    if (!s(k)) e[k] = label + ' is required';
    else if (isNaN(n) || n < -lim || n > lim) e[k] = `Between -${lim} and ${lim}`;
  }
  if (why.trim().length < 3) e.__reason = 'Please write a reason (at least 3 characters)';
  return e;
}

export function cityPayload(v: V): Record<string, unknown> {
  const s = (k: string) => String(v[k] ?? '').trim();
  const out: Record<string, unknown> = {
    country: s('country'), state: s('state'), district: s('district'), subDistrict: s('subDistrict'), village: s('village'), name: s('name'), code: s('code').toUpperCase(),
    latitude: Number(s('latitude')), longitude: Number(s('longitude')), defaultLanguage: s('defaultLanguage') || 'en',
  };
  for (const [k] of FLAGS) out[k] = !!v[k];
  return out;
}

/**
 * Add / edit city: Country, State and District are picked from lists, and City name from the cities of that state
 * (choosing one fills latitude and longitude). "Other" allows a name that is not in the list. Saved values that are
 * not in the lists (older cities) stay selectable, so existing cities still load and save.
 */
export function CityFormModal({ title, city, onClose, onSubmit }: {
  title: string; city?: CityValues; onClose: () => void; onSubmit: (payload: Record<string, unknown>, reason: string) => Promise<unknown>;
}) {
  const isNew = !city;
  const [data, setData] = useState<LocationData | null>(null);
  const [loadErr, setLoadErr] = useState(false);
  const [v, setV] = useState<V>(() => initialValues(city));
  const [typedName, setTypedName] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [why, setWhy] = useState('');
  const [busy, setBusy] = useState(false);
  const [formErr, setFormErr] = useState('');
  const toast = useToast();

  useEffect(() => { loadLocations().then(setData, () => setLoadErr(true)); }, []);

  const india = String(v.country) === INDIA && !!data;
  const state = String(v.state);
  const districts = data ? districtsOf(data, state) : [];
  const cities = data ? citiesOf(data, state) : [];
  const districtCode = findPlace(districts, String(v.district))?.[3];
  const [villages, setVillages] = useState<DistrictVillages | null>(null);
  const [villagesLoading, setVillagesLoading] = useState(false);

  // Mandal / Village lists: one small file per district, downloaded only when the district is chosen.
  useEffect(() => {
    let alive = true;
    setVillages(null);
    if (!india || !districtCode) { setVillagesLoading(false); return; }
    setVillagesLoading(true);
    loadVillages(districtCode).then((x) => { if (alive) { setVillages(x); setVillagesLoading(false); } });
    return () => { alive = false; };
  }, [india, districtCode]);

  // Existing city with no district yet: pre-select the district of the same name (e.g. Hyderabad).
  useEffect(() => {
    if (!data || v.district || String(v.country) !== INDIA) return;
    const d = findPlace(districtsOf(data, state), String(v.name));
    if (d) setV((x) => ({ ...x, district: d[0] }));
  }, [data]); // eslint-disable-line react-hooks/exhaustive-deps

  const set = (patch: V) => setV((x) => ({ ...x, ...patch }));

  const pickCountry = (c: string) => set({ country: c, state: '', district: '', subDistrict: '', village: '', name: '' });
  const pickState = (s: string) => { setTypedName(false); set({ state: s, district: '', subDistrict: '', village: '', name: '' }); };
  const pickCity = (n: string) => {
    if (n === OTHER) { setTypedName(true); set({ name: '' }); return; }
    setTypedName(false);
    const p = findPlace(cities, n);
    const patch: V = { name: n };
    if (p && p[1] != null && p[2] != null) { patch.latitude = String(p[1]); patch.longitude = String(p[2]); }
    if (!v.district) { const d = findPlace(districts, n); if (d) patch.district = d[0]; }
    if (!String(v.code).trim()) patch.code = suggestCode(n);
    set(patch);
  };
  const pickDistrict = (n: string) => {
    const patch: V = { district: n };
    if (n !== v.district) { patch.subDistrict = ''; patch.village = ''; }
    const d = findPlace(districts, n);
    // Fill the map point from the district only while no city point is known yet.
    if (d && d[1] != null && !String(v.latitude).trim()) { patch.latitude = String(d[1]); patch.longitude = String(d[2]); }
    set(patch);
  };

  const pickMandal = (m: string) => {
    const patch: V = { subDistrict: m };
    if (v.village && !villagesOf(villages, m).some((x) => x.village === v.village)) patch.village = '';
    set(patch);
  };
  // Choosing a village also fills its mandal, and the City name / code when they are still empty (or came from
  // the previous village). LGD has no map point for villages, so latitude/longitude stay as they are.
  const pickVillage = (key: string) => {
    if (!key) { set({ village: '' }); return; }
    const [village, mandal] = key.split(SEP);
    const patch: V = { village, subDistrict: mandal || String(v.subDistrict) };
    const name = String(v.name).trim();
    if (!name || name === v.village) {
      patch.name = village; setTypedName(false);
      if (!String(v.code).trim() || String(v.code) === suggestCode(String(v.village))) patch.code = suggestCode(village);
    }
    set(patch);
  };

  const submit = async () => {
    const errs = validateCity(v, isNew, why);
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setBusy(true); setFormErr('');
    try { await onSubmit(cityPayload(v), why.trim()); toast('Saved'); onClose(); }
    catch (e) { setFormErr(errorText(e)); }
    finally { setBusy(false); }
  };

  const choose = (opts: Option[], current: string, ph = '— choose —') => [{ value: '', label: ph }, ...withCurrent(opts, current)];
  const name = String(v.name);
  const cityOpts: Option[] = cities.map(([n]) => ({ value: n, label: n }));
  const nameInList = !!findPlace(cities, name);
  const mandal = String(v.subDistrict);
  const village = String(v.village);
  const mandalOpts = mandalsOf(villages).map((m) => ({ value: m, label: m }));
  const villageRows = villagesOf(villages, mandal);
  const villageOpts = villageRows.map((r) => ({ value: r.village + SEP + r.mandal, label: mandal ? r.village : `${r.village} (${r.mandal})` }));
  const villageValue = village ? village + SEP + (villageRows.find((r) => r.village === village)?.mandal ?? mandal) : '';
  if (village && !villageOpts.some((o) => o.value === villageValue)) villageOpts.unshift({ value: villageValue, label: village + ' (saved value)' });
  const listHint = !districtCode ? undefined : villagesLoading ? 'Loading mandals and villages…' : villages ? undefined : 'No village list for this district. Leave empty.';
  // A village picked as the City name is shown as such (it is not in the cities list).
  const cityChoices = name && name === village && !nameInList ? [{ value: name, label: name + ' (village)' }, ...cityOpts] : cityOpts;

  return (
    <Modal title={title} onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={submit} disabled={busy}>{busy ? 'Saving…' : 'Save'}</button>
    </>}>
      <div className="stack">
        {formErr && <div className="alert alert-bad" role="alert">{formErr}</div>}
        {loadErr && <div className="alert alert-bad" role="alert">Could not load the location lists. You can still type the names.</div>}
        <div className="form-grid">
          {data
            ? <SearchSelect label="Country *" value={String(v.country)} onChange={pickCountry} options={withCurrent(countryOptions(data), String(v.country))} error={errors.country} />
            : <TextField label="Country *" value={String(v.country)} onChange={(x) => set({ country: x })} error={errors.country} hint={loadErr ? undefined : 'Loading lists…'} />}
          {india
            ? <SearchSelect label="State / UT *" value={state} onChange={pickState} options={choose(stateOptions(data!), state)} error={errors.state} />
            : <TextField label="State *" value={state} onChange={(x) => set({ state: x })} error={errors.state} />}
          {india
            ? <SearchSelect label={'District' + (isNew ? ' *' : '')} value={String(v.district)} onChange={pickDistrict} disabled={!state}
                options={choose(districts.map(([n]) => ({ value: n, label: n })), String(v.district), state ? 'Type to search…' : 'Choose a state first')} error={errors.district} />
            : <TextField label="District" value={String(v.district)} onChange={(x) => set({ district: x })} error={errors.district} />}
          {india
            ? <SearchSelect label="Mandal / Tehsil" value={mandal} onChange={pickMandal} disabled={!districtCode || !villages} clearable
                options={withCurrent(mandalOpts, mandal)} placeholder={districtCode ? 'Type to search (optional)' : 'Choose a district first'} hint={listHint} />
            : <TextField label="Mandal / Tehsil" value={mandal} onChange={(x) => set({ subDistrict: x })} />}
          {india
            ? <SearchSelect label="Village" value={villageValue} onChange={pickVillage} disabled={!districtCode || !villages} clearable
                options={villageOpts} placeholder={districtCode ? 'Type to search (optional)' : 'Choose a district first'}
                hint={village ? 'Villages have no map point in the list: check latitude and longitude.' : villages ? `${villageRows.length} villages${mandal ? ' in ' + mandal : ''}` : undefined} />
            : <TextField label="Village" value={village} onChange={(x) => set({ village: x })} />}
          {india && !typedName
            ? <SearchSelect label="City name *" value={name} onChange={pickCity} disabled={!state}
                options={[...choose(cityChoices, name, state ? 'Type to search…' : 'Choose a state first'), ...(state ? [{ value: OTHER, label: 'Other (type the name)…' }] : [])]}
                error={errors.name} hint={nameInList ? 'Latitude and longitude were filled from the list.' : undefined} />
            : <TextField label="City name *" value={name} onChange={(x) => set({ name: x })} error={errors.name}
                hint={india ? 'Not in the list? Type it, then enter latitude and longitude.' : undefined} />}
          <TextField label="Code *" value={String(v.code)} onChange={(x) => set({ code: x })} error={errors.code} hint="Short code, e.g. POTH" />
          <SelectField label="Default language" value={String(v.defaultLanguage)} onChange={(x) => set({ defaultLanguage: x })} options={LANGS} />
          <TextField label="Latitude *" type="number" step="any" min={-90} max={90} value={String(v.latitude)} onChange={(x) => set({ latitude: x })} error={errors.latitude} />
          <TextField label="Longitude *" type="number" step="any" min={-180} max={180} value={String(v.longitude)} onChange={(x) => set({ longitude: x })} error={errors.longitude} />
          {FLAGS.map(([k, label]) => (
            <div key={k} className="field" style={{ justifyContent: 'flex-end' }}><Check label={label} checked={!!v[k]} onChange={(c) => set({ [k]: c })} /></div>
          ))}
        </div>
        {india && typedName && <button className="btn btn-ghost btn-sm" style={{ alignSelf: 'flex-start' }} onClick={() => setTypedName(false)}>Pick the city from the list instead</button>}
        <TextArea label="Reason (required)" value={why} onChange={setWhy} error={errors.__reason} hint="Saved in the audit log." />
        <p className="small muted">Location lists: countries-states-cities-database (ODbL); mandals and villages: Local Government Directory, Government of India (GODL).</p>
      </div>
    </Modal>
  );
}

/** Button that opens the city form. */
export function CityFormButton({ label, title, city, primary, small, onSubmit, onDone }: {
  label: string; title: string; city?: CityValues; primary?: boolean; small?: boolean;
  onSubmit: (payload: Record<string, unknown>, reason: string) => Promise<unknown>; onDone?: () => void;
}) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button className={'btn' + (primary ? ' btn-primary' : '') + (small ? ' btn-sm' : '')} onClick={() => setOpen(true)}>{label}</button>
      {open && <CityFormModal title={title} city={city} onClose={() => setOpen(false)} onSubmit={async (p, r) => { await onSubmit(p, r); onDone?.(); }} />}
    </>
  );
}
