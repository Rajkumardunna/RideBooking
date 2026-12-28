import { FormEvent, Fragment, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { API_BASE, normalizePage } from '../lib/api';
import { useAuth } from '../lib/auth';
import { dateTime, label, money, whatsappBookingUrl, whatsappTicketUrl } from '../lib/format';
import { Async, Empty, errorText, Modal, StatusBadge, toast, useAsync } from '../ui/components';
import { useRoadLine } from '../lib/roadLine';
import { TaxLine, taxLinesOf } from '../lib/tax';
import { Icon } from '../ui/Icon';
import { LatLng, Marker, TileMap } from '../ui/TileMap';

/* Customer features that the mobile app already had and the website lacked:
   notifications, saved places, devices, reward points and rating, trip sharing, ride rating and the help chatbot. */

interface Notice { id: number; title: string; body: string; createdAt: string; readAt?: string | null }

export function NotificationsPage() {
  const { api } = useAuth();
  const s = useAsync(async () => normalizePage<Notice>(await api.get('/api/notifications')).items, []);
  const read = async (n: Notice) => {
    if (n.readAt) return;
    try { await api.post(`/api/notifications/${n.id}/read`); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  return (
    <div className="container page narrow">
      <div className="page-head"><div><h1>Notifications</h1><p className="muted">Booking, payment, ride and support updates.</p></div></div>
      <Async state={s} empty={(l) => (l.length ? null : <Empty icon="bell" title="No notifications yet" />)}>
        {(list) => (
          <ul className="plain list">
            {list.map((n) => (
              <li key={n.id}>
                <button className="as-btn notice" aria-label={(n.readAt ? '' : 'Unread: ') + n.title} onClick={() => read(n)}>
                  <div className={n.readAt ? '' : 'notice-unread'}>{n.title}</div>
                  <div>{n.body}</div>
                  <div className="muted small">{dateTime(n.createdAt)}{n.readAt ? '' : ' · tap to mark as read'}</div>
                </button>
              </li>
            ))}
          </ul>
        )}
      </Async>
    </div>
  );
}

export interface SavedPlace { id: number; label: string; address: string; latitude: number; longitude: number }

/** Saved places on the account page: see and remove. New places are saved from the LocalRide map. */
export function SavedPlacesSection() {
  const { api } = useAuth();
  const s = useAsync(() => api.get<SavedPlace[]>('/api/me/places'), []);
  const remove = async (p: SavedPlace) => {
    try { await api.del(`/api/me/places/${p.id}`); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  return (
    <section className="card card-pad">
      <h2>Saved places</h2>
      <Async state={s} empty={(l) => (l.length ? null : <p className="muted">Save Home, Work or any pickup point from the <Link to="/ride">LocalRide</Link> map.</p>)}>
        {(list) => <ul className="plain list">{list.map((p) => <li key={p.id} className="row between"><span><b>{p.label}</b> <span className="muted small">· {p.address}</span></span>
          <button className="btn btn-sm btn-ghost" aria-label={'Remove ' + p.label} onClick={() => remove(p)}>Remove</button></li>)}</ul>}
      </Async>
    </section>
  );
}

/** On the LocalRide page: use a saved place as pickup or drop, or save the chosen point. */
export function SavedPlacePicker({ pickup, drop, onPickup, onDrop }: { pickup: LatLng | null; drop: LatLng | null; onPickup: (p: LatLng) => void; onDrop: (p: LatLng) => void }) {
  const { api } = useAuth();
  const s = useAsync(() => api.get<SavedPlace[]>('/api/me/places'), []);
  const [saving, setSaving] = useState<LatLng | null>(null);
  const [name, setName] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const save = async (e: FormEvent) => {
    e.preventDefault();
    if (!saving) return;
    if (name.trim().length < 2) return setErr('Give the place a short name, for example Home.');
    try {
      await api.post('/api/me/places', { label: name.trim(), address: `${name.trim()} (${saving.lat.toFixed(5)}, ${saving.lng.toFixed(5)})`, latitude: saving.lat, longitude: saving.lng });
      setSaving(null); setName(''); setErr(null); s.reload();
      toast('Place saved.');
    } catch (x) { setErr(errorText(x)); }
  };
  const places = s.data ?? [];
  return (
    <div className="stack">
      {places.length > 0 && (
        <div className="row" role="group" aria-label="Saved places">
          {places.map((p) => {
            const at = { lat: p.latitude, lng: p.longitude };
            return <button key={p.id} type="button" className="btn btn-sm" onClick={() => (pickup && !drop ? onDrop(at) : onPickup(at))}><Icon name="pin" />{p.label}</button>;
          })}
        </div>
      )}
      <div className="row">
        {pickup && <button type="button" className="btn btn-sm btn-ghost" onClick={() => setSaving(pickup)}>Save pickup</button>}
        {drop && <button type="button" className="btn btn-sm btn-ghost" onClick={() => setSaving(drop)}>Save drop</button>}
      </div>
      {saving && (
        <Modal title="Save this place" onClose={() => setSaving(null)}>
          <form className="stack" onSubmit={save} noValidate>
            <div className="field"><label htmlFor="sp-name">Name</label><input id="sp-name" className="input" maxLength={40} value={name} onChange={(e) => setName(e.target.value)} /></div>
            {err && <div className="alert alert-bad" role="alert">{err}</div>}
            <button className="btn btn-primary">Save place</button>
          </form>
        </Modal>
      )}
    </div>
  );
}

interface Session { id: string; deviceName?: string; platform?: string; ipAddress?: string; lastSeenAt?: string; active: boolean; current: boolean }

export function DevicesSection() {
  const { api } = useAuth();
  const s = useAsync(() => api.get<Session[]>('/api/me/sessions'), []);
  const out = async (d: Session) => {
    try { await api.del(`/api/me/sessions/${d.id}`); toast('That device is logged out.'); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  return (
    <section className="card card-pad">
      <h2>Logged-in devices</h2>
      <Async state={s}>
        {(list) => <ul className="plain list">{list.filter((d) => d.active).map((d) => (
          <li key={d.id} className="row between">
            <span>{d.deviceName || label(d.platform ?? 'Unknown device')}{d.current && <b> · this device</b>}
              <span className="muted small"> · {d.ipAddress ?? '-'} · {d.lastSeenAt ? dateTime(d.lastSeenAt) : ''}</span></span>
            {!d.current && <button className="btn btn-sm btn-ghost" onClick={() => out(d)}>Log out</button>}
          </li>))}</ul>}
      </Async>
    </section>
  );
}

interface Loyalty { balance: number; history: { id: number; points: number; txnType: string; reference?: string; createdAt: string }[] }

export function RewardsSection() {
  const { api } = useAuth();
  const s = useAsync(async () => {
    const [loyalty, rating] = await Promise.all([api.get<Loyalty>('/api/bus/loyalty'), api.get<{ average: number; count: number }>('/api/rides/ratings/me')]);
    return { loyalty, rating };
  }, []);
  return (
    <section className="card card-pad">
      <h2>Reward points and rating</h2>
      <Async state={s}>
        {({ loyalty, rating }) => (
          <div className="stack">
            <div className="row"><Icon name="star" /><span><b>{loyalty.balance}</b> reward points</span>
              <span className="muted small">· your rating {rating.count ? `${Number(rating.average).toFixed(1)} from ${rating.count} ride${rating.count === 1 ? '' : 's'}` : 'not rated yet'}</span></div>
            {loyalty.history.length > 0 && <ul className="plain list small">{loyalty.history.slice(0, 5).map((h) => (
              <li key={h.id} className="row between"><span>{label(h.txnType)} {h.reference ? <span className="muted">· {h.reference}</span> : null}</span>
                <span>{h.points > 0 ? '+' : ''}{h.points} · <span className="muted">{dateTime(h.createdAt)}</span></span></li>))}</ul>}
          </div>
        )}
      </Async>
    </section>
  );
}

/** Share a live trip link with someone. rideType is LOCAL or FRIENDLY (the ride-sharing API's names). */
export function ShareTripButton({ rideType, rideId }: { rideType: 'LOCAL' | 'FRIENDLY'; rideId: number }) {
  const { api } = useAuth();
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ name: '', phone: '' });
  const [link, setLink] = useState<{ url: string; until: string; smsSent: boolean } | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const create = async () => {
    if (form.phone && !/^[6-9][0-9]{9}$/.test(form.phone)) return setErr('Enter a valid 10-digit mobile number, or leave it empty.');
    setErr(null);
    try {
      const r = await api.post<{ token: string; expiresAt: string; shareUrl?: string | null }>('/api/rides/share',
        { rideType, rideId, contactName: form.name.trim() || undefined, contactPhone: form.phone || undefined });
      setLink({ url: r.shareUrl || `${window.location.origin}/share/${r.token}`, until: r.expiresAt, smsSent: !!form.phone && !!r.shareUrl });
    } catch (x) { setErr(errorText(x)); }
  };
  const close = () => { setOpen(false); setLink(null); setForm({ name: '', phone: '' }); };
  return (
    <>
      <button className="btn btn-sm" onClick={() => setOpen(true)}><Icon name="route" />Share trip</button>
      {open && (
        <Modal title="Share your trip" onClose={close}>
          {link ? (
            <div className="stack">
              <p>Anyone with this link can follow the ride until {dateTime(link.until)}. It never shows phone numbers.</p>
              <input className="input" readOnly value={link.url} aria-label="Share link" onFocus={(e) => e.target.select()} />
              {link.smsSent && <p className="muted small">An SMS with the link was also requested for your contact.</p>}
              <button className="btn btn-primary" onClick={async () => { try { await navigator.clipboard.writeText(link.url); toast('Link copied.'); } catch { toast('Copy the link from the box.', true); } }}>Copy link</button>
            </div>
          ) : (
            <div className="stack">
              <div className="field"><label htmlFor="sh-n">Contact name <span className="muted">(optional)</span></label><input id="sh-n" className="input" maxLength={80} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
              <div className="field"><label htmlFor="sh-p">Send by SMS to <span className="muted">(optional)</span></label><input id="sh-p" className="input" inputMode="tel" maxLength={10} value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value.replace(/\D/g, '') })} /></div>
              {err && <div className="alert alert-bad" role="alert">{err}</div>}
              <button className="btn btn-primary" onClick={create}>Create link</button>
            </div>
          )}
        </Modal>
      )}
    </>
  );
}

/** Rate the other person after a completed ride. */
export function RateRideButton({ rideType, rideId, who, toUserId }: { rideType: 'LOCAL' | 'FRIENDLY'; rideId: number; who: string; toUserId?: number }) {
  const { api } = useAuth();
  const [open, setOpen] = useState(false);
  const [stars, setStars] = useState(5);
  const [comment, setComment] = useState('');
  const [done, setDone] = useState(false);
  const send = async () => {
    try {
      await api.post('/api/rides/ratings', { rideType, rideId, toUserId, rating: stars, comment: comment.trim() || undefined });
      setDone(true); setOpen(false); toast('Thanks for rating.');
    } catch (x) { toast(errorText(x), true); }
  };
  if (done) return null;
  return (
    <>
      <button className="btn btn-sm" onClick={() => setOpen(true)}><Icon name="star" />Rate {who}</button>
      {open && (
        <Modal title={`Rate your ${who}`} onClose={() => setOpen(false)}>
          <div className="stack">
            <div className="row" role="radiogroup" aria-label="Stars">
              {[1, 2, 3, 4, 5].map((i) => <button key={i} type="button" role="radio" aria-checked={stars === i} aria-label={`${i} star${i > 1 ? 's' : ''}`} className={'btn btn-sm' + (i <= stars ? ' btn-primary' : '')} onClick={() => setStars(i)}>★</button>)}
            </div>
            <div className="field"><label htmlFor="rt-c">Comment <span className="muted">(optional)</span></label><textarea id="rt-c" className="input" maxLength={500} value={comment} onChange={(e) => setComment(e.target.value)} /></div>
            <button className="btn btn-primary" onClick={send}>Send rating</button>
          </div>
        </Modal>
      )}
    </>
  );
}

interface ShareView { rideType: string; rideRef?: string; status: string; from?: string; to?: string; departureAt?: string;
  pickup?: { address: string; lat: number; lng: number }; drop?: { address: string; lat: number; lng: number };
  driver?: { firstName: string; vehicle: string; lat?: number; lng?: number; locationUpdatedAt?: string }; linkExpiresAt: string }

/** Public page opened from a trip-share link (no sign-in). Refreshes every 15 seconds. */
export function SharedTripPage() {
  const { token = '' } = useParams();
  const { api } = useAuth();
  const s = useAsync(() => api.pub<ShareView>('GET', `/api/public/share/${encodeURIComponent(token)}`), [token]);
  const line = useRoadLine(s.data?.pickup, s.data?.drop);
  const reload = s.reload;
  useEffect(() => { const t = setInterval(reload, 15000); return () => clearInterval(t); }, [reload]);
  return (
    <div className="container page narrow">
      <h1>Shared trip</h1>
      <Async state={s}>
        {(v) => {
          const markers: Marker[] = [];
          if (v.pickup) markers.push({ lat: v.pickup.lat, lng: v.pickup.lng, kind: 'pickup', label: 'Pickup' });
          if (v.drop) markers.push({ lat: v.drop.lat, lng: v.drop.lng, kind: 'drop', label: 'Drop' });
          if (v.driver?.lat != null && v.driver.lng != null) markers.push({ lat: v.driver.lat, lng: v.driver.lng, kind: 'driver', label: 'Driver' });
          const center = markers[markers.length - 1] ?? null;
          return (
            <div className="stack">
              <div className="row between"><b>{v.rideRef ?? `${v.from ?? ''} → ${v.to ?? ''}`}</b><StatusBadge value={v.status} /></div>
              {center && <div className="card"><TileMap center={{ lat: center.lat, lng: center.lng }} zoom={13} markers={markers} line={line} height={300} label="Trip map" /></div>}
              {v.driver && <p>Driver {v.driver.firstName} · {v.driver.vehicle}{v.driver.locationUpdatedAt ? <span className="muted small"> · location {dateTime(v.driver.locationUpdatedAt)}</span> : null}</p>}
              <p className="muted small">This link works until {dateTime(v.linkExpiresAt)}. In an emergency call 112.</p>
            </div>
          );
        }}
      </Async>
    </div>
  );
}

interface ChatReply { matched: boolean; answer: string; offerTicket: boolean; suggestedCategory?: string; topics?: string[] }

/** Help chatbot (answers from the admin-managed intents) with a hand-off to a support ticket. */
export function ChatbotPanel({ onTicket }: { onTicket: (category?: string) => void }) {
  const { api } = useAuth();
  const [msgs, setMsgs] = useState<{ me: boolean; text: string; reply?: ChatReply }[]>([]);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const ask = async (q: string) => {
    if (!q.trim() || busy) return;
    setMsgs((m) => [...m, { me: true, text: q.trim() }]);
    setText(''); setBusy(true);
    try {
      const r = await api.post<ChatReply>('/api/chatbot/ask', { message: q.trim(), role: 'CUSTOMER', language: 'en' });
      setMsgs((m) => [...m, { me: false, text: r.answer, reply: r }]);
    } catch (x) { toast(errorText(x), true); } finally { setBusy(false); }
  };
  const last = msgs.length ? msgs[msgs.length - 1].reply : undefined;
  return (
    <section className="card card-pad stack" aria-label="Help assistant">
      <h2>Quick help</h2>
      <div className="thread" aria-live="polite">
        {msgs.length === 0 && <p className="muted">Ask about bookings, refunds, payments or rides. If I can't help, you can open a ticket.</p>}
        {msgs.map((m, i) => <div key={i} className={'bubble' + (m.me ? '' : ' staff')}>{m.text}</div>)}
      </div>
      {last?.topics && last.topics.length > 0 && <div className="row">{last.topics.map((t) => <button key={t} className="btn btn-sm btn-ghost" onClick={() => ask(t)}>{label(t)}</button>)}</div>}
      {last?.offerTicket && <button className="btn btn-sm" onClick={() => onTicket(last.suggestedCategory)}>Open a support ticket</button>}
      <form className="row" onSubmit={(e) => { e.preventDefault(); ask(text); }}>
        <label className="sr-only" htmlFor="cb-q">Your question</label>
        <input id="cb-q" className="input grow" maxLength={500} placeholder="Type your question" value={text} onChange={(e) => setText(e.target.value)} />
        <button className="btn btn-primary" disabled={busy}>Ask</button>
      </form>
    </section>
  );
}

/** Status shown on a ticket page: Completed once the trip is over (the server sends ARRIVED). */
const ticketStatus = (t: { valid: boolean; status: string; tripStatus: string }) =>
  !t.valid ? t.status : t.tripStatus === 'ARRIVED' ? 'COMPLETED' : 'CONFIRMED';

interface PublicTicket { bookingRef: string; ticketNo?: string; status: string; valid: boolean; boardedAt?: string; passengerName: string; age: number; gender: string;
  seatNumber: string; fare: number; fromCity: string; toCity: string; departureAt: string; arrivalAt: string; operatorName: string; busName?: string;
  busNumber?: string; ac: boolean; boardingPoint?: string; droppingPoint?: string; tripStatus: string; delayMinutes: number;
  convenienceFee?: number; feeGst?: number; feeLabel?: string; gstLabel?: string; gstin?: string | null; ticketGst?: number; taxLines?: TaxLine[] }

/** Public ticket page: opened by scanning the ticket QR or from the WhatsApp message (no sign-in). */
export function TicketPage() {
  const { token = '' } = useParams();
  const { api } = useAuth();
  const s = useAsync(() => api.pub<PublicTicket>('GET', `/api/public/tickets/${encodeURIComponent(token)}`), [token]);
  const base = `${API_BASE}/api/public/tickets/${encodeURIComponent(token)}`;
  return (
    <div className="container page narrow">
      <h1>Bus ticket</h1>
      <Async state={s}>
        {(t) => {
          const link = window.location.href;
          const wa = whatsappTicketUrl({ from: t.fromCity, to: t.toCity, when: dateTime(t.departureAt), seat: t.seatNumber, ticketNo: t.ticketNo, link, pdf: base + '/ticket.pdf' });
          return (
            <div className="card card-pad stack">
              <div className="row between"><b>{t.fromCity} → {t.toCity}</b><StatusBadge value={ticketStatus(t)} /></div>
              {t.boardedAt && <div className="alert alert-info">Boarded {dateTime(t.boardedAt)}</div>}
              {!t.valid && !t.boardedAt && <div className="alert alert-warn">This ticket is not valid for boarding.</div>}
              <dl className="kv">
                <dt>Passenger</dt><dd>{t.passengerName} ({t.age}, {label(t.gender)})</dd>
                <dt>Seat</dt><dd><b>{t.seatNumber}</b></dd>
                <dt>Ticket no.</dt><dd className="mono">{t.ticketNo ?? '—'}</dd>
                <dt>Booking ref.</dt><dd className="mono">{t.bookingRef}</dd>
                <dt>Departure</dt><dd>{dateTime(t.departureAt)}{t.delayMinutes > 0 ? ` · ${t.delayMinutes} min late` : ''}</dd>
                <dt>Arrival</dt><dd>{dateTime(t.arrivalAt)}</dd>
                <dt>Boarding point</dt><dd>{t.boardingPoint ?? '—'}</dd>
                <dt>Dropping point</dt><dd>{t.droppingPoint ?? '—'}</dd>
                <dt>Operator</dt><dd>{t.operatorName}</dd>
                <dt>Bus</dt><dd>{[t.busName, t.busNumber].filter(Boolean).join(' · ')}{t.ac ? ' (AC)' : ''}</dd>
                <dt>Fare</dt><dd>{money(t.fare)}</dd>
                {Number(t.convenienceFee ?? 0) > 0 && <><dt>{t.feeLabel || 'Convenience fee'}</dt><dd>{money(t.convenienceFee)}</dd></>}
                {taxLinesOf(t).map((x) => <Fragment key={x.label}><dt>{x.label}</dt><dd>{money(x.amount)}</dd></Fragment>)}
                {t.gstin && <><dt>GSTIN</dt><dd className="mono">{t.gstin}</dd></>}
              </dl>
              {t.valid && <img src={base + '/qr.png'} alt={`QR code for ticket ${t.ticketNo ?? ''}`} width={200} height={200} style={{ alignSelf: 'center' }} />}
              {t.valid && <p className="muted small" style={{ textAlign: 'center' }}>Show this QR to the bus staff when you board.</p>}
              <div className="row">
                <a className="btn btn-primary" href={base + '/ticket.pdf'} target="_blank" rel="noreferrer">Download PDF</a>
                <a className="btn" href={wa} target="_blank" rel="noreferrer">Share on WhatsApp</a>
              </div>
            </div>
          );
        }}
      </Async>
    </div>
  );
}

interface PublicBookingTicket { bookingRef: string; status: string; valid: boolean; validSeats: number; boardedSeats: number; fromCity: string; toCity: string;
  departureAt: string; arrivalAt: string; operatorName: string; busName?: string; busNumber?: string; ac: boolean; boardingPoint?: string;
  droppingPoint?: string; tripStatus: string; delayMinutes: number; tickets: PublicTicket[];
  convenienceFee?: number; feeGst?: number; feeLabel?: string; gstLabel?: string; gstin?: string | null; ticketGst?: number; taxLines?: TaxLine[] }

/** Booking ticket page: every seat of one booking with ONE QR (opened from the booking QR or the WhatsApp message; no sign-in). */
export function BookingTicketPage() {
  const { token = '' } = useParams();
  const { api } = useAuth();
  const s = useAsync(() => api.pub<PublicBookingTicket>('GET', `/api/public/booking-tickets/${encodeURIComponent(token)}`), [token]);
  const base = `${API_BASE}/api/public/booking-tickets/${encodeURIComponent(token)}`;
  return (
    <div className="container page narrow">
      <h1>Bus tickets</h1>
      <Async state={s}>
        {(b) => {
          const seats = b.tickets.filter((t) => t.valid).map((t) => t.seatNumber);
          const wa = whatsappBookingUrl({ from: b.fromCity, to: b.toCity, when: dateTime(b.departureAt), seats: seats.length ? seats : b.tickets.map((t) => t.seatNumber),
            bookingRef: b.bookingRef, link: window.location.href, pdf: base + '/tickets.pdf' });
          return (
            <div className="card card-pad stack">
              <div className="row between"><b>{b.fromCity} → {b.toCity}</b><StatusBadge value={ticketStatus(b)} /></div>
              {b.boardedSeats > 0 && <div className="alert alert-info">{b.boardedSeats} of {b.tickets.length} seats boarded</div>}
              {!b.valid && <div className="alert alert-warn">These tickets are not valid for boarding.</div>}
              <dl className="kv">
                <dt>Booking ref.</dt><dd className="mono">{b.bookingRef}</dd>
                <dt>Departure</dt><dd>{dateTime(b.departureAt)}{b.delayMinutes > 0 ? ` · ${b.delayMinutes} min late` : ''}</dd>
                <dt>Arrival</dt><dd>{dateTime(b.arrivalAt)}</dd>
                <dt>Boarding point</dt><dd>{b.boardingPoint ?? '—'}</dd>
                <dt>Dropping point</dt><dd>{b.droppingPoint ?? '—'}</dd>
                <dt>Operator</dt><dd>{b.operatorName}</dd>
                <dt>Bus</dt><dd>{[b.busName, b.busNumber].filter(Boolean).join(' · ')}{b.ac ? ' (AC)' : ''}</dd>
              </dl>
              <div className="table-wrap">
                <table className="table">
                  <caption className="sr-only">Seats in this booking</caption>
                  <thead><tr><th>Seat</th><th>Passenger</th><th>Ticket no.</th><th>Status</th><th className="num">Fare</th></tr></thead>
                  <tbody>
                    {b.tickets.map((t) => (
                      <tr key={t.ticketNo ?? t.seatNumber}><td><b>{t.seatNumber}</b></td><td>{t.passengerName}<div className="muted small">{t.age} · {label(t.gender)}</div></td>
                        <td className="mono">{t.ticketNo ?? '—'}</td><td><StatusBadge value={t.boardedAt ? 'BOARDED' : ticketStatus(t)} /></td><td className="num">{money(t.fare)}</td></tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {(Number(b.convenienceFee ?? 0) > 0 || taxLinesOf(b).length > 0) && (
                <dl className="kv">
                  <dt>Seat fares</dt><dd>{money(b.tickets.reduce((a, t) => a + Number(t.fare ?? 0), 0))}</dd>
                  {Number(b.convenienceFee ?? 0) > 0 && <><dt>{b.feeLabel || 'Convenience fee'}</dt><dd>{money(b.convenienceFee)}</dd></>}
                  {taxLinesOf(b).map((x) => <Fragment key={x.label}><dt>{x.label}</dt><dd>{money(x.amount)}</dd></Fragment>)}
                  {b.gstin && <><dt>GSTIN</dt><dd className="mono">{b.gstin}</dd></>}
                </dl>
              )}
              {b.valid && <img src={base + '/qr.png'} alt={`QR code for all seats of booking ${b.bookingRef}`} width={220} height={220} style={{ alignSelf: 'center' }} />}
              {b.valid && <p className="muted small" style={{ textAlign: 'center' }}>One QR for all {b.validSeats} {b.validSeats === 1 ? 'seat' : 'seats'}. Show it to the bus staff when you board.</p>}
              <div className="row">
                <a className="btn btn-primary" href={base + '/tickets.pdf'} target="_blank" rel="noreferrer">Download PDF (all seats)</a>
                <a className="btn" href={wa} target="_blank" rel="noreferrer">Share on WhatsApp</a>
              </div>
            </div>
          );
        }}
      </Async>
    </div>
  );
}
