import { FormEvent, ReactNode, useEffect, useRef, useState } from 'react';
import { query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { Check, DataTable, KeyValues, Modal, PageHeader, SelectField, StatusBadge, TextField, dateTime, errorText, money, useAsync } from '../ui/components';
import { ApiTable } from '../ui/resource';
import { Trip } from './TripsPage';

interface PassengerView { id: number; seatNumber: string; name: string; age: number; gender: string; assistance?: string; fare: number; status: string; ticketNo: string; boardedAt?: string; refundAmount?: number; listedForResale: boolean }
interface TripSummary { tripId: number; fromCity: string; toCity: string; departureAt: string; busNumber: string; tripStatus: string; boardingPoint?: string; droppingPoint?: string }
export interface BookingView {
  id: number; bookingRef: string; status: string; source?: string; trip: TripSummary; passengers: PassengerView[]; baseAmount: number; offerCode?: string;
  offerDiscount?: number; totalAmount: number; refundedAmount: number; createdAt: string; confirmedAt?: string; cancelledAt?: string; paymentStatus?: string;
}
export const BOOKING_STATUSES = ['', 'PENDING_PAYMENT', 'CONFIRMED', 'PARTIALLY_CANCELLED', 'CANCELLED', 'EXPIRED', 'FAILED'];

export function BookingsPage() {
  const [status, setStatus] = useState('');
  const [ref, setRef] = useState('');
  const [open, setOpen] = useState<BookingView | null>(null);
  return (
    <>
      <PageHeader title="Bookings" subtitle="Bookings and cancellations for your trips only. Refunds follow your cancellation tiers; trip cancellation refunds 100%." />
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Status" value={status} onChange={setStatus} options={BOOKING_STATUSES.map((s) => ({ value: s, label: s ? s.replace(/_/g, ' ') : 'Any' }))} />
          <TextField label="Booking reference" value={ref} onChange={(v) => setRef(v.trim().toUpperCase())} placeholder="e.g. BTB…" />
        </div>
        <ApiTable<BookingView> path={(page) => '/api/operator/bookings' + query({ status, ref, page })} caption="Bookings" emptyText="No bookings found"
          columns={bookingColumns((b) => setOpen(b))} />
      </div>
      {open && <BookingDetail booking={open} onClose={() => setOpen(null)} />}
    </>
  );
}

export function bookingColumns(onOpen: (b: BookingView) => void) {
  return [
    { key: 'ref', header: 'Reference', render: (b: BookingView) => <span className="mono">{b.bookingRef}</span> },
    { key: 'trip', header: 'Trip', render: (b: BookingView) => <>{b.trip?.fromCity} → {b.trip?.toCity}<div className="small muted">{dateTime(b.trip?.departureAt)}</div></> },
    { key: 'pax', header: 'Seats', render: (b: BookingView) => (b.passengers ?? []).map((p) => p.seatNumber).join(', ') },
    { key: 'total', header: 'Amount', render: (b: BookingView) => <>{money(b.totalAmount)}{Number(b.refundedAmount) > 0 && <div className="small muted">refunded {money(b.refundedAmount)}</div>}</> },
    { key: 'status', header: 'Status', render: (b: BookingView) => <StatusBadge value={b.status} /> },
    { key: 'created', header: 'Booked', render: (b: BookingView) => dateTime(b.createdAt) },
    { key: 'act', header: '', render: (b: BookingView) => <button className="btn btn-sm" onClick={() => onOpen(b)}>Details</button> },
  ];
}

export function BookingDetail({ booking: b, onClose, actions }: { booking: BookingView; onClose: () => void; actions?: ReactNode }) {
  return (
    <Modal title={'Booking ' + b.bookingRef} onClose={onClose} footer={<>{actions}<button className="btn btn-primary" onClick={onClose}>Close</button></>}>
      <div className="stack">
        <KeyValues data={{ Status: b.status, Trip: `${b.trip?.fromCity} → ${b.trip?.toCity}`, Departure: dateTime(b.trip?.departureAt), Bus: b.trip?.busNumber,
          'Boarding point': b.trip?.boardingPoint, 'Dropping point': b.trip?.droppingPoint, 'Base amount': money(b.baseAmount),
          Offer: b.offerCode ? `${b.offerCode} (−${money(b.offerDiscount)})` : undefined, Total: money(b.totalAmount), Refunded: money(b.refundedAmount), Payment: b.paymentStatus }} />
        <DataTable<PassengerView> rows={b.passengers} rowKey={(p) => p.id} caption="Passengers"
          columns={[
            { key: 'seat', header: 'Seat', render: (p) => <b>{p.seatNumber}</b> },
            { key: 'name', header: 'Name', render: (p) => `${p.name} (${p.gender}, ${p.age})` },
            { key: 'fare', header: 'Fare', render: (p) => money(p.fare) },
            { key: 'status', header: 'Status', render: (p) => <StatusBadge value={p.status} /> },
            { key: 'refund', header: 'Refund', render: (p) => (p.refundAmount ? money(p.refundAmount) : '—') },
            { key: 'boarded', header: 'Boarded', render: (p) => (p.boardedAt ? dateTime(p.boardedAt) : '—') },
          ]} />
      </div>
    </Modal>
  );
}

// ---------------- Boarding ----------------

/** One seat of a booking QR scan (the booking QR boards all seats of the booking at once). */
interface SeatScan { seatNumber: string; passengerName: string; age: number; gender?: string; assistance?: string; ticketNo?: string; result: string; message: string; boardedAt?: string }
interface ScanResult { result: 'BOARDED' | 'DUPLICATE' | 'WRONG_TRIP' | 'INVALID' | 'PREVIEW' | string; message: string; seatNumber?: string; passengerName?: string; gender?: string; assistance?: string; ticketNo?: string; boardedAt?: string;
  bookingRef?: string; seats?: SeatScan[] | null }

/**
 * A seat ticket QR is "RBT:" + token, a booking QR (all seats) is "RBB:" + token; both may also be links (…/t/<token>, …/b/<token>).
 * Scanners often add spaces or newlines; people may type only the token (the server finds seat or booking).
 */
export function normaliseQr(raw: string): string {
  const t = raw.trim();
  if (!t) return '';
  if (/^https?:\/\//i.test(t)) return t; // ticket link QR; the server reads the token from it
  if (/^RBB:/i.test(t)) return 'RBB:' + t.slice(4).trim();
  return /^RBT:/i.test(t) ? 'RBT:' + t.slice(4).trim() : 'RBT:' + t;
}

export const CHOOSE_SEATS_KEY = 'rb.operator.boarding.chooseSeats';

export function BoardingPage() {
  const { api } = useAuth();
  const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const tomorrow = new Date(Date.now() + 86400000).toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const { data: trips } = useAsync(() => api.get<Trip[]>('/api/operator/trips' + query({ from: today, to: tomorrow })), []);
  const [tripId, setTripId] = useState('');
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [last, setLast] = useState<ScanResult | null>(null);
  const [err, setErr] = useState('');
  const [history, setHistory] = useState<(ScanResult & { at: string })[]>([]);
  const inputRef = useRef<HTMLInputElement>(null);
  // Option: for a booking QR, first show the seats and let staff tick who boards now (default: board all at once).
  const [choose, setChooseState] = useState(() => { try { return localStorage.getItem(CHOOSE_SEATS_KEY) === '1'; } catch { return false; } });
  const setChoose = (v: boolean) => { setChooseState(v); try { localStorage.setItem(CHOOSE_SEATS_KEY, v ? '1' : '0'); } catch { /* private mode */ } };
  const [pending, setPending] = useState<{ qr: string; result: ScanResult; picked: string[] } | null>(null);

  const send = async (qr: string, extra: { preview?: boolean; seats?: string[] }) => {
    setBusy(true); setErr('');
    try {
      const r = await api.post<ScanResult>('/api/operator/boarding/scan', { tripId: tripId ? Number(tripId) : null, qr, ...extra });
      const ready = (r.seats ?? []).filter((x) => x.result === 'READY').map((x) => x.seatNumber);
      if (r.result === 'PREVIEW' && ready.length > 0) {
        setPending({ qr, result: r, picked: ready });
        setLast(null);
      } else {
        setPending(null);
        setLast(r);
        setHistory((h) => [{ ...r, at: new Date().toISOString() }, ...h].slice(0, 20));
      }
      setCode('');
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); inputRef.current?.focus(); }
  };
  const scan = async (raw: string) => {
    const qr = normaliseQr(raw);
    if (!qr || qr === 'RBT:') { setErr('Scan or type the ticket QR code'); return; }
    await send(qr, choose ? { preview: true } : {});
  };
  const boardPicked = () => {
    if (!pending) return;
    if (pending.picked.length === 0) { setErr('Tick at least one seat'); return; }
    void send(pending.qr, { seats: pending.picked });
  };
  const togglePick = (seat: string, on: boolean) => setPending((p) => p && { ...p, picked: on ? [...p.picked, seat] : p.picked.filter((x) => x !== seat) });
  const submit = (e: FormEvent) => { e.preventDefault(); void scan(code); };
  const tone = last?.result === 'BOARDED' ? 'alert-ok' : last?.result === 'DUPLICATE' ? 'alert-warn' : 'alert-bad';

  return (
    <>
      <PageHeader title="Boarding Scan" subtitle="Scan the passenger's ticket QR. A booking QR (all seats) boards every valid seat of that booking at once, or only the seats you tick when the choose option is on. A ticket can board only once; resold tickets' old QR codes are refused." />
      <div className="grid grid-2">
        <form className="card card-pad stack" onSubmit={submit}>
          <SelectField label="Trip (recommended)" value={tripId} onChange={setTripId}
            options={[{ value: '', label: 'Any of my trips' }, ...(trips ?? []).filter((t) => t.status !== 'CANCELLED').map((t) => ({ value: String(t.id), label: `${dateTime(t.departureAt)} · trip #${t.id}` }))]}
            hint="With a trip chosen, tickets for other trips are shown as WRONG TRIP." />
          <label className="field"><span>Ticket QR code</span>
            <input ref={inputRef} className="input mono" autoFocus value={code} onChange={(e) => setCode(e.target.value)} placeholder="RBT:… (USB/Bluetooth scanners type here)" aria-describedby="qr-help" /></label>
          <span id="qr-help" className="small muted">Most QR scanners work like a keyboard and press Enter by themselves.</span>
          <Check label="Booking QR: let me choose which seats board now" checked={choose} onChange={setChoose} />
          <span className="small muted">Off (default): one scan of a booking QR boards every valid seat. On: you see the seats first and tick who is boarding; the others can board later with the same QR.</span>
          {err && <div className="alert alert-bad" role="alert">{err}</div>}
          <div className="row">
            <button className="btn btn-primary" type="submit" disabled={busy}>{busy ? 'Checking…' : 'Check ticket'}</button>
            <CameraScan onCode={(c) => void scan(c)} />
          </div>
        </form>
        <div className="card card-pad stack" aria-live="polite">
          {pending ? (
            <>
              <div className="alert alert-warn" style={{ fontSize: 18, fontWeight: 700 }}>Choose seats – {pending.result.message}</div>
              <KeyValues data={{ Booking: pending.result.bookingRef, Assistance: pending.result.assistance }} />
              <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0 }}>
                <legend className="small muted">Tick the passengers who are boarding now</legend>
                {(pending.result.seats ?? []).map((x) => x.result === 'READY'
                  ? <Check key={x.seatNumber} label={`Seat ${x.seatNumber} – ${x.passengerName} (${x.age}${x.gender ? ', ' + x.gender.toLowerCase() : ''})${x.assistance ? ' · ' + x.assistance : ''}`}
                      checked={pending.picked.includes(x.seatNumber)} onChange={(on) => togglePick(x.seatNumber, on)} />
                  : <div key={x.seatNumber} className="small muted">Seat {x.seatNumber} – {x.passengerName}: {x.message}</div>)}
              </fieldset>
              <div className="row">
                <button type="button" className="btn btn-primary" disabled={busy || pending.picked.length === 0} onClick={boardPicked}>
                  {busy ? 'Boarding…' : `Board ${pending.picked.length} selected`}</button>
                <button type="button" className="btn" disabled={busy} onClick={() => { setPending(null); inputRef.current?.focus(); }}>Cancel</button>
              </div>
            </>
          ) : last ? (
            <>
              <div className={'alert ' + tone} style={{ fontSize: 18, fontWeight: 700 }}>{last.result.replace('_', ' ')} – {last.message}</div>
              {last.seats?.length ? (
                <>
                  <KeyValues data={{ Booking: last.bookingRef, Seats: String(last.seats.length), Assistance: last.assistance }} />
                  <DataTable rows={last.seats} caption={`Seats in booking ${last.bookingRef ?? ''}`} rowKey={(x) => x.ticketNo ?? x.seatNumber}
                    columns={[
                      { key: 'seat', header: 'Seat', render: (x) => <b>{x.seatNumber}</b> },
                      { key: 'name', header: 'Passenger', render: (x) => `${x.passengerName} (${x.age}${x.gender ? ', ' + x.gender.toLowerCase() : ''})` },
                      { key: 'result', header: 'Result', render: (x) => <StatusBadge value={x.result} /> },
                      { key: 'msg', header: 'Note', render: (x) => [x.message, x.assistance].filter(Boolean).join(' · ') },
                    ]} />
                </>
              ) : (
                <KeyValues data={{ Seat: last.seatNumber, Passenger: last.passengerName, Gender: last.gender, Assistance: last.assistance, Ticket: last.ticketNo, 'Boarded at': dateTime(last.boardedAt) }} />
              )}
            </>
          ) : <p className="muted">The result of each scan appears here.</p>}
        </div>
      </div>
      {history.length > 0 && (
        <div className="card" style={{ marginTop: 16 }}>
          <DataTable rows={history} caption="Scans on this screen" rowKey={(h) => h.at}
            columns={[
              { key: 'at', header: 'Time', render: (h) => dateTime(h.at) },
              { key: 'result', header: 'Result', render: (h) => <StatusBadge value={h.result} /> },
              { key: 'seat', header: 'Seat', render: (h) => h.seatNumber ?? '—' },
              { key: 'name', header: 'Passenger', render: (h) => h.passengerName ?? '—' },
              { key: 'msg', header: 'Message', render: (h) => h.message },
            ]} />
        </div>
      )}
    </>
  );
}

type Detector = { detect: (v: HTMLVideoElement) => Promise<{ rawValue: string }[]> };

/** Optional camera scanning. Works only where the browser has BarcodeDetector (e.g. Chrome on Android). */
function CameraScan({ onCode }: { onCode: (c: string) => void }) {
  const [on, setOn] = useState(false);
  const [msg, setMsg] = useState('');
  const video = useRef<HTMLVideoElement>(null);
  const supported = typeof window !== 'undefined' && 'BarcodeDetector' in window && !!navigator.mediaDevices?.getUserMedia;
  useEffect(() => {
    if (!on) return;
    let stream: MediaStream | null = null;
    let stop = false;
    (async () => {
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
        if (!video.current) return;
        video.current.srcObject = stream;
        await video.current.play();
        const Ctor = (window as unknown as { BarcodeDetector: new (o: { formats: string[] }) => Detector }).BarcodeDetector;
        const det = new Ctor({ formats: ['qr_code'] });
        while (!stop) {
          const codes = await det.detect(video.current);
          if (codes.length) { onCode(codes[0].rawValue); setOn(false); break; }
          await new Promise((r) => setTimeout(r, 300));
        }
      } catch (e) { setMsg('Camera not available: ' + errorText(e)); setOn(false); }
    })();
    return () => { stop = true; stream?.getTracks().forEach((t) => t.stop()); };
  }, [on]);
  if (!supported) return <span className="small muted">Camera scan is not supported in this browser – use a scanner or type the code.</span>;
  return (
    <>
      <button type="button" className="btn" onClick={() => setOn(!on)}>{on ? 'Stop camera' : 'Use camera'}</button>
      {msg && <span className="small muted">{msg}</span>}
      {on && <video ref={video} muted playsInline style={{ width: '100%', maxWidth: 360, borderRadius: 8 }} aria-label="Camera preview" />}
    </>
  );
}
