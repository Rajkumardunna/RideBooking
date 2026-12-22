import { FormEvent, KeyboardEvent, useEffect, useId, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { City, loadCities, rememberSearch, useCities } from '../lib/data';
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

/** One From / To place for bus search: a RideBooking city (has cityId, buses can run) or any town / village in India. */
export interface BusPlace {
  cityId?: number; name: string; subDistrict?: string; district?: string; state?: string;
  kind?: 'CITY' | 'TOWN' | 'VILLAGE'; busesRun?: boolean;
}

/** "Pothavaram, Nallajerla, East Godavari, Andhra Pradesh" (parts that are known). */
export function placeLabel(p: BusPlace): string {
  return [p.name, p.subDistrict, p.district, p.state].filter((x, i, a) => x && a.indexOf(x) === i).join(', ');
}

function samePlace(a: BusPlace, b: BusPlace) {
  return a.cityId != null || b.cityId != null ? a.cityId === b.cityId : placeLabel(a) === placeLabel(b);
}

/** Query string part for one side: from=12 for a city, fromPlace=<label> for a town / village with no buses yet. */
export function placeParam(side: 'from' | 'to', p: BusPlace): string {
  return p.cityId != null ? `${side}=${p.cityId}` : `${side}Place=${encodeURIComponent(placeLabel(p))}`;
}

/** Type-ahead box over every town and village in India (GET /api/public/bus/places). */
export function PlaceInput({ id, label, value, onChange }: { id: string; label: string; value: BusPlace | null; onChange: (p: BusPlace | null) => void }) {
  const { api } = useAuth();
  const listId = useId();
  const [text, setText] = useState(value ? placeLabel(value) : '');
  const [items, setItems] = useState<BusPlace[]>([]);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const [state, setState] = useState<'idle' | 'loading' | 'error'>('idle');
  const seq = useRef(0);
  const list = useRef<HTMLUListElement>(null);
  const typing = useRef(false);

  // follow the chosen place (a link, swap, or a pick); typing clears the choice but keeps the letters
  useEffect(() => {
    if (value) setText(placeLabel(value));
    else if (!typing.current) setText('');
    typing.current = false;
  }, [value]);

  useEffect(() => {
    const q = text.trim();
    if (!open || q.length < 2 || (value && q === placeLabel(value))) { setItems([]); setState('idle'); return; }
    const n = ++seq.current;
    setState('loading');
    const t = setTimeout(() => {
      api.pub<BusPlace[]>('GET', `/api/public/bus/places?q=${encodeURIComponent(q)}&limit=12`)
        .then((l) => { if (n === seq.current) { setItems(Array.isArray(l) ? l : []); setActive(0); setState('idle'); } })
        .catch(() => { if (n === seq.current) { setItems([]); setState('error'); } });
    }, 200);
    return () => clearTimeout(t);
  }, [text, open]); // eslint-disable-line react-hooks/exhaustive-deps

  // arrow keys: keep the marked place in view inside the list (without moving the page)
  useEffect(() => {
    const ul = list.current;
    const li = ul?.children[active] as HTMLElement | undefined;
    if (!ul || !li) return;
    if (li.offsetTop < ul.scrollTop) ul.scrollTop = li.offsetTop;
    else if (li.offsetTop + li.offsetHeight > ul.scrollTop + ul.clientHeight) ul.scrollTop = li.offsetTop + li.offsetHeight - ul.clientHeight;
  }, [active, items]);

  const choose = (p: BusPlace) => { onChange(p); setText(placeLabel(p)); setOpen(false); setItems([]); };
  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown' && items.length) { e.preventDefault(); setOpen(true); setActive((a) => Math.min(items.length - 1, a + 1)); }
    else if (e.key === 'ArrowUp' && items.length) { e.preventDefault(); setActive((a) => Math.max(0, a - 1)); }
    else if (e.key === 'Enter' && open && items[active]) { e.preventDefault(); choose(items[active]); }
    else if (e.key === 'Escape') setOpen(false);
  };
  const q = text.trim();
  const showList = open && q.length >= 2 && !(value && q === placeLabel(value));

  return (
    <div className="field place-field">
      <label htmlFor={id}>{label}</label>
      <input id={id} className="input" type="text" autoComplete="off" placeholder="Type a city, town or village"
        role="combobox" aria-expanded={showList} aria-controls={listId} aria-autocomplete="list"
        aria-activedescendant={showList && items[active] ? `${listId}-${active}` : undefined}
        value={text} onKeyDown={onKey} onFocus={() => setOpen(true)} onBlur={() => setTimeout(() => setOpen(false), 150)}
        onChange={(e) => { setText(e.target.value); setOpen(true); if (value) { typing.current = true; onChange(null); } }} />
      {showList && (
        <ul ref={list} id={listId} role="listbox" className="place-list" aria-label={label}
          onMouseDown={(e) => e.preventDefault() /* dragging the scrollbar must not close the list */}>
          {items.map((p, i) => (
            <li key={(p.cityId ?? '') + placeLabel(p)} id={`${listId}-${i}`} role="option" aria-selected={i === active}
              className={i === active ? 'on' : ''} onMouseDown={(e) => { e.preventDefault(); choose(p); }}>
              <Icon name={p.kind === 'VILLAGE' ? 'pin' : 'bus'} size={16} />
              <span><b>{p.name}</b><span className="muted small">{[p.subDistrict, p.district, p.state].filter(Boolean).join(', ')}</span></span>
              {p.busesRun && <span className="place-tag">Buses</span>}
            </li>
          ))}
          {items.length === 0 && <li className="muted small place-empty">{state === 'loading' ? 'Searching…' : state === 'error' ? 'Could not search places. Check your connection.' : 'No place with that name. Check the spelling.'}</li>}
        </ul>
      )}
    </div>
  );
}

/** A city id from a link (from=12) shown by its name until the visitor changes it. */
function useCityPlace(cityId: number | undefined, label: string | undefined, set: (p: BusPlace) => void) {
  const { api } = useAuth();
  useEffect(() => {
    if (cityId) {
      loadCities(api).then((l) => { const c = l.find((x) => x.id === cityId); if (c) set({ cityId: c.id, name: c.name, state: c.state, kind: 'CITY' }); }).catch(() => undefined);
    } else if (label) {
      set({ name: label });
    }
  }, [cityId, label]); // eslint-disable-line react-hooks/exhaustive-deps
}

/** BookTheBus search: from / to / date / optional return date / passengers. From and To can be any place in India. */
export function BusSearchForm({ initial }: { initial?: { from?: number; to?: number; fromPlace?: string; toPlace?: string; date?: string; ret?: string; pax?: number } }) {
  const nav = useNavigate();
  const [from, setFrom] = useState<BusPlace | null>(null);
  const [to, setTo] = useState<BusPlace | null>(null);
  useCityPlace(initial?.from, initial?.fromPlace, setFrom);
  useCityPlace(initial?.to, initial?.toPlace, setTo);
  const [date, setDate] = useState(initial?.date ?? today());
  const [ret, setRet] = useState(initial?.ret ?? '');
  const [pax, setPax] = useState(initial?.pax ?? 1);
  const [err, setErr] = useState<string | null>(null);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!from || !to) return setErr('Choose where you are leaving from and going to.');
    if (samePlace(from, to)) return setErr('From and To must be different places.');
    if (date < today()) return setErr('Journey date cannot be in the past.');
    if (ret && ret < date) return setErr('Return date must be on or after the journey date.');
    setErr(null);
    if (from.cityId != null && to.cityId != null) rememberSearch({ kind: 'bus', from: from.cityId, to: to.cityId, fromName: from.name, toName: to.name, date });
    nav(`/bus/search?${placeParam('from', from)}&${placeParam('to', to)}&date=${date}&pax=${pax}${ret ? '&ret=' + ret : ''}`);
  };

  return (
    <form className="search-form" onSubmit={submit} noValidate aria-label="Search buses">
      <div className="search-grid bus">
        <PlaceInput id="bus-from" label="From" value={from} onChange={setFrom} />
        <button type="button" className="swap-btn" aria-label="Swap from and to" onClick={() => { setFrom(to); setTo(from); }}><Icon name="swap" /></button>
        <PlaceInput id="bus-to" label="To" value={to} onChange={setTo} />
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
      {err && <div className="alert alert-bad mt" role="alert">{err}</div>}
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
