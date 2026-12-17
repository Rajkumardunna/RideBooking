import { useEffect, useMemo, useState } from 'react';
import {
  DistrictVillages, LocationData, citiesOf, districtsOf, findPlace, loadLocations, loadVillages, mandalsOf, stateOptions, villagesOf,
} from '../../../admin-web/src/lib/locations';
import { SearchSelect } from '../ui/components';

/* Route start / end: a RideBooking city, or any town or village in India from the official lists
   (shared with the admin portal: states and districts bundled, villages loaded per district). */

/** A town or village that is not a RideBooking city yet. The server adds it when the route is saved (POST /api/operator/places). */
export interface NewPlace { name: string; state: string; district: string; subDistrict?: string; village?: string; latitude: number | null; longitude: number | null }

export const NEW_FROM = 'new-from';
export const NEW_TO = 'new-to';

/** Village / town choices of a district: villages (with mandal) first, then the state's towns. Value = "V|mandal|village" or "T|town". */
export function placeOptions(v: DistrictVillages | null, mandal: string, towns: string[]): { value: string; label: string }[] {
  const villages = villagesOf(v, mandal).map((x) => ({ value: `V|${x.mandal}|${x.village}`, label: `${x.village} (village, ${x.mandal} mandal)` }));
  return [...villages, ...towns.map((t) => ({ value: `T|${t}`, label: `${t} (town)` }))];
}

export function PlaceField({ label, cities, value, onChange, place, onPlace, newKey }: {
  label: string; cities: { id: number; name: string }[]; value: string; onChange: (v: string) => void;
  place: NewPlace | null; onPlace: (p: NewPlace | null) => void; newKey: string;
}) {
  const [other, setOther] = useState(value === newKey);
  const [data, setData] = useState<LocationData | null>(null);
  const [state, setState] = useState(place?.state ?? '');
  const [district, setDistrict] = useState(place?.district ?? '');
  const [mandal, setMandal] = useState(place?.subDistrict ?? '');
  const [villages, setVillages] = useState<DistrictVillages | null>(null);
  const [loadingV, setLoadingV] = useState(false);
  const [pick, setPick] = useState('');
  useEffect(() => { if (other && !data) loadLocations().then(setData).catch(() => setData(null)); }, [other, data]);
  const districts = useMemo(() => (data && state ? districtsOf(data, state) : []), [data, state]);
  const towns = useMemo(() => (data && state ? citiesOf(data, state).map(([n]) => n) : []), [data, state]);
  useEffect(() => {
    const d = findPlace(districts, district);
    setVillages(null);
    if (!d) return;
    setLoadingV(true);
    loadVillages(d[3]).then(setVillages).finally(() => setLoadingV(false));
  }, [districts, district]);
  const choose = (v: string) => {
    setPick(v);
    if (!v) { onPlace(null); return; }
    const d = findPlace(districts, district);
    const [kind, a, b] = v.split('|');
    const town = kind === 'T' ? findPlace(data ? citiesOf(data, state) : [], a) : undefined;
    onPlace({
      name: kind === 'V' ? b : a, state, district, subDistrict: kind === 'V' ? a : undefined, village: kind === 'V' ? b : undefined,
      latitude: town?.[1] ?? d?.[1] ?? null, longitude: town?.[2] ?? d?.[2] ?? null,
    });
    onChange(newKey);
  };
  if (!other) {
    return (
      <div className="field">
        <SearchSelect label={label} value={value} onChange={onChange}
          options={[{ value: '', label: '— choose —' }, ...cities.map((c) => ({ value: String(c.id), label: c.name }))]} />
        <button type="button" className="btn btn-sm btn-ghost" style={{ alignSelf: 'flex-start' }}
          onClick={() => { setOther(true); onChange(''); }}>Not in the list? Any town or village…</button>
      </div>
    );
  }
  return (
    <div className="field stack" style={{ gap: 6 }}>
      <b className="small">{label}: any town or village</b>
      {!data ? <span className="small muted">Loading places…</span> : <>
        <SearchSelect label="State" value={state} onChange={(v) => { setState(v); setDistrict(''); setMandal(''); setPick(''); onPlace(null); onChange(''); }}
          options={[{ value: '', label: '— choose —' }, ...stateOptions(data)]} />
        <SearchSelect label="District" value={district} onChange={(v) => { setDistrict(v); setMandal(''); setPick(''); onPlace(null); onChange(''); }} disabled={!state}
          options={[{ value: '', label: '— choose —' }, ...districts.map(([n]) => ({ value: n, label: n }))]} />
        <SearchSelect label="Mandal (optional)" value={mandal} onChange={(v) => { setMandal(v); setPick(''); onPlace(null); onChange(''); }} disabled={!villages} clearable
          options={[{ value: '', label: 'All mandals' }, ...mandalsOf(villages).map((m) => ({ value: m, label: m }))]} />
        <SearchSelect label={loadingV ? 'Town or village (loading…)' : 'Town or village *'} value={pick} onChange={choose} disabled={!district}
          options={[{ value: '', label: 'Type to search…' }, ...placeOptions(villages, mandal, towns)]} />
        {place && <span className="small muted">Will be added as a bus place: {place.name}, {place.district}, {place.state}</span>}
      </>}
      <button type="button" className="btn btn-sm btn-ghost" style={{ alignSelf: 'flex-start' }}
        onClick={() => { setOther(false); setPick(''); onPlace(null); onChange(''); }}>Back to RideBooking cities</button>
    </div>
  );
}
