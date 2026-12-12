import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { useCities } from '../lib/data';
import { date as fmtDate, money, time } from '../lib/format';
import { Async, Empty, errorText, Modal, toast, useAsync, useRequireLogin } from '../ui/components';
import { Icon } from '../ui/Icon';
import { CarpoolSearchForm } from './SearchForms';

export interface FrTripView {
  trip: { id: number; departureAt: string; seatPrice: number; availableSeats: number; totalSeats: number; fromText?: string; toText?: string; notes?: string; status: string };
  fromCity: string; toCity: string; driverName: string; driverRating?: number; driverRatingCount: number;
  vehicle?: Record<string, unknown>; maxSeatPrice?: number;
}

export function CarpoolPage() {
  const { api, user } = useAuth();
  const [sp, setSp] = useSearchParams();
  const { cities } = useCities(api);
  const from = Number(sp.get('from')) || 0;
  const to = Number(sp.get('to')) || 0;
  const date = sp.get('date') ?? '';
  const seats = Math.max(1, Math.min(7, Number(sp.get('seats')) || 1));
  const ready = !!(from && to && date);
  const name = (id: number) => cities.find((c) => c.id === id)?.name ?? '…';
  const [open, setOpen] = useState<FrTripView | null>(null);

  const results = useAsync(async () => {
    if (!ready) return [] as FrTripView[];
    const q = `?fromCityId=${from}&toCityId=${to}&date=${date}&seats=${seats}`;
    return user ? api.get<FrTripView[]>('/api/friendlyride/search' + q) : api.pub<FrTripView[]>('GET', '/api/public/friendlyride/search' + q);
  }, [from, to, date, seats, !!user]);

  return (
    <div className="container page">
      <div className="page-head">
        <div><h1>FriendlyRide</h1><p className="muted">Share a car between cities. Drivers are verified by RideBokking; you agree the seat price with the driver.</p></div>
      </div>
      <div className="card card-pad">
        <CarpoolSearchForm key={sp.toString()} initial={{ from: from || undefined, to: to || undefined, date: date || undefined, seats }}
          onSearch={(q) => setSp({ from: String(q.from), to: String(q.to), date: q.date, seats: String(q.seats) })} />
      </div>

      {ready && (
        <section className="mt" aria-label="Rides" aria-busy={results.loading}>
          <h2 className="section-title">{name(from)} → {name(to)} · {fmtDate(date)}</h2>
          <Async state={results} empty={(l) => (l.length ? null : <Empty icon="car" title="No shared rides on this day">Try another date. New rides are offered by drivers every day.</Empty>)}>
            {(list) => (
              <div className="card-list">
                {list.map((v) => (
                  <article key={v.trip.id} className="trip card">
                    <div className="trip-main">
                      <div><div className="trip-op">{time(v.trip.departureAt)} <span className="muted small">{fmtDate(v.trip.departureAt)}</span></div>
                        <div className="muted small">{v.trip.fromText || v.fromCity} → {v.trip.toText || v.toCity}</div></div>
                      <div><div><Icon name="driver" size={15} /> {v.driverName}</div>
                        <div className="rating small"><Icon name="star" size={13} />{Number(v.driverRating ?? 0).toFixed(1)} <span className="muted">({v.driverRatingCount})</span></div></div>
                      <div className="trip-price"><span className="muted small">per seat</span><b>{money(v.trip.seatPrice)}</b></div>
                    </div>
                    <div className="trip-foot">
                      <span className="muted">{v.trip.availableSeats} of {v.trip.totalSeats} seats free</span>
                      {v.vehicle && <span className="muted small">{vehicleText(v.vehicle)}</span>}
                      <span className="spacer" />
                      <button className="btn btn-primary" onClick={() => setOpen(v)}>View ride</button>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </Async>
        </section>
      )}
      {user && <p className="mt"><Link to="/trips?tab=carpool">See my seat requests →</Link></p>}
      {open && <CarpoolTripModal v={open} seats={seats} onClose={() => setOpen(null)} />}
    </div>
  );
}

export function vehicleText(v: Record<string, unknown>) {
  return [v.make, v.model, v.color].filter(Boolean).join(' ') || String(v.vehicleType ?? '');
}

function CarpoolTripModal({ v, seats: initialSeats, onClose }: { v: FrTripView; seats: number; onClose: () => void }) {
  const { api } = useAuth();
  const requireLogin = useRequireLogin();
  const [seats, setSeats] = useState(Math.min(initialSeats, v.trip.availableSeats));
  const [price, setPrice] = useState(String(Number(v.trip.seatPrice)));
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  const send = async () => {
    if (!requireLogin('book')) return;
    const p = Number(price);
    if (!(p > 0)) return setErr('Enter a price per seat.');
    if (v.maxSeatPrice && p > Number(v.maxSeatPrice)) return setErr(`The highest allowed price is ${money(v.maxSeatPrice)} per seat.`);
    setBusy(true);
    setErr(null);
    try {
      await api.post(`/api/friendlyride/trips/${v.trip.id}/requests`, { seats, pricePerSeat: p });
      setDone(true);
      toast('Request sent. The driver will accept or suggest a price.');
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal title={`${v.fromCity} → ${v.toCity}`} onClose={onClose}
      footer={done ? <Link className="btn btn-primary" to="/trips?tab=carpool">See my requests</Link>
        : <><button className="btn" onClick={onClose}>Close</button><button className="btn btn-primary" disabled={busy} onClick={send}>{busy ? 'Sending…' : 'Request seats'}</button></>}>
      <dl className="kv">
        <dt>Departs</dt><dd>{fmtDate(v.trip.departureAt)}, {time(v.trip.departureAt)}</dd>
        {v.trip.fromText && <><dt>Pickup</dt><dd>{v.trip.fromText}</dd></>}
        {v.trip.toText && <><dt>Drop</dt><dd>{v.trip.toText}</dd></>}
        <dt>Driver</dt><dd>{v.driverName} · ★ {Number(v.driverRating ?? 0).toFixed(1)}</dd>
        {v.vehicle && <><dt>Car</dt><dd>{vehicleText(v.vehicle)}</dd></>}
        <dt>Asking price</dt><dd>{money(v.trip.seatPrice)} per seat</dd>
        {v.trip.notes && <><dt>Notes</dt><dd>{v.trip.notes}</dd></>}
      </dl>
      {!done && (
        <div className="form-grid mt">
          <div className="field"><label htmlFor="frs">Seats</label>
            <select id="frs" className="input" value={seats} onChange={(e) => setSeats(Number(e.target.value))}>
              {Array.from({ length: Math.max(1, Math.min(7, v.trip.availableSeats)) }, (_, i) => i + 1).map((n) => <option key={n}>{n}</option>)}
            </select></div>
          <div className="field"><label htmlFor="frp">Your price per seat (₹)</label>
            <input id="frp" className="input" inputMode="decimal" value={price} onChange={(e) => setPrice(e.target.value.replace(/[^\d.]/g, ''))} />
            <div className="hint">You can offer a different price. The driver can accept or counter.</div></div>
        </div>
      )}
      {err && <div className="alert alert-bad mt" role="alert">{err}</div>}
    </Modal>
  );
}
