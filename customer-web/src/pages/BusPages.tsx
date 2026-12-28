import { FormEvent, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ApiError, newIdempotencyKey } from '../lib/api';
import { useAuth } from '../lib/auth';
import { useCities } from '../lib/data';
import {
  date as fmtDate, duration, label, ladiesViolations, MAX_SEATS, neighbourViolations, money, Seat, seatSelectable, seatTotal, time, toggleSeat, validPhone,
  rating,
} from '../lib/format';
import { Async, Empty, errorText, Modal, PaymentDialog, PaymentView, toast, useAsync, useRequireLogin } from '../ui/components';
import { RichText, useSiteContent } from '../lib/siteContent';
import { TaxLine, taxLinesOf } from '../lib/tax';
import { Icon } from '../ui/Icon';
import { BusSearchForm } from './SearchForms';

export interface TripCard {
  tripId: number; operatorName: string; operatorRating: number; ratingCount: number; busName?: string; ac: boolean;
  seatType: string; amenities?: string[]; departureAt: string; arrivalAt: string; durationMinutes: number;
  availableSeats: number; totalSeats: number; fromPrice: number; status: string; delayMinutes: number;
}
interface Stop { id: number; name: string; address?: string; minutesFromStart: number }
interface TripDetail { card: TripCard; boardingPoints: Stop[]; droppingPoints: Stop[]; cancellationPolicy: { hoursBeforeMin: number; refundPercent: number }[]; operatorContact?: string }
interface DateOption { date: string; trips: number; lowestPrice?: number }

const SORTS = [['EARLIEST', 'Earliest'], ['LOWEST_PRICE', 'Lowest price'], ['SHORTEST', 'Shortest'], ['HIGHEST_RATED', 'Top rated']] as const;

// ------------------------------------------------------------------ results

export function BusResultsPage() {
  const { api, user } = useAuth();
  const [sp, setSp] = useSearchParams();
  const { cities } = useCities(api);
  const from = Number(sp.get('from')) || 0;
  const to = Number(sp.get('to')) || 0;
  // a town or village that is not a RideBooking city yet comes as fromPlace / toPlace (its name): no bus can run there
  const fromPlace = from ? '' : (sp.get('fromPlace') ?? '').trim();
  const toPlace = to ? '' : (sp.get('toPlace') ?? '').trim();
  const pax = Math.min(MAX_SEATS, Math.max(1, Number(sp.get('pax')) || 1));
  const ret = sp.get('ret') ?? '';
  const leg = sp.get('leg') === 'return' && ret ? 'return' : 'onward';
  const date = (leg === 'return' ? ret : sp.get('date')) ?? '';
  const [a, b] = leg === 'return' ? [to, from] : [from, to];
  const [pa, pb] = leg === 'return' ? [toPlace, fromPlace] : [fromPlace, toPlace];
  const [sort, setSort] = useState('EARLIEST');
  const [ac, setAc] = useState<boolean | null>(null);
  const [seatType, setSeatType] = useState<string | null>(null);
  const [compare, setCompare] = useState<number[]>([]);
  const [showCompare, setShowCompare] = useState(false);
  const cityName = (id: number) => cities.find((c) => c.id === id)?.name ?? '…';
  const name = (id: number, place?: string) => (id ? cityName(id) : (place ?? '').split(',')[0] || '…');

  const chosen = !!((a || pa) && (b || pb) && date);
  const ready = !!(a && b && date);
  const results = useAsync(async () => {
    if (!ready) return [] as TripCard[];
    const body = { fromCityId: a, toCityId: b, date, passengers: pax, ac: ac ?? undefined, seatType: seatType ?? undefined, sort };
    return user ? api.post<TripCard[]>('/api/bus/search', body) : api.pub<TripCard[]>('POST', '/api/public/bus/search', body);
  }, [a, b, date, pax, ac, seatType, sort, !!user]);
  const days = useAsync(async () => (ready ? api.pub<DateOption[]>('GET', `/api/public/bus/alternative-dates?fromCityId=${a}&toCityId=${b}&date=${date}`) : []), [a, b, date]);

  // When a day has no buses, the backend says which later day has some (never invented here).
  const nextDay = useAsync(async () => (ready && results.data && results.data.length === 0
    ? api.pub<{ date?: string; trips?: number; lowestPrice?: number }>('GET', `/api/public/bus/next-available?fromCityId=${a}&toCityId=${b}&date=${date}`)
    : null), [a, b, date, results.data?.length]);

  const setParam = (k: string, v: string) => { const n = new URLSearchParams(sp); n.set(k, v); setSp(n); setCompare([]); };

  return (
    <div className="container page">
      <details className="card card-pad modify" open={!chosen}>
        <summary><Icon name="search" size={18} />{chosen ? <><b>{name(a, pa)} → {name(b, pb)}</b><span className="muted"> · {fmtDate(date)} · {pax} passenger{pax > 1 ? 's' : ''}</span></> : 'Search buses'}<span className="link">Modify</span></summary>
        <div className="mt"><BusSearchForm key={sp.toString()} initial={{ from: from || undefined, to: to || undefined, fromPlace: fromPlace || undefined, toPlace: toPlace || undefined, date: sp.get('date') ?? undefined, ret, pax }} /></div>
      </details>

      {chosen && !ready && (
        <section className="mt" aria-label="Buses" data-testid="no-route">
          <Empty icon="bus" title="No buses found">
            <span>No bus operator on RideBooking runs a bus from {name(a, pa)} to {name(b, pb)} yet.</span>
            <div className="mt small muted">Try the nearest town or city on your route, or check again later: new bus routes are added often.</div>
          </Empty>
        </section>
      )}

      {ready && (
        <>
          {ret && (
            <div className="seg mt" role="tablist" aria-label="Journey leg">
              <button role="tab" aria-selected={leg === 'onward'} className={'seg-btn' + (leg === 'onward' ? ' on' : '')} onClick={() => setParam('leg', 'onward')}>
                Onward · {name(from)} → {name(to)} · {fmtDate(sp.get('date'))}</button>
              <button role="tab" aria-selected={leg === 'return'} className={'seg-btn' + (leg === 'return' ? ' on' : '')} onClick={() => setParam('leg', 'return')}>
                Return · {name(to)} → {name(from)} · {fmtDate(ret)}</button>
            </div>
          )}
          {(days.data?.length ?? 0) > 0 && (
            <div className="date-strip" aria-label="Nearby dates">
              {days.data!.map((d) => (
                <button key={d.date} className={'date-chip' + (d.date === date ? ' on' : '')} aria-pressed={d.date === date}
                  onClick={() => setParam(leg === 'return' ? 'ret' : 'date', d.date)}>
                  <b>{fmtDate(d.date)}</b><span>{d.trips > 0 && d.lowestPrice != null ? 'from ' + money(d.lowestPrice) : 'no buses'}</span>
                </button>
              ))}
            </div>
          )}

          <div className="results-layout">
            <aside className="filters card card-pad" aria-label="Filters">
              <h3>Sort</h3>
              {SORTS.map(([k, l]) => (
                <label key={k} className="check"><input type="radio" name="sort" checked={sort === k} onChange={() => setSort(k)} />{l}</label>
              ))}
              <h3 className="mt">Bus type</h3>
              <label className="check"><input type="checkbox" checked={ac === true} onChange={(e) => setAc(e.target.checked ? true : null)} />AC only</label>
              <label className="check"><input type="checkbox" checked={seatType === 'SEATER'} onChange={(e) => setSeatType(e.target.checked ? 'SEATER' : null)} />Seater</label>
              <label className="check"><input type="checkbox" checked={seatType === 'SLEEPER'} onChange={(e) => setSeatType(e.target.checked ? 'SLEEPER' : null)} />Sleeper</label>
              {(ac !== null || seatType) && <button className="btn btn-sm mt" onClick={() => { setAc(null); setSeatType(null); }}>Clear filters</button>}
            </aside>
            <section aria-label="Buses" aria-busy={results.loading}>
              <Async state={results} empty={(l) => (l.length ? null : <Empty icon="bus" title={`No buses on ${fmtDate(date)}`}>
                <span>Operators have not scheduled a bus from {name(a)} to {name(b)}{ac !== null || seatType ? ' that matches your filters' : ''} on this day.</span>
                {nextDay.data?.date
                  ? <div className="mt"><button className="btn btn-primary" data-testid="next-buses" onClick={() => setParam('date', nextDay.data!.date!)}>Next buses: {fmtDate(nextDay.data.date)} · {nextDay.data.trips} from {money(nextDay.data.lowestPrice ?? 0)}</button></div>
                  : nextDay.data && <div className="mt small muted">No buses are scheduled on this route in the next 60 days.</div>}
                {(ac !== null || seatType) && <div className="mt"><button className="btn btn-sm" onClick={() => { setAc(null); setSeatType(null); }}>Clear filters</button></div>}
              </Empty>)}>
                {(list) => (
                  <>
                    <div className="row between"><span className="muted small">{list.length} bus{list.length > 1 ? 'es' : ''}</span>
                      {compare.length >= 2 && <button className="btn btn-sm btn-primary" onClick={() => setShowCompare(true)}>Compare {compare.length}</button>}</div>
                    {list.map((t) => (
                      <TripCardView key={t.tripId} t={t} pax={pax} compared={compare.includes(t.tripId)}
                        onCompare={(on) => setCompare((c) => (on ? (c.length >= 3 ? c : [...c, t.tripId]) : c.filter((x) => x !== t.tripId)))} />
                    ))}
                  </>
                )}
              </Async>
            </section>
          </div>
          {showCompare && <CompareModal ids={compare} pax={pax} onClose={() => setShowCompare(false)} />}
        </>
      )}
    </div>
  );
}

/** Facility names set by Super Admin; the code in plain words when the server does not send one. */
function useAmenityName() {
  const names = useAuth().config.amenityLabels;
  return (a: string) => names?.[a] ?? (a.length <= 3 ? a.toUpperCase() : label(a));
}

function TripCardView({ t, pax, compared, onCompare }: { t: TripCard; pax: number; compared: boolean; onCompare: (on: boolean) => void }) {
  const few = t.availableSeats < pax;
  const amenity = useAmenityName();
  return (
    <article className="trip card">
      <div className="trip-main">
        <div>
          <div className="trip-op">{t.operatorName}</div>
          <div className="muted small">{t.busName ? t.busName + ' · ' : ''}{t.ac ? 'AC' : 'Non-AC'} · {label(t.seatType)}</div>
        </div>
        <div className="trip-times">
          <b>{time(t.departureAt)}</b><span className="trip-line"><span className="muted small">{duration(t.durationMinutes)}</span></span><b>{time(t.arrivalAt)}</b>
        </div>
        <div className="trip-price"><span className="muted small">from</span><b>{money(t.fromPrice)}</b></div>
      </div>
      <div className="trip-foot">
        <span className="rating"><Icon name="star" size={14} />{rating(t.operatorRating, t.ratingCount)}</span>
        <span className={few ? 'text-bad' : 'muted'}>{t.availableSeats} seats left</span>
        {t.delayMinutes > 0 && <span className="text-warn">Delayed {t.delayMinutes} min</span>}
        {(t.amenities?.length ?? 0) > 0 && <span className="muted small hide-sm">{t.amenities!.slice(0, 4).map(amenity).join(' · ')}</span>}
        <span className="spacer" />
        <label className="check small"><input type="checkbox" checked={compared} onChange={(e) => onCompare(e.target.checked)} />Compare</label>
        <Link className="btn btn-primary" to={`/bus/trip/${t.tripId}?pax=${pax}`}>View seats</Link>
      </div>
    </article>
  );
}

function CompareModal({ ids, pax, onClose }: { ids: number[]; pax: number; onClose: () => void }) {
  const { api } = useAuth();
  const amenity = useAmenityName();
  const s = useAsync(() => api.pub<TripDetail[]>('GET', '/api/public/bus/compare?tripIds=' + ids.join(',')), [ids.join()]);
  const rows: [string, (d: TripDetail) => React.ReactNode][] = [
    ['Departs', (d) => time(d.card.departureAt)], ['Arrives', (d) => time(d.card.arrivalAt)], ['Duration', (d) => duration(d.card.durationMinutes)],
    ['Price from', (d) => money(d.card.fromPrice)], ['Bus', (d) => `${d.card.ac ? 'AC' : 'Non-AC'} ${label(d.card.seatType)}`],
    ['Rating', (d) => rating(d.card.operatorRating, d.card.ratingCount)], ['Seats left', (d) => d.card.availableSeats],
    ['Boarding points', (d) => d.boardingPoints.length], ['Amenities', (d) => (d.card.amenities ?? []).map(amenity).join(', ') || '—'],
    ['Cancellation', (d) => d.cancellationPolicy.length ? d.cancellationPolicy.map((r) => `${r.hoursBeforeMin}h+: ${r.refundPercent}%`).join(', ') : '—'],
  ];
  return (
    <Modal title="Compare buses" onClose={onClose}>
      <Async state={s}>
        {(list) => (
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th scope="col" />{list.map((d) => <th key={d.card.tripId} scope="col">{d.card.operatorName}</th>)}</tr></thead>
              <tbody>
                {rows.map(([l, f]) => <tr key={l}><th scope="row">{l}</th>{list.map((d) => <td key={d.card.tripId}>{f(d)}</td>)}</tr>)}
                <tr><th scope="row" />{list.map((d) => <td key={d.card.tripId}><Link className="btn btn-sm btn-primary" to={`/bus/trip/${d.card.tripId}?pax=${pax}`}>Choose</Link></td>)}</tr>
              </tbody>
            </table>
          </div>
        )}
      </Async>
    </Modal>
  );
}

// ------------------------------------------------------------------ seats, passengers, payment

interface Pax { name: string; age: string; gender: string; save: boolean }
const pendingKey = (id: number) => 'rb.web.seats.' + id;

export function BusTripPage() {
  const { id } = useParams();
  const tripId = Number(id);
  const [sp] = useSearchParams();
  const pax = Math.min(MAX_SEATS, Math.max(1, Number(sp.get('pax')) || 1));
  const { api, user } = useAuth();
  const requireLogin = useRequireLogin();
  const nav = useNavigate();
  const detail = useAsync(() => api.pub<TripDetail>('GET', `/api/public/bus/trips/${tripId}`), [tripId]);
  const seats = useAsync(() => (user ? api.get<Seat[]>(`/api/bus/trips/${tripId}/seats`) : api.pub<Seat[]>('GET', `/api/public/bus/trips/${tripId}/seats`)), [tripId, !!user]);
  // Seats chosen before signing in are kept in this tab and restored afterwards.
  const [selected, setSelected] = useState<string[]>(() => { try { return JSON.parse(sessionStorage.getItem(pendingKey(tripId)) ?? '[]'); } catch { return []; } });
  const [lock, setLock] = useState<{ lockExpiresAt: string } | null>(null);
  const [busy, setBusy] = useState(false);
  // The customer's own unpaid booking that still holds one of the chosen seats.
  const [unpaid, setUnpaid] = useState<{ id: string; message: string } | null>(null);

  useEffect(() => {
    if (!seats.data) return;
    const mine = seats.data.filter((s) => s.lockedByMe).map((s) => s.seatNumber);
    setSelected((cur) => Array.from(new Set([...cur.filter((n) => seats.data!.some((s) => s.seatNumber === n && seatSelectable(s))), ...mine])));
  }, [seats.data]);

  const tap = (s: Seat) => {
    if (lock) return;
    const r = toggleSeat(selected, s);
    if (r.result === 'limit') toast(`You can choose up to ${MAX_SEATS} seats.`);
    if (r.result === 'unavailable') toast('This seat is not available.');
    setSelected(r.next);
  };

  const continueToPassengers = async () => {
    sessionStorage.setItem(pendingKey(tripId), JSON.stringify(selected));
    if (!requireLogin('book')) return;
    setBusy(true);
    try {
      const l = await api.post<{ lockExpiresAt: string }>(`/api/bus/trips/${tripId}/lock`, { seats: selected });
      setLock(l);
      sessionStorage.removeItem(pendingKey(tripId));
    } catch (e) {
      if (e instanceof ApiError && e.code === 'UNPAID_BOOKING_EXISTS' && e.details?.bookingId) {
        setUnpaid({ id: e.details.bookingId, message: errorText(e) });
      } else {
        toast(errorText(e), true);
        seats.reload();
      }
    } finally {
      setBusy(false);
    }
  };

  const cancelUnpaid = async () => {
    if (!unpaid) return;
    setBusy(true);
    try {
      await api.post(`/api/bus/bookings/${unpaid.id}/release`);
      toast('The unpaid booking is cancelled. You can choose your seats again.');
    } catch (e) {
      toast(errorText(e), true);
    } finally {
      setUnpaid(null);
      setBusy(false);
      seats.reload();
    }
  };

  const release = async () => {
    try { await api.post(`/api/bus/trips/${tripId}/unlock`, { seats: selected }); } catch { /* lock expires anyway */ }
    setLock(null);
    seats.reload();
  };

  const joinWaitlist = async () => {
    if (!requireLogin('book')) return;
    try {
      await api.post(`/api/bus/trips/${tripId}/waitlist`, { seats: pax });
      toast('You are on the waitlist. We will tell you if seats free up.');
    } catch (e) { toast(errorText(e), true); }
  };

  return (
    <div className="container page">
      <button className="btn btn-ghost back" onClick={() => nav(-1)}><Icon name="arrow" className="flip" />Back</button>
      <Async state={detail}>
        {(d) => (
          <div className="trip-head card card-pad">
            <div><h1>{d.card.operatorName}</h1><div className="muted">{d.card.busName ? d.card.busName + ' · ' : ''}{d.card.ac ? 'AC' : 'Non-AC'} {label(d.card.seatType)}</div></div>
            <div className="trip-times"><b>{time(d.card.departureAt)}</b><span className="trip-line"><span className="muted small">{duration(d.card.durationMinutes)}</span></span><b>{time(d.card.arrivalAt)}</b></div>
            <div className="muted">{fmtDate(d.card.departureAt)}</div>
          </div>
        )}
      </Async>

      {!lock ? (
        <div className="seat-layout">
          <section className="card card-pad" aria-label="Seat map">
            <h2>Choose seats <span className="muted small">(up to {MAX_SEATS})</span></h2>
            <SeatLegend />
            <Async state={seats} empty={(l) => (l.length ? null : <Empty icon="seat" title="No seat map yet" />)}>
              {(list) => (
                <>
                  <SeatMap seats={list} selected={selected} onTap={tap} />
                  {!list.some(seatSelectable) && <button className="btn mt" onClick={joinWaitlist}><Icon name="clock" />Join waitlist</button>}
                </>
              )}
            </Async>
          </section>
          <aside className="card card-pad sticky-summary" aria-label="Selection">
            <h3>Your selection</h3>
            <p>{selected.length ? 'Seats ' + selected.join(', ') : 'No seat selected yet.'}</p>
            <div className="big-amount">{money(seatTotal(seats.data ?? [], selected))}</div>
            {selected.length > 0 && selected.length !== pax && <p className="muted small">You searched for {pax} passenger{pax > 1 ? 's' : ''}.</p>}
            <button className="btn btn-primary btn-lg block" disabled={!selected.length || busy} onClick={continueToPassengers}>
              {busy ? 'Holding seats…' : user ? 'Continue' : 'Sign in to continue'}</button>
            {!user && <p className="muted small">You can choose seats as a guest. We keep your choice while you sign in.</p>}
            {detail.data && <DetailExtras d={detail.data} />}
          </aside>
        </div>
      ) : (
        detail.data && seats.data && (
          <PassengersStep tripId={tripId} detail={detail.data} seats={seats.data.filter((s) => selected.includes(s.seatNumber))}
            lockUntil={lock.lockExpiresAt} onBack={release} />
        )
      )}
      {unpaid && (
        <Modal title="You have an unpaid booking" onClose={() => setUnpaid(null)}
          footer={<><button className="btn" disabled={busy} onClick={cancelUnpaid}>{busy ? 'Cancelling…' : 'Cancel that booking'}</button>
            <button className="btn btn-primary" onClick={() => nav(`/trips/bus/${unpaid.id}`)}>Pay now</button></>}>
          <p>{unpaid.message}</p>
        </Modal>
      )}
    </div>
  );
}

function DetailExtras({ d }: { d: TripDetail }) {
  return (
    <details className="mt">
      <summary>Stops and cancellation policy</summary>
      <h4>Boarding</h4><ul className="plain">{d.boardingPoints.map((s) => <li key={s.id}>{s.name}</li>)}</ul>
      <h4>Dropping</h4><ul className="plain">{d.droppingPoints.map((s) => <li key={s.id}>{s.name}</li>)}</ul>
      <h4>Cancellation</h4>
      <ul className="plain">{d.cancellationPolicy.length ? d.cancellationPolicy.map((r) => <li key={r.hoursBeforeMin}>{r.hoursBeforeMin}+ hours before: {r.refundPercent}% refund</li>) : <li>Ask the operator.</li>}</ul>
    </details>
  );
}

function SeatLegend() {
  return (
    <div className="legend small" aria-label="Seat legend">
      <span><i className="sw free" />Available</span>
      <span><i className="sw ladies" />For women</span>
      <span><i className="sw gents" />For men</span>
      <span><i className="sw sel" />Selected</span>
      <span><i className="sw booked-f" />Booked by a woman</span>
      <span><i className="sw booked-m" />Booked by a man</span>
      <span><i className="sw booked" />Booked</span>
      <span><i className="sw held" />On hold</span>
    </div>
  );
}

/** How many seat rows a seat covers on the map: a sleeper berth covers two when the place below it is free. */
export function seatRows(s: Seat, deck: Seat[]): number {
  if (s.seatType !== 'SLEEPER') return 1;
  return deck.some((o) => o.col === s.col && o.row === s.row + 1) ? 1 : 2;
}

/** Walkway columns: inner columns with no seat except a back-row seat. */
export function walkways(deck: Seat[]): number[] {
  if (!deck.length) return [];
  const cols = Math.max(...deck.map((s) => s.col)) + 1;
  const out: number[] = [];
  const lastRow = Math.max(...deck.map((s) => s.row));
  // Empty inner column, or (on a longer bus) one whose only seat is the back-row seat.
  for (let c = 1; c < cols - 1; c++) {
    const inCol = deck.filter((s) => s.col === c);
    if (inCol.length === 0 || (lastRow >= 2 && inCol.length === 1 && inCol[0].row === lastRow)) out.push(c);
  }
  return out;
}

/** Price buttons above the map: every price with the number of free seats at that price. */
export function priceGroups(seats: Seat[]): { price: number; free: number }[] {
  const m = new Map<number, number>();
  seats.forEach((s) => { const p = Math.round(Number(s.price)); m.set(p, (m.get(p) ?? 0) + (seatSelectable(s) ? 1 : 0)); });
  return Array.from(m.entries()).sort((a, b) => a[0] - b[0]).map(([price, free]) => ({ price, free }));
}

function Wheel() {
  return (
    <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" role="img" aria-label="Driver">
      <circle cx="12" cy="12" r="9" /><circle cx="12" cy="12" r="2.5" /><path d="M3.5 10.5h6M14.5 10.5h6M12 14.5V21" />
    </svg>
  );
}

/**
 * Seat map: Lower and Upper deck side by side, front (driver) at the top, walkway between the seats. Each seat shows
 * its price, its number under it, "Sold out" when taken, a pink line for seats kept for women. The price buttons
 * on top show which seats cost that much.
 */
export function SeatMap({ seats, selected, onTap }: { seats: Seat[]; selected: string[]; onTap: (s: Seat) => void }) {
  const [price, setPrice] = useState<number | null>(null);
  const decks = ['LOWER', 'UPPER'].filter((d) => seats.some((s) => s.deck === d))
    .concat(Array.from(new Set(seats.map((s) => s.deck))).filter((d) => d !== 'LOWER' && d !== 'UPPER'));
  const groups = priceGroups(seats);
  return (
    <div className="seatmap">
      {groups.length > 1 && (
        <div className="price-chips" role="group" aria-label="Filter seats by price">
          <button type="button" className={'chip' + (price === null ? ' on' : '')} aria-pressed={price === null} onClick={() => setPrice(null)}>All</button>
          {groups.map((g) => (
            <button key={g.price} type="button" className={'chip' + (price === g.price ? ' on' : '')} aria-pressed={price === g.price}
              onClick={() => setPrice(price === g.price ? null : g.price)}>
              <small>{g.free} seat{g.free === 1 ? '' : 's'}</small>{money(g.price)}
            </button>
          ))}
        </div>
      )}
      <div className="decks">
        {decks.map((deck) => {
          const ds = seats.filter((s) => s.deck === deck);
          const spans = new Map(ds.map((s) => [s.seatNumber, seatRows(s, ds)] as const));
          const rows = Math.max(...ds.map((s) => s.row + (spans.get(s.seatNumber) ?? 1)));
          const cols = Math.max(...ds.map((s) => s.col)) + 1;
          const walk = walkways(ds);
          return (
            <div key={deck} className="deck-wrap">
              <div className="deck-title"><b>{decks.length > 1 ? label(deck) : 'Seats'}</b>{deck === 'LOWER' && <span className="wheel"><Wheel /></span>}</div>
              <div className="deck" style={{ gridTemplateColumns: `repeat(${cols}, var(--seat-col))`, gridTemplateRows: `repeat(${rows}, var(--seat-row))` }}>
                {walk.map((c) => <div key={'w' + c} className="walkway" style={{ gridColumn: c + 1, gridRow: `1 / ${rows + 1}` }} aria-hidden="true"><span>WALKWAY</span></div>)}
                {ds.map((s) => {
                  const isSel = selected.includes(s.seatNumber);
                  const booked = s.status === 'BOOKED' || s.status === 'BLOCKED' || (s.genderOnly === 'NONE' && !selected.includes(s.seatNumber));
                  const held = s.status === 'LOCKED' && !s.lockedByMe;
                  const forWomen = !booked && (s.ladiesOnly || s.genderOnly === 'FEMALE');
                  const forMen = !booked && !forWomen && s.genderOnly === 'MALE';
                  const span = spans.get(s.seatNumber) ?? 1;
                  const dim = price !== null && Math.round(Number(s.price)) !== price;
                  const cls = ['seat', span > 1 ? 'sleeper' : '', forWomen || (booked && s.ladiesOnly) ? 'ladies' : '', forMen ? 'gents' : '', booked ? 'booked' : '', held ? 'locked' : '',
                    isSel ? 'selected' : '', booked && s.bookedGender === 'FEMALE' ? 'by-woman' : '', booked && s.bookedGender === 'MALE' ? 'by-man' : '', dim ? 'dim' : ''].filter(Boolean).join(' ');
                  const desc = `Seat ${s.seatNumber}${forWomen ? ', women only' : forMen ? ', men only' : ''}, ${booked ? (s.bookedGender === 'FEMALE' ? 'booked by a woman' : s.bookedGender === 'MALE' ? 'booked by a man' : 'not available') : held ? 'on hold' : isSel ? 'selected' : money(s.price)}`;
                  return (
                    <div key={s.seatNumber} className="seat-cell" style={{ gridColumn: s.col + 1, gridRow: `${s.row + 1} / span ${span}` }}>
                      <button type="button" className={cls} aria-pressed={isSel} aria-label={desc} disabled={booked || held} onClick={() => onTap(s)}>
                        {booked || held ? <span className="x" aria-hidden="true">×</span> : <small>{money(s.price)}</small>}
                      </button>
                      <span className="seat-no">{booked ? 'Sold out' : held ? 'On hold' : s.seatNumber}</span>
                    </div>
                  );
                })}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

interface Quote { seatFares?: { label: string; amount: number }[]; baseAmount: number; offerCode?: string; offerDiscount: number; corporateDiscount: number; birthdayDiscount: number; birthdayLabel?: string; loyaltyDiscount: number; cashbackPoints: number; convenienceFee?: number; feeGstPercent?: number; feeGstAmount?: number; feeLabel?: string; gstLabel?: string; feeNote?: string | null; taxLines?: TaxLine[]; totalAmount: number; notes?: string[] }

function PassengersStep({ tripId, detail, seats, lockUntil, onBack }: { tripId: number; detail: TripDetail; seats: Seat[]; lockUntil: string; onBack: () => void }) {
  const { api, user } = useAuth();
  const nav = useNavigate();
  const [pax, setPax] = useState<Record<string, Pax>>(() => Object.fromEntries(seats.map((s) => [s.seatNumber, { name: '', age: '', gender: '', save: false }])));
  const [boarding, setBoarding] = useState<number | ''>(detail.boardingPoints[0]?.id ?? '');
  const [dropping, setDropping] = useState<number | ''>(detail.droppingPoints[detail.droppingPoints.length - 1]?.id ?? '');
  const [phone, setPhone] = useState(user?.phone ?? '');
  const [offer, setOffer] = useState('');
  const content = useSiteContent();
  const [loyalty, setLoyalty] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [quote, setQuote] = useState<Quote | null>(null);
  const [busy, setBusy] = useState(false);
  const [payment, setPayment] = useState<{ p: PaymentView; id: number; ref: string } | null>(null);
  const saved = useAsync(() => api.get<{ id: number; name: string; age: number; gender: string }[]>('/api/bus/saved-passengers'), []);
  const minutesLeft = useMemo(() => Math.max(0, Math.round((new Date(lockUntil).getTime() - Date.now()) / 60000)), [lockUntil]);

  const upd = (n: string, p: Partial<Pax>) => { setPax((c) => ({ ...c, [n]: { ...c[n], ...p } })); setQuote(null); };

  const request = () => ({
    tripId,
    passengers: seats.map((s) => ({ seatNumber: s.seatNumber, name: pax[s.seatNumber].name.trim(), age: Number(pax[s.seatNumber].age), gender: pax[s.seatNumber].gender, saveForLater: pax[s.seatNumber].save })),
    boardingStopId: boarding || null, droppingStopId: dropping || null,
    ...(offer.trim() ? { offerCode: offer.trim().toUpperCase() } : {}),
    useLoyaltyPoints: loyalty, contactPhone: phone.trim(), wantInsurance: false,
  });

  const validate = () => {
    const e: Record<string, string> = {};
    for (const s of seats) {
      const p = pax[s.seatNumber];
      if (p.name.trim().length < 2) e[s.seatNumber + '.name'] = 'Enter the full name';
      const age = Number(p.age);
      if (!Number.isInteger(age) || age < 1 || age > 120) e[s.seatNumber + '.age'] = 'Age 1–120';
      if (!p.gender) e[s.seatNumber + '.gender'] = 'Choose';
    }
    if (!validPhone(phone.trim())) e.phone = 'Enter a valid 10-digit mobile number';
    if (!boarding) e.boarding = 'Choose a boarding point';
    if (!dropping) e.dropping = 'Choose a dropping point';
    const bad = ladiesViolations(Object.fromEntries(seats.map((s) => [s.seatNumber, pax[s.seatNumber].gender])), Object.fromEntries(seats.map((s) => [s.seatNumber, s.ladiesOnly])));
    if (bad.length) e.form = `Seats ${bad.join(', ')} are for women only. Choose another seat or passenger.`;
    const near = neighbourViolations(Object.fromEntries(seats.map((s) => [s.seatNumber, pax[s.seatNumber].gender])), Object.fromEntries(seats.map((s) => [s.seatNumber, s.genderOnly])));
    if (!bad.length && near.length) {
      const s0 = seats.find((s) => s.seatNumber === near[0]);
      e.form = s0?.genderOnly === 'MALE'
        ? `Seat ${near.join(', ')} is next to a man, so only a male passenger can take it. Choose another seat or passenger.`
        : s0?.genderOnly === 'FEMALE'
          ? `Seat ${near.join(', ')} is next to a lady, so only a female passenger can take it. Choose another seat or passenger.`
          : `Seat ${near.join(', ')} is not available. Choose another seat.`;
    }
    setErrors(e);
    return !Object.keys(e).length;
  };

  const getQuote = async (ev: FormEvent) => {
    ev.preventDefault();
    if (!validate()) return;
    setBusy(true);
    try { setQuote(await api.post<Quote>('/api/bus/bookings/quote', request())); } catch (e) { setErrors({ form: errorText(e) }); } finally { setBusy(false); }
  };

  const bookAndPay = async () => {
    if (!validate()) return;
    setBusy(true);
    try {
      const b = await api.post<{ id: number; bookingRef: string }>('/api/bus/bookings', request());
      const p = await api.post<PaymentView>(`/api/bus/bookings/${b.id}/pay`, { method: 'UPI' }, { 'Idempotency-Key': newIdempotencyKey('bus' + b.id) });
      if (p.status === 'SUCCESS') nav(`/trips/bus/${b.id}`);
      else setPayment({ p, id: b.id, ref: b.bookingRef });
    } catch (e) {
      setErrors({ form: errorText(e) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="seat-layout" onSubmit={getQuote} noValidate>
      <section className="stack">
        <div className="alert alert-info"><Icon name="clock" size={16} /> Seats {seats.map((s) => s.seatNumber).join(', ')} are held for you for about {minutesLeft} minutes.
          <button type="button" className="btn btn-sm" onClick={onBack}>Change seats</button></div>
        {seats.map((s, i) => {
          const p = pax[s.seatNumber];
          return (
            <fieldset key={s.seatNumber} className="card card-pad pax">
              <legend>Passenger {i + 1} · Seat {s.seatNumber}{s.ladiesOnly || s.genderOnly === 'FEMALE' ? ' · women only' : s.genderOnly === 'MALE' ? ' · men only' : ''} · {money(s.price)}</legend>
              {(saved.data?.length ?? 0) > 0 && (
                <div className="chips small">{saved.data!.map((sp) => (
                  <button type="button" key={sp.id} className="chip" onClick={() => upd(s.seatNumber, { name: sp.name, age: String(sp.age), gender: sp.gender })}>{sp.name}</button>
                ))}</div>
              )}
              <div className="form-grid">
                <div className="field"><label htmlFor={`n${i}`}>Full name</label><input id={`n${i}`} className="input" value={p.name} aria-invalid={!!errors[s.seatNumber + '.name']} onChange={(e) => upd(s.seatNumber, { name: e.target.value })} />
                  {errors[s.seatNumber + '.name'] && <div className="err">{errors[s.seatNumber + '.name']}</div>}</div>
                <div className="field"><label htmlFor={`a${i}`}>Age</label><input id={`a${i}`} className="input" inputMode="numeric" value={p.age} aria-invalid={!!errors[s.seatNumber + '.age']} onChange={(e) => upd(s.seatNumber, { age: e.target.value.replace(/\D/g, '').slice(0, 3) })} />
                  {errors[s.seatNumber + '.age'] && <div className="err">{errors[s.seatNumber + '.age']}</div>}</div>
                <div className="field"><label htmlFor={`g${i}`}>Gender</label>
                  <select id={`g${i}`} className="input" value={p.gender} aria-invalid={!!errors[s.seatNumber + '.gender']} onChange={(e) => upd(s.seatNumber, { gender: e.target.value })}>
                    <option value="">Choose</option><option value="FEMALE">Female</option><option value="MALE">Male</option><option value="OTHER">Other</option>
                  </select>{errors[s.seatNumber + '.gender'] && <div className="err">{errors[s.seatNumber + '.gender']}</div>}</div>
              </div>
              <label className="check small"><input type="checkbox" checked={p.save} onChange={(e) => upd(s.seatNumber, { save: e.target.checked })} />Save this passenger for next time</label>
            </fieldset>
          );
        })}
        <div className="card card-pad form-grid">
          <div className="field"><label htmlFor="bp">Boarding point</label>
            <select id="bp" className="input" value={boarding} onChange={(e) => { setBoarding(Number(e.target.value) || ''); setQuote(null); }}>
              {detail.boardingPoints.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select>
            {errors.boarding && <div className="err">{errors.boarding}</div>}</div>
          <div className="field"><label htmlFor="dp">Dropping point</label>
            <select id="dp" className="input" value={dropping} onChange={(e) => { setDropping(Number(e.target.value) || ''); setQuote(null); }}>
              {detail.droppingPoints.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select>
            {errors.dropping && <div className="err">{errors.dropping}</div>}</div>
          <div className="field"><label htmlFor="ph">Contact mobile</label>
            <input id="ph" className="input" inputMode="tel" value={phone} aria-invalid={!!errors.phone} onChange={(e) => setPhone(e.target.value.replace(/\D/g, '').slice(0, 10))} />
            {errors.phone && <div className="err">{errors.phone}</div>}</div>
          <div className="field"><label htmlFor="oc">Offer code</label>
            <input id="oc" className="input" placeholder={content.text('booking.offer_sample')} value={offer} onChange={(e) => { setOffer(e.target.value.toUpperCase()); setQuote(null); }} /></div>
          <label className="check"><input type="checkbox" checked={loyalty} onChange={(e) => { setLoyalty(e.target.checked); setQuote(null); }} />{content.text('booking.points_label')}</label>
        </div>
      </section>
      <aside className="card card-pad sticky-summary">
        <h3>Fare</h3>
        {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
        {quote ? (
          <dl className="kv">
            {(quote.seatFares ?? []).map((l) => <Row key={l.label} k={l.label} v={money(l.amount)} />)}
            <Row k="Base fare" v={money(quote.baseAmount)} />
            {quote.offerDiscount > 0 && <Row k={`Offer ${quote.offerCode ?? ''}`} v={'− ' + money(quote.offerDiscount)} />}
            {quote.corporateDiscount > 0 && <Row k="Corporate discount" v={'− ' + money(quote.corporateDiscount)} />}
            {quote.birthdayDiscount > 0 && <Row k={quote.birthdayLabel || 'Birthday discount'} v={'− ' + money(quote.birthdayDiscount)} />}
            {quote.loyaltyDiscount > 0 && <Row k="Reward points" v={'− ' + money(quote.loyaltyDiscount)} />}
            {quote.cashbackPoints > 0 && <Row k="Cashback points" v={String(quote.cashbackPoints)} />}
            {Number(quote.convenienceFee ?? 0) > 0 && <Row k={quote.feeLabel || 'Convenience fee'} v={money(quote.convenienceFee)} />}
            {taxLinesOf(quote).map((t) => <Row key={t.label} k={t.label} v={money(t.amount)} />)}
            <Row k="Total" v={money(quote.totalAmount)} strong />
          </dl>
        ) : <p className="muted">Fill in the passengers, then see the final fare with offers applied.</p>}
        {quote?.feeNote && Number(quote.convenienceFee ?? 0) > 0 && <p className="muted small">{quote.feeNote}</p>}
        {(quote?.notes ?? []).map((n) => <p key={n} className="muted small">• {n}</p>)}
        {!quote
          ? <button className="btn btn-primary btn-lg block" type="submit" disabled={busy}>{busy ? 'Checking…' : 'See final fare'}</button>
          : <button className="btn btn-primary btn-lg block" type="button" disabled={busy} onClick={bookAndPay}>{busy ? 'Booking…' : `Book and pay ${money(quote.totalAmount)}`}</button>}
        <p className="muted small"><RichText text={content.text('booking.fare_note')} /></p>
      </aside>
      {payment && (
        <PaymentDialog payment={payment.p} description={'Bus booking ' + payment.ref}
          onDone={(st) => { setPayment(null); if (st === 'SUCCESS') toast('Payment done. Your ticket is ready.'); else if (st) toast('Payment failed. You can retry from My trips.', true); nav(`/trips/bus/${payment.id}`); }} />
      )}
    </form>
  );
}

export function Row({ k, v, strong }: { k: string; v: React.ReactNode; strong?: boolean }) {
  return <><dt className={strong ? 'strong' : ''}>{k}</dt><dd className={strong ? 'strong' : ''}>{v}</dd></>;
}
