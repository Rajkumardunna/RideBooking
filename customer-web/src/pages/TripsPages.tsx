import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { API_BASE, newIdempotencyKey } from '../lib/api';
import { useAuth } from '../lib/auth';
import { useServices } from '../lib/data';
import { bookingTicketLink, date, dateTime, label, money, ticketLink, time, whatsappBookingUrl, whatsappTicketUrl } from '../lib/format';
import { Async, Empty, errorText, Modal, PaymentDialog, PaymentView, StatusBadge, toast, useAsync } from '../ui/components';
import { TaxLine, taxLinesOf } from '../lib/tax';
import { Icon } from '../ui/Icon';
import { Row } from './BusPages';

interface TripSummary { tripId: number; fromCity: string; toCity: string; departureAt: string; arrivalAt: string; operatorName: string; operatorPhone?: string; busName?: string; busNumber?: string; tripStatus: string; delayMinutes: number; boardingPoint?: string; droppingPoint?: string }
interface PassengerView { id: number; seatNumber: string; name: string; age: number; gender: string; fare: number; status: string; ticketNo?: string; qrValid: boolean; refundAmount?: number; qrToken?: string | null; qrContent?: string | null }
export interface BookingView {
  /** Status to show: COMPLETED once the trip is over; `status` itself stays CONFIRMED. */
  displayStatus?: string;
  id: number; bookingRef: string; status: string; trip: TripSummary; passengers: PassengerView[]; baseAmount: number; offerCode?: string;
  offerDiscount: number; birthdayDiscount?: number; birthdayLabel?: string; convenienceFee?: number; feeGstPercent?: number; feeGstAmount?: number; feeLabel?: string; gstLabel?: string; taxLines?: TaxLine[];
  totalAmount: number; refundedAmount?: number; createdAt: string; expiresAt?: string; paymentStatus?: string;
  /** Booking ticket (all seats, one QR); only for the booking's owner while a seat is valid. */
  ticketToken?: string | null; ticketQrContent?: string | null;
}
interface LocalRide { id: number; rideRef: string; status: string; vehicleType: string; estFare: number; finalFare?: number; requestedAt: string }
interface FrRequest { id: number; tripId: number; seats: number; currentPricePerSeat: number; agreedPricePerSeat?: number; status: string; createdAt: string }

const TABS = [['bus', 'Bus tickets', 'bus'], ['local', 'Local rides', 'bike'], ['carpool', 'FriendlyRide', 'car']] as const;

export function TripsPage() {
  const [sp, setSp] = useSearchParams();
  const { api } = useAuth();
  const services = useServices(api);
  // Bus tickets always show; Local rides and FriendlyRide only while turned on in Admin > Cities.
  const tabs = TABS.filter(([k]) => k === 'bus' || services[k]);
  const asked = (sp.get('tab') ?? 'bus') as (typeof TABS)[number][0];
  const tab = tabs.some(([k]) => k === asked) ? asked : 'bus';
  return (
    <div className="container page">
      <div className="page-head"><div><h1>My trips</h1><p className="muted">Bookings from the website and the mobile app appear here.</p></div></div>
      <div className="tabs" role="tablist">
        {tabs.length > 1 && tabs.map(([k, l, i]) => (
          <button key={k} role="tab" aria-selected={tab === k} className="tab" onClick={() => setSp({ tab: k })}><Icon name={i} size={16} /> {l}</button>
        ))}
      </div>
      {tab === 'bus' && <BusList />}
      {tab === 'local' && <LocalList />}
      {tab === 'carpool' && <CarpoolList />}
    </div>
  );
}

function BusList() {
  const { api } = useAuth();
  const [filter, setFilter] = useState<'upcoming' | 'past' | 'all'>('upcoming');
  const s = useAsync(() => api.get<BookingView[]>('/api/bus/bookings'), []);
  return (
    <>
      <div className="chips mb">
        {(['upcoming', 'past', 'all'] as const).map((f) => <button key={f} className={'chip' + (filter === f ? ' on' : '')} aria-pressed={filter === f} onClick={() => setFilter(f)}>{label(f)}</button>)}
      </div>
      <Async state={s}>
        {(all) => {
          const now = Date.now();
          const list = all.filter((b) => filter === 'all' || (filter === 'upcoming' ? new Date(b.trip?.departureAt).getTime() >= now : new Date(b.trip?.departureAt).getTime() < now));
          if (!list.length) return <Empty icon="ticket" title={filter === 'upcoming' ? 'No upcoming bus trips' : 'No bus bookings here'}><Link to="/bus/search">Search buses</Link></Empty>;
          return (
            <div className="card-list">
              {list.map((b) => (
                <Link key={b.id} to={`/trips/bus/${b.id}`} className="trip card linkcard">
                  <div className="trip-main">
                    <div><div className="trip-op">{b.trip?.fromCity} → {b.trip?.toCity}</div><div className="muted small">{dateTime(b.trip?.departureAt)} · {b.trip?.operatorName}</div></div>
                    <div className="muted small">{b.bookingRef} · {b.passengers.length} seat{b.passengers.length > 1 ? 's' : ''}</div>
                    <div className="trip-price"><StatusBadge value={b.displayStatus ?? b.status} /><b>{money(b.totalAmount)}</b></div>
                  </div>
                </Link>
              ))}
            </div>
          );
        }}
      </Async>
    </>
  );
}

function LocalList() {
  const { api } = useAuth();
  const s = useAsync(async () => {
    const r = await api.get<LocalRide[] | { content: LocalRide[] }>('/api/localride/rides');
    return Array.isArray(r) ? r : r.content ?? [];
  }, []);
  return (
    <Async state={s} empty={(l) => (l.length ? null : <Empty icon="bike" title="No local rides yet"><Link to="/ride">Book a ride</Link></Empty>)}>
      {(list) => (
        <div className="card-list">
          {list.map((r) => (
            <Link key={r.id} to={`/trips/local/${r.id}`} className="trip card linkcard">
              <div className="trip-main">
                <div><div className="trip-op">{label(r.vehicleType)} · {r.rideRef}</div><div className="muted small">{dateTime(r.requestedAt)}</div></div>
                <div className="trip-price"><StatusBadge value={r.status} /><b>{money(r.finalFare ?? r.estFare)}</b></div>
              </div>
            </Link>
          ))}
        </div>
      )}
    </Async>
  );
}

function CarpoolList() {
  const { api } = useAuth();
  const s = useAsync(() => api.get<FrRequest[]>('/api/friendlyride/requests'), []);
  const act = async (path: string, body?: unknown, ok = 'Done.') => {
    try { await api.post(path, body ?? {}); toast(ok); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  return (
    <Async state={s} empty={(l) => (l.length ? null : <Empty icon="car" title="No seat requests yet"><Link to="/carpool">Find a shared ride</Link></Empty>)}>
      {(list) => (
        <div className="card-list">
          {list.map((r) => (
            <article key={r.id} className="trip card">
              <div className="trip-main">
                <div><div className="trip-op">Ride #{r.tripId}</div><div className="muted small">Requested {dateTime(r.createdAt)}</div></div>
                <div>{r.seats} seat{r.seats > 1 ? 's' : ''} · {money(r.agreedPricePerSeat ?? r.currentPricePerSeat)} each</div>
                <div className="trip-price"><StatusBadge value={r.status} /></div>
              </div>
              <div className="trip-foot">
                {r.status === 'PENDING' && <span className="muted small">Waiting for the driver to answer.</span>}
                {r.status === 'COUNTERED' && <span className="text-warn small">The driver suggested {money(r.currentPricePerSeat)} per seat.</span>}
                <span className="spacer" />
                {r.status === 'COUNTERED' && <button className="btn btn-primary btn-sm" onClick={() => act(`/api/friendlyride/requests/${r.id}/accept`, undefined, 'Accepted. Your seat is confirmed.')}>Accept price</button>}
                {['PENDING', 'COUNTERED', 'ACCEPTED'].includes(r.status) && (
                  <button className="btn btn-danger btn-sm" onClick={() => { if (window.confirm('Cancel this seat request?')) act(`/api/friendlyride/requests/${r.id}/cancel`, {}, 'Request cancelled.'); }}>Cancel</button>
                )}
              </div>
            </article>
          ))}
        </div>
      )}
    </Async>
  );
}

interface CancelResult { totalRefund: number; refundStatus?: string; hoursBeforeDeparture: number; passengers?: { refund?: number; refundAmount?: number; feeRefund?: number; feeRefunded?: boolean }[] }

export function BusBookingPage() {
  const { id } = useParams();
  const { api } = useAuth();
  const s = useAsync(() => api.get<BookingView>(`/api/bus/bookings/${id}`), [id]);
  const [payment, setPayment] = useState<PaymentView | null>(null);
  const [cancel, setCancel] = useState<{ ids: number[]; preview: CancelResult } | null>(null);
  const [busy, setBusy] = useState(false);

  const pay = async (b: BookingView) => {
    try {
      const p = await api.post<PaymentView>(`/api/bus/bookings/${b.id}/pay`, { method: 'UPI' }, { 'Idempotency-Key': newIdempotencyKey('bus' + b.id) });
      if (p.status === 'SUCCESS') s.reload(); else setPayment(p);
    } catch (e) { toast(errorText(e), true); }
  };
  const releaseUnpaid = async (bookingId: number) => {
    setBusy(true);
    try {
      await api.post(`/api/bus/bookings/${bookingId}/release`);
      toast('The unpaid booking is cancelled.');
    } catch (e) { toast(errorText(e), true); } finally { setBusy(false); s.reload(); }
  };
  const previewCancel = async (ids: number[]) => {
    try {
      const preview = await api.post<CancelResult>(`/api/bus/bookings/${id}/cancel/preview`, { passengerIds: ids });
      setCancel({ ids, preview });
    } catch (e) { toast(errorText(e), true); }
  };
  const confirmCancel = async () => {
    if (!cancel) return;
    setBusy(true);
    try {
      const r = await api.post<CancelResult>(`/api/bus/bookings/${id}/cancel`, { passengerIds: cancel.ids, reason: 'Cancelled on website' });
      toast(`Cancelled. Refund ${money(r.totalRefund)} (${label(r.refundStatus)}).`);
      setCancel(null);
      s.reload();
    } catch (e) { toast(errorText(e), true); } finally { setBusy(false); }
  };

  return (
    <div className="container page narrow">
      <Link to="/trips" className="btn btn-ghost back"><Icon name="arrow" className="flip" />My trips</Link>
      <Async state={s}>
        {(b) => {
          const active = b.passengers.filter((p) => p.status === 'CONFIRMED');
          const future = new Date(b.trip.departureAt).getTime() > Date.now();
          return (
            <div className="stack">
              <div className="ticket card">
                <div className="ticket-top">
                  <div><div className="muted small">{b.bookingRef}</div><h1>{b.trip.fromCity} → {b.trip.toCity}</h1>
                    <div className="muted">{b.trip.operatorName}{b.trip.busName ? ' · ' + b.trip.busName : ''}{b.trip.busNumber ? ' · ' + b.trip.busNumber : ''}</div></div>
                  <StatusBadge value={b.displayStatus ?? b.status} />
                </div>
                <div className="ticket-times">
                  <div><div className="muted small">Departs</div><b>{time(b.trip.departureAt)}</b><div className="small">{dateTime(b.trip.departureAt)}</div><div className="small muted">{b.trip.boardingPoint}</div></div>
                  <Icon name="arrow" />
                  <div><div className="muted small">Arrives</div><b>{time(b.trip.arrivalAt)}</b><div className="small muted">{b.trip.droppingPoint}</div></div>
                </div>
                {b.trip.delayMinutes > 0 && <div className="alert alert-warn">Running {b.trip.delayMinutes} minutes late.</div>}
                <div className="table-wrap">
                  <table className="table">
                    <thead><tr><th>Seat</th><th>Passenger</th><th>Ticket</th><th>Status</th><th className="num">Fare</th></tr></thead>
                    <tbody>
                      {b.passengers.map((p) => (
                        <tr key={p.id}><td>{p.seatNumber}</td><td>{p.name}<div className="muted small">{p.age} · {label(p.gender)}</div></td>
                          <td><span className="mono">{p.ticketNo ?? '—'}</span>{p.qrToken && p.status === 'CONFIRMED' && <TicketLinks p={p} b={b} />}</td><td><StatusBadge value={b.displayStatus === 'COMPLETED' && p.status === 'CONFIRMED' ? 'COMPLETED' : p.status} /></td><td className="num">{money(p.fare)}</td></tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <dl className="kv">
                  {b.offerDiscount > 0 && <Row k={`Offer ${b.offerCode ?? ''}`} v={'− ' + money(b.offerDiscount)} />}
                  {Number(b.birthdayDiscount ?? 0) > 0 && <Row k={b.birthdayLabel || 'Birthday discount'} v={'− ' + money(b.birthdayDiscount)} />}
                  {Number(b.convenienceFee ?? 0) > 0 && <Row k={b.feeLabel || 'Convenience fee'} v={money(b.convenienceFee)} />}
                  {taxLinesOf(b).map((t) => <Row key={t.label} k={t.label} v={money(t.amount)} />)}
                  <Row k="Total" v={money(b.totalAmount)} strong />
                  <Row k="Payment" v={label(b.paymentStatus ?? '—')} />
                  {Number(b.refundedAmount ?? 0) > 0 && <Row k="Refunded" v={money(b.refundedAmount)} />}
                  {b.trip.operatorPhone && <Row k="Operator phone" v={<a href={'tel:' + b.trip.operatorPhone}>{b.trip.operatorPhone}</a>} />}
                </dl>
                {active.length > 0 && <p className="muted small">At boarding, show the ticket QR (in the app, the ticket page or the PDF) or tell the staff your ticket number.</p>}
              </div>
              {b.ticketToken && active.length > 1 && <BookingTicketLinks b={b} />}
              <div className="row">
                {b.status === 'PENDING_PAYMENT' && <button className="btn btn-primary" onClick={() => pay(b)}>Pay {money(b.totalAmount)}</button>}
                {b.status === 'PENDING_PAYMENT' && <button className="btn" disabled={busy} onClick={() => releaseUnpaid(b.id)}>Cancel booking</button>}
                {future && active.length > 0 && <button className="btn btn-danger" onClick={() => previewCancel(active.map((p) => p.id))}>Cancel {active.length > 1 ? 'all seats' : 'ticket'}</button>}
                {future && active.length > 1 && active.map((p) => <button key={p.id} className="btn btn-sm" onClick={() => previewCancel([p.id])}>Cancel seat {p.seatNumber}</button>)}
              </div>
              {payment && <PaymentDialog payment={payment} description={'Bus booking ' + b.bookingRef} onDone={(st) => { setPayment(null); if (st === 'SUCCESS') toast('Payment done. Your ticket is confirmed.'); s.reload(); }} />}
              {cancel && (
                <Modal title="Cancel and refund" onClose={() => setCancel(null)}
                  footer={<><button className="btn" onClick={() => setCancel(null)}>Keep ticket</button><button className="btn btn-danger" disabled={busy} onClick={confirmCancel}>{busy ? 'Cancelling…' : 'Cancel now'}</button></>}>
                  <p>You will get back <b>{money(cancel.preview.totalRefund)}</b> under the operator's cancellation policy
                    ({Math.round(cancel.preview.hoursBeforeDeparture)} hours before departure).</p>
                  {Number(b.convenienceFee ?? 0) > 0 && !(cancel.preview.passengers ?? []).some((x) => x.feeRefunded) &&
                    <p className="muted small">The {(b.feeLabel || 'convenience fee').toLowerCase()}{Number(b.feeGstAmount ?? 0) > 0 ? ` and its ${b.gstLabel || 'GST'}` : ''} is not refunded.</p>}
                  <p className="muted small">This cannot be undone.</p>
                </Modal>
              )}
            </div>
          );
        }}
      </Async>
    </div>
  );
}

/** All seats of the booking together: one page, one PDF, one WhatsApp share, one QR for the bus staff. */
function BookingTicketLinks({ b }: { b: BookingView }) {
  const token = b.ticketToken as string;
  const seats = b.passengers.filter((p) => p.status === 'CONFIRMED').map((p) => p.seatNumber);
  const link = bookingTicketLink(b.ticketQrContent, token, window.location.origin);
  const pdf = `${API_BASE}/api/public/booking-tickets/${encodeURIComponent(token)}/tickets.pdf`;
  const wa = whatsappBookingUrl({ from: b.trip.fromCity, to: b.trip.toCity, when: `${date(b.trip.departureAt)} ${time(b.trip.departureAt)}`, seats, bookingRef: b.bookingRef, link, pdf });
  return (
    <section className="card card-pad stack" aria-label="All tickets of this booking">
      <div><b>All tickets together ({seats.length} {seats.length === 1 ? 'seat' : 'seats'})</b>
        <div className="muted small">One page and one PDF with every seat of this booking, and one QR. The bus staff scan it once to board all seats.</div></div>
      <div className="row">
        <a className="btn btn-primary" href={link} target="_blank" rel="noreferrer">View all tickets</a>
        <a className="btn" href={pdf} target="_blank" rel="noreferrer">PDF (all seats)</a>
        <a className="btn" href={wa} target="_blank" rel="noreferrer">Share all on WhatsApp</a>
      </div>
    </section>
  );
}

/** Open the ticket page, download the PDF or send the ticket on WhatsApp. */
function TicketLinks({ p, b }: { p: PassengerView; b: { trip: { fromCity: string; toCity: string; departureAt: string } } }) {
  const token = p.qrToken as string;
  const link = ticketLink(p.qrContent, token, window.location.origin);
  const pdf = `${API_BASE}/api/public/tickets/${encodeURIComponent(token)}/ticket.pdf`;
  const wa = whatsappTicketUrl({ from: b.trip.fromCity, to: b.trip.toCity, when: `${date(b.trip.departureAt)} ${time(b.trip.departureAt)}`, seat: p.seatNumber, ticketNo: p.ticketNo, link, pdf });
  return (
    <div className="row small" style={{ gap: 8, marginTop: 4 }}>
      <a href={link} target="_blank" rel="noreferrer">View ticket</a>
      <a href={pdf} target="_blank" rel="noreferrer">PDF</a>
      <a href={wa} target="_blank" rel="noreferrer" aria-label={`Share seat ${p.seatNumber} ticket on WhatsApp`}>WhatsApp</a>
    </div>
  );
}
