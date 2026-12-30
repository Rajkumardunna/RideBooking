import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { newIdempotencyKey } from '../lib/api';
import { useAuth } from '../lib/auth';
import { useCities } from '../lib/data';
import { dateTime, duration, label, money } from '../lib/format';
import { Async, errorText, PaymentDialog, PaymentView, StatusBadge, toast, useAsync, useRequireLogin } from '../ui/components';
import { Icon } from '../ui/Icon';
import { LatLng, Marker, TileMap } from '../ui/TileMap';
import { useRoadLine } from '../lib/roadLine';
import { LaunchText, launchLang, launchText } from '../lib/launch';
import { Row } from './BusPages';
import { RateRideButton, SavedPlacePicker, ShareTripButton } from './MorePages';
import { ReportBlockButton } from './SafetyPages';
import { rememberSplashStateAt } from '../lib/routePlaces';

interface Fare { total: number; [k: string]: unknown }
interface Option { vehicleType: string; fare: Fare; pickupEtaMinutes?: number; availableDrivers: number; open?: boolean; serviceHours?: string }

/** Older backends leave "open" out: treat that as open. */
export const isOpen = (o: Pick<Option, 'open'>) => o.open !== false;

/** Line under a vehicle: closed hours first, then drivers nearby. */
export function optionNote(o: Option): string {
  if (!isOpen(o)) return o.serviceHours ? `Not running now · ${o.serviceHours.replace('-', ' to ')}` : 'Not running now';
  return o.availableDrivers ? `${o.availableDrivers} nearby · ${o.pickupEtaMinutes ?? '–'} min away` : 'No drivers nearby now';
}
interface Estimate { cityId: number; cityName: string; distanceKm: number; tripMinutes: number; options: Option[]; firstRideText?: LaunchText | null }

const VEH: Record<string, { name: string; icon: string }> = { BIKE: { name: 'Bike', icon: 'bike' }, AUTO: { name: 'Auto', icon: 'auto' }, CAB: { name: 'Cab', icon: 'car' } };
const PENDING = 'rb.web.localride';

export function LocalRidePage() {
  const { api, user } = useAuth();
  const nav = useNavigate();
  const requireLogin = useRequireLogin();
  const { cities: all } = useCities(api);
  const cities = all.filter((c) => c.localRideEnabled !== false);
  const saved = (() => { try { return JSON.parse(sessionStorage.getItem(PENDING) ?? 'null'); } catch { return null; } })();
  const [cityId, setCityId] = useState<number | ''>(saved?.cityId ?? '');
  const [pickup, setPickup] = useState<LatLng | null>(saved?.pickup ?? null);
  const [drop, setDrop] = useState<LatLng | null>(saved?.drop ?? null);
  const [est, setEst] = useState<Estimate | null>(null);
  const [type, setType] = useState<string>(saved?.type ?? 'AUTO');
  const [pay, setPay] = useState<'CASH' | 'UPI'>(saved?.pay ?? 'CASH');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [locating, setLocating] = useState(false);

  const city = cities.find((c) => c.id === cityId) ?? null;
  const center: LatLng = pickup ?? (city ? { lat: city.latitude, lng: city.longitude } : { lat: 17.385, lng: 78.4867 });

  useEffect(() => { if (!cityId && cities.length) setCityId(cities[0].id); }, [cities, cityId]);
  useEffect(() => { setEst(null); }, [pickup?.lat, pickup?.lng, drop?.lat, drop?.lng]);

  const pick = (p: LatLng) => { setErr(null); if (!pickup || (pickup && drop)) { setPickup(p); setDrop(null); } else setDrop(p); };

  const useMyLocation = () => {
    if (!navigator.geolocation) return setErr('This browser cannot share location. Tap the map instead.');
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      (pos) => { setLocating(false); setPickup({ lat: pos.coords.latitude, lng: pos.coords.longitude }); setDrop(null); rememberSplashStateAt(pos.coords.latitude, pos.coords.longitude); },
      () => { setLocating(false); setErr('Location permission was not given. Tap the map to set pickup.'); },
      { timeout: 10000 });
  };

  const estimate = async () => {
    if (!pickup || !drop) return;
    setBusy(true);
    setErr(null);
    const body = { pickupLat: pickup.lat, pickupLng: pickup.lng, dropLat: drop.lat, dropLng: drop.lng };
    try {
      const e = user ? await api.post<Estimate>('/api/localride/estimate', body) : await api.pub<Estimate>('POST', '/api/public/localride/estimate', body);
      setEst(e);
      const usable = e.options.filter(isOpen);
      if (!usable.some((o) => o.vehicleType === type) && usable[0]) setType(usable[0].vehicleType);
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const book = async () => {
    if (!pickup || !drop) return;
    sessionStorage.setItem(PENDING, JSON.stringify({ cityId, pickup, drop, type, pay }));
    if (!requireLogin('book')) return;
    setBusy(true);
    setErr(null);
    try {
      const r = await api.post<{ ride: { id: number } }>('/api/localride/rides',
        { vehicleType: type, pickupLat: pickup.lat, pickupLng: pickup.lng, dropLat: drop.lat, dropLng: drop.lng, paymentMethod: pay });
      sessionStorage.removeItem(PENDING);
      nav(`/trips/local/${r.ride.id}`);
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };

  const markers: Marker[] = [];
  if (pickup) markers.push({ ...pickup, kind: 'pickup', label: 'Pickup' });
  if (drop) markers.push({ ...drop, kind: 'drop', label: 'Drop' });
  const line = useRoadLine(pickup, drop);

  return (
    <div className="container page">
      <div className="page-head">
        <div><h1>LocalRide</h1><p className="muted">Bike, Auto or Cab inside the city. Tap the map: first your pickup, then your drop.</p></div>
        <div className="row">
          <label className="sr-only" htmlFor="lr-city">City</label>
          <select id="lr-city" className="input" style={{ width: 200 }} value={cityId} onChange={(e) => { setCityId(Number(e.target.value) || ''); setPickup(null); setDrop(null); }}>
            {cities.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </select>
          <button className="btn" onClick={useMyLocation} disabled={locating}><Icon name="gps" />{locating ? 'Finding you…' : 'Use my location'}</button>
        </div>
      </div>
      <div className="ride-layout">
        <div className="card map-card">
          <TileMap center={center} zoom={pickup ? 14 : 12} markers={markers} line={line} onPick={pick} height={460} label="Map. Click to set pickup, then drop." />
          <div className="map-hint">{!pickup ? 'Tap the map to set your pickup' : !drop ? 'Now tap your drop point' : 'Tap again to start over'}</div>
        </div>
        <aside className="card card-pad sticky-summary" aria-live="polite">
          <h2>Your ride</h2>
          <ol className="steps-list">
            <li className={pickup ? 'done' : ''}><Icon name={pickup ? 'check' : 'target'} size={16} />Pickup {pickup ? 'set' : 'not set'}</li>
            <li className={drop ? 'done' : ''}><Icon name={drop ? 'check' : 'pin'} size={16} />Drop {drop ? 'set' : 'not set'}</li>
          </ol>
          {user && <SavedPlacePicker pickup={pickup} drop={drop} onPickup={(p) => { setPickup(p); setDrop(null); }} onDrop={setDrop} />}
          {err && <div className="alert alert-bad" role="alert">{err}</div>}
          {!est ? (
            <button className="btn btn-primary btn-lg block" disabled={!pickup || !drop || busy} onClick={estimate}>{busy ? 'Checking…' : 'See prices'}</button>
          ) : (
            <>
              <p className="muted small">{est.cityName} · {Number(est.distanceKm).toFixed(1)} km · about {duration(est.tripMinutes)}</p>
              {est.firstRideText && <div className="alert alert-info"><b>{launchText(est.firstRideText, launchLang(user?.preferredLanguage))}</b></div>}
              <div className="veh-list" role="radiogroup" aria-label="Vehicle">
                {est.options.map((o) => (
                  <button key={o.vehicleType} role="radio" aria-checked={type === o.vehicleType} disabled={!isOpen(o)} className={'veh' + (type === o.vehicleType ? ' on' : '')} onClick={() => setType(o.vehicleType)}>
                    <Icon name={VEH[o.vehicleType]?.icon ?? 'car'} size={24} />
                    <span className="veh-name">{VEH[o.vehicleType]?.name ?? label(o.vehicleType)}
                      <small className="muted">{optionNote(o)}</small></span>
                    <b>{Number(o.fare.firstRideDiscount ?? 0) > 0 && <s className="muted small">{money(Number(o.fare.total) + Number(o.fare.firstRideDiscount))}</s>} {money(o.fare.total)}</b>
                  </button>
                ))}
              </div>
              <div className="seg small mt" role="radiogroup" aria-label="Payment">
                <button role="radio" aria-checked={pay === 'CASH'} className={'seg-btn' + (pay === 'CASH' ? ' on' : '')} onClick={() => setPay('CASH')}>Cash</button>
                <button role="radio" aria-checked={pay === 'UPI'} className={'seg-btn' + (pay === 'UPI' ? ' on' : '')} onClick={() => setPay('UPI')}>Pay online</button>
              </div>
              <button className="btn btn-primary btn-lg block mt" disabled={busy || !est.options.some((o) => o.vehicleType === type && isOpen(o))} onClick={book}>
                {busy ? 'Booking…' : user ? `Book ${VEH[type]?.name ?? type}` : 'Sign in to book'}</button>
              {!user && <p className="muted small">Your pickup and drop stay saved while you sign in.</p>}
            </>
          )}
        </aside>
      </div>
    </div>
  );
}

interface RideView {
  ride: { id: number; rideRef: string; status: string; vehicleType: string; estFare: number; finalFare?: number; cancellationFee?: number; paymentMethod: string; paymentStatus: string; pickupLat: number; pickupLng: number; dropLat: number; dropLng: number; requestedAt: string };
  rideOtp?: string; person?: { userId?: number; name?: string; rating?: number; driverLat?: number; driverLng?: number }; vehicle?: Record<string, unknown>; etaMinutes?: number; firstRideText?: LaunchText | null;
}

const ACTIVE = ['SEARCHING', 'ACCEPTED', 'ARRIVED', 'STARTED'];

export function LocalRideTrackPage() {
  const { id } = useParams();
  const { api, user } = useAuth();
  const s = useAsync(() => api.get<RideView>(`/api/localride/rides/${id}`), [id]);
  const [payment, setPayment] = useState<PaymentView | null>(null);
  const status = s.data?.ride.status;
  const ride = s.data?.ride;
  const line = useRoadLine(ride && { lat: ride.pickupLat, lng: ride.pickupLng }, ride && { lat: ride.dropLat, lng: ride.dropLng });
  useEffect(() => {
    if (!status || !ACTIVE.includes(status)) return;
    const t = window.setInterval(() => { api.get<RideView>(`/api/localride/rides/${id}`).then(s.setData).catch(() => {}); }, 5000);
    return () => window.clearInterval(t);
  }, [status, id, api]); // eslint-disable-line react-hooks/exhaustive-deps

  const cancel = async () => {
    const reason = window.prompt('Why are you cancelling? (optional)') ?? undefined;
    if (reason === undefined) return;
    try { await api.post(`/api/localride/rides/${id}/cancel`, { reason }); toast('Ride cancelled.'); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  const payOnline = async () => {
    try {
      const p = await api.post<PaymentView>(`/api/localride/rides/${id}/pay`, { method: 'UPI' }, { 'Idempotency-Key': newIdempotencyKey('lr' + id) });
      if (p.status === 'SUCCESS') s.reload(); else setPayment(p);
    } catch (e) { toast(errorText(e), true); }
  };

  return (
    <div className="container page narrow">
      <Link to="/trips?tab=local" className="btn btn-ghost back"><Icon name="arrow" className="flip" />My trips</Link>
      <Async state={s}>
        {(v) => {
          const r = v.ride;
          const markers: Marker[] = [{ lat: r.pickupLat, lng: r.pickupLng, kind: 'pickup', label: 'Pickup' }, { lat: r.dropLat, lng: r.dropLng, kind: 'drop', label: 'Drop' }];
          if (v.person?.driverLat != null && v.person.driverLng != null) markers.push({ lat: v.person.driverLat, lng: v.person.driverLng, kind: 'driver', label: 'Driver' });
          return (
            <div className="stack">
              <div className="row between"><h1>{VEH[r.vehicleType]?.name ?? r.vehicleType} ride</h1><StatusBadge value={r.status} /></div>
              <div className="card"><TileMap center={{ lat: r.pickupLat, lng: r.pickupLng }} zoom={13} markers={markers} line={line} height={300} label="Ride map" /></div>
              {v.firstRideText && <div className="alert alert-info"><b>{launchText(v.firstRideText, launchLang(user?.preferredLanguage))}</b></div>}
              {r.status === 'SEARCHING' && <div className="alert alert-info"><span className="spinner sm" /> Looking for a driver near you… this page updates by itself.</div>}
              {v.rideOtp && ['ACCEPTED', 'ARRIVED'].includes(r.status) && <div className="otp-box">Share this code with your driver to start: <b>{v.rideOtp}</b></div>}
              <div className="card card-pad">
                <dl className="kv">
                  <Row k="Ride" v={r.rideRef} />
                  <Row k="Requested" v={dateTime(r.requestedAt)} />
                  {v.person?.name && <Row k="Driver" v={v.person.name} />}
                  {v.vehicle && <Row k="Vehicle" v={[v.vehicle.color, v.vehicle.model, v.vehicle.registrationNumber].filter((x) => x && x !== 'null').join(' · ')} />}
                  {v.etaMinutes != null && <Row k="Arrives in" v={`${v.etaMinutes} min`} />}
                  <Row k="Estimated fare" v={money(r.estFare)} />
                  {r.finalFare != null && <Row k="Final fare" v={money(r.finalFare)} strong />}
                  {Number(r.cancellationFee ?? 0) > 0 && <Row k="Cancellation fee" v={money(r.cancellationFee)} />}
                  <Row k="Payment" v={`${r.paymentMethod === 'CASH' ? 'Cash' : 'Online'} · ${label(r.paymentStatus)}`} />
                </dl>
              </div>
              <div className="row">
                {['SEARCHING', 'ACCEPTED', 'ARRIVED'].includes(r.status) && <button className="btn btn-danger" onClick={cancel}>Cancel ride</button>}
                {r.status === 'COMPLETED' && r.paymentMethod !== 'CASH' && r.paymentStatus !== 'PAID' && <button className="btn btn-primary" onClick={payOnline}>Pay {money(r.finalFare ?? r.estFare)}</button>}
                {r.status === 'COMPLETED' && r.paymentMethod === 'CASH' && r.paymentStatus !== 'PAID' && <p className="muted">Please pay the driver in cash.</p>}
              </div>
              <div className="row">
                {['ACCEPTED', 'ARRIVED', 'STARTED'].includes(r.status) && <ShareTripButton rideType="LOCAL" rideId={r.id} />}
                {r.status === 'COMPLETED' && <RateRideButton rideType="LOCAL" rideId={r.id} who="driver" />}
              </div>
              {v.person?.userId != null && r.status !== 'SEARCHING' && <ReportBlockButton userId={v.person.userId} rideType="LOCAL_RIDE" rideId={r.id} who="driver" />}
              {payment && <PaymentDialog payment={payment} description={'Local ride ' + r.rideRef} onDone={(st) => { setPayment(null); if (st === 'SUCCESS') toast('Payment done.'); s.reload(); }} />}
            </div>
          );
        }}
      </Async>
    </div>
  );
}
