import { FormEvent, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { City, rememberSearch, useCities } from '../lib/data';
import { today } from '../lib/format';
import { Icon } from '../ui/Icon';

export function CitySelect({ id, label, value, onChange, cities, exclude }: {
  id: string; label: string; value: number | ''; onChange: (v: number | '') => void; cities: City[]; exclude?: number | '';
}) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <select id={id} className="input" value={value} onChange={(e) => onChange(e.target.value ? Number(e.target.value) : '')}>
        <option value="">Choose city</option>
        {cities.filter((c) => c.id !== exclude).map((c) => <option key={c.id} value={c.id}>{c.name}{c.state ? ', ' + c.state : ''}</option>)}
      </select>
    </div>
  );
}

/** BookTheBus search: from / to / date / optional return date / passengers. */
export function BusSearchForm({ initial }: { initial?: { from?: number; to?: number; date?: string; ret?: string; pax?: number } }) {
  const { api } = useAuth();
  const { cities: all, error } = useCities(api);
  const cities = all.filter((c) => c.busEnabled !== false);
  const nav = useNavigate();
  const [from, setFrom] = useState<number | ''>(initial?.from ?? '');
  const [to, setTo] = useState<number | ''>(initial?.to ?? '');
  const [date, setDate] = useState(initial?.date ?? today());
  const [ret, setRet] = useState(initial?.ret ?? '');
  const [pax, setPax] = useState(initial?.pax ?? 1);
  const [err, setErr] = useState<string | null>(null);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!from || !to) return setErr('Choose where you are leaving from and going to.');
    if (from === to) return setErr('From and To must be different cities.');
    if (date < today()) return setErr('Journey date cannot be in the past.');
    if (ret && ret < date) return setErr('Return date must be on or after the journey date.');
    setErr(null);
    const f = cities.find((c) => c.id === from)!;
    const t = cities.find((c) => c.id === to)!;
    rememberSearch({ kind: 'bus', from, to, fromName: f.name, toName: t.name, date });
    nav(`/bus/search?from=${from}&to=${to}&date=${date}&pax=${pax}${ret ? '&ret=' + ret : ''}`);
  };

  return (
    <form className="search-form" onSubmit={submit} noValidate aria-label="Search buses">
      <div className="search-grid bus">
        <CitySelect id="bus-from" label="From" value={from} onChange={setFrom} cities={cities} />
        <button type="button" className="swap-btn" aria-label="Swap from and to" onClick={() => { setFrom(to); setTo(from); }}><Icon name="swap" /></button>
        <CitySelect id="bus-to" label="To" value={to} onChange={setTo} cities={cities} exclude={from} />
        <div className="field"><label htmlFor="bus-date">Journey date</label>
          <input id="bus-date" type="date" className="input" min={today()} value={date} onChange={(e) => setDate(e.target.value)} /></div>
        <div className="field"><label htmlFor="bus-ret">Return <span className="muted">(optional)</span></label>
          <input id="bus-ret" type="date" className="input" min={date} value={ret} onChange={(e) => setRet(e.target.value)} /></div>
        <div className="field"><label htmlFor="bus-pax">Passengers</label>
          <select id="bus-pax" className="input" value={pax} onChange={(e) => setPax(Number(e.target.value))}>
            {[1, 2, 3, 4, 5, 6].map((n) => <option key={n} value={n}>{n}</option>)}
          </select></div>
        <button className="btn btn-primary btn-lg search-go" type="submit"><Icon name="search" />Search buses</button>
      </div>
      {(err || !!error) && <div className="alert alert-bad mt" role="alert">{err ?? 'Could not load cities. Check that the server is running.'}</div>}
    </form>
  );
}

/** FriendlyRide search: from / to / date / seats. */
export function CarpoolSearchForm({ initial, onSearch }: {
  initial?: { from?: number; to?: number; date?: string; seats?: number };
  onSearch?: (q: { from: number; to: number; date: string; seats: number }) => void;
}) {
  const { api } = useAuth();
  const { cities: all } = useCities(api);
  const cities = all.filter((c) => c.friendlyRideEnabled !== false);
  const nav = useNavigate();
  const [from, setFrom] = useState<number | ''>(initial?.from ?? '');
  const [to, setTo] = useState<number | ''>(initial?.to ?? '');
  const [date, setDate] = useState(initial?.date ?? today());
  const [seats, setSeats] = useState(initial?.seats ?? 1);
  const [err, setErr] = useState<string | null>(null);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!from || !to) return setErr('Choose both cities.');
    if (from === to) return setErr('From and To must be different cities.');
    if (date < today()) return setErr('Date cannot be in the past.');
    setErr(null);
    const f = cities.find((c) => c.id === from)!;
    const t = cities.find((c) => c.id === to)!;
    rememberSearch({ kind: 'carpool', from, to, fromName: f.name, toName: t.name, date });
    if (onSearch) onSearch({ from, to, date, seats });
    else nav(`/carpool?from=${from}&to=${to}&date=${date}&seats=${seats}`);
  };

  return (
    <form className="search-form" onSubmit={submit} noValidate aria-label="Search shared rides">
      <div className="search-grid carpool">
        <CitySelect id="fr-from" label="Leaving from" value={from} onChange={setFrom} cities={cities} />
        <button type="button" className="swap-btn" aria-label="Swap from and to" onClick={() => { setFrom(to); setTo(from); }}><Icon name="swap" /></button>
        <CitySelect id="fr-to" label="Going to" value={to} onChange={setTo} cities={cities} exclude={from} />
        <div className="field"><label htmlFor="fr-date">Date</label>
          <input id="fr-date" type="date" className="input" min={today()} value={date} onChange={(e) => setDate(e.target.value)} /></div>
        <div className="field"><label htmlFor="fr-seats">Seats</label>
          <select id="fr-seats" className="input" value={seats} onChange={(e) => setSeats(Number(e.target.value))}>
            {[1, 2, 3, 4, 5, 6, 7].map((n) => <option key={n} value={n}>{n}</option>)}
          </select></div>
        <button className="btn btn-primary btn-lg search-go" type="submit"><Icon name="search" />Find rides</button>
      </div>
      {err && <div className="alert alert-bad mt" role="alert">{err}</div>}
    </form>
  );
}
