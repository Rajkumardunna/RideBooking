import { useMemo, useState } from 'react';
import { API_BASE } from '../lib/api';
import { useAuth } from '../lib/auth';
import { Check, DataTable, Modal, PageHeader, TextField, dateTime, errorText, useAsync, useToast } from '../ui/components';
import { EditorSeat, SeatMap } from '../ui/SeatEditor';
import type { Bus, LayoutView } from './FleetPages';

/* Operators that also sell seats on their own website or at their counter:
   1. App seats (quota): which seats of a bus are sold on RideBooking.
   2. Trip seats: mark a seat sold outside (or kept) so RideBooking never sells it twice, and give it back.
   3. Website & API: keys for the operator's own website / booking software (Partner API). */

/** The bus's RideBooking seats from its saved list; null/empty = every seat. */
export const appSeatSet = (bus: { appSeats?: string | null }, all: string[]) =>
  new Set(bus.appSeats ? bus.appSeats.split(',').map((s) => s.trim()).filter(Boolean) : all);

export function AppSeatsDialog({ bus, layout, onClose, onSaved }: { bus: Bus & { appSeats?: string | null }; layout: LayoutView | undefined; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const all = useMemo(() => (layout?.seats ?? []).map((s) => s.seatNumber), [layout]);
  const [onApp, setOnApp] = useState<Set<string>>(() => appSeatSet(bus, all));
  const [applyToTrips, setApplyToTrips] = useState(true);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const toggle = (s: EditorSeat) => { const n = new Set(onApp); if (n.has(s.seatNumber)) n.delete(s.seatNumber); else n.add(s.seatNumber); setOnApp(n); };
  const save = async () => {
    if (onApp.size === 0) { setErr('Choose at least one seat for RideBooking'); return; }
    setBusy(true); setErr('');
    try {
      const r = await api.put<{ tripsUpdated: number; notChanged: string[] }>(`/api/operator/buses/${bus.id}/app-seats`,
        { appSeats: onApp.size === all.length ? null : [...onApp], applyToTrips });
      toast(`Saved. ${r.tripsUpdated} upcoming trip(s) changed.` + (r.notChanged.length ? ` Seats ${r.notChanged.join(', ')} were already taken by customers and stay theirs.` : ''));
      onSaved();
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };
  return (
    <Modal title={`Seats on RideBooking · ${bus.registrationNumber}`} onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={save} disabled={busy || !layout}>{busy ? 'Saving…' : 'Save'}</button>
    </>}>
      <div className="stack">
        {err && <div className="alert alert-bad" role="alert">{err}</div>}
        <div className="alert alert-info small" style={{ margin: 0 }}>Press a seat to give it to RideBooking or keep it for your own website or counter.
          Blue seats are sold on RideBooking; striped seats stay with you. Customers never see your seats as free.</div>
        <div className="row" style={{ gap: 8 }}>
          <b>{onApp.size} of {all.length} seats on RideBooking</b>
          <button className="btn btn-sm" onClick={() => setOnApp(new Set(all))}>All seats</button>
          <button className="btn btn-sm" onClick={() => setOnApp(new Set())}>No seats</button>
        </div>
        {layout ? <SeatMap seats={layout.seats as EditorSeat[]} readOnly statusOf={(s) => (onApp.has(s.seatNumber) ? 'picked' : 'off')} onPick={toggle} />
          : <div className="muted">Loading the seat layout…</div>}
        <div className="seat-legend"><span><i className="sw picked" />On RideBooking</span><span><i className="sw kept" />Kept for you</span></div>
        <Check label="Also change the free seats of this bus's upcoming trips" checked={applyToTrips} onChange={setApplyToTrips} />
      </div>
    </Modal>
  );
}

interface SeatRow { seatNumber: string; deck: 'LOWER' | 'UPPER'; row: number; col: number; seatType: EditorSeat['seatType']; ladiesOnly: boolean; status: string; outsideRef?: string }

const LOOK: Record<string, string | undefined> = { BOOKED: 'booked', ON_HOLD: 'locked', KEPT: 'kept', SOLD_OUTSIDE: 'outside', UNAVAILABLE: 'booked' };

/** Seats a press may choose: free seats (to block) and your own blocked seats (to give back). */
export const pickable = (status: string) => status === 'AVAILABLE' || status === 'KEPT' || status === 'SOLD_OUTSIDE';

export function TripSeatsDialog({ tripId, title, onClose }: { tripId: number; title: string; onClose: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, reload } = useAsync(() => api.get<SeatRow[]>(`/api/operator/trips/${tripId}/seats`), [tripId]);
  const [picked, setPicked] = useState<string[]>([]);
  const [ref, setRef] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const seats = (data ?? []).map((s): EditorSeat => ({ seatNumber: s.seatNumber, deck: s.deck, rowNo: s.row, colNo: s.col, seatType: s.seatType, position: 'WINDOW', ladiesOnly: s.ladiesOnly }));
  const statusOf = (n: string) => data?.find((s) => s.seatNumber === n)?.status ?? 'AVAILABLE';
  const count = (st: string) => (data ?? []).filter((s) => s.status === st).length;
  const pick = (s: EditorSeat) => {
    if (!pickable(statusOf(s.seatNumber))) { setErr(`Seat ${s.seatNumber} is booked or on hold on RideBooking and cannot be changed here.`); return; }
    setErr('');
    setPicked(picked.includes(s.seatNumber) ? picked.filter((x) => x !== s.seatNumber) : [...picked, s.seatNumber]);
  };
  const freePicked = picked.filter((n) => statusOf(n) === 'AVAILABLE');
  const minePicked = picked.filter((n) => statusOf(n) !== 'AVAILABLE');
  const run = async (what: 'OUTSIDE' | 'QUOTA' | 'RELEASE') => {
    setBusy(true); setErr('');
    try {
      if (what === 'RELEASE') await api.post(`/api/operator/trips/${tripId}/seats/release`, { seats: minePicked });
      else await api.post(`/api/operator/trips/${tripId}/seats/hold`, { seats: freePicked, reason: what, ref: what === 'OUTSIDE' ? ref.trim() || null : null });
      toast(what === 'RELEASE' ? 'Seats are on RideBooking again' : what === 'OUTSIDE' ? 'Marked sold outside' : 'Kept for you');
      setPicked([]); setRef(''); reload();
    } catch (e) { setErr(errorText(e)); reload(); } finally { setBusy(false); }
  };
  return (
    <Modal title={`Seats · ${title}`} onClose={onClose}>
      <div className="stack">
        {(err || !!error) && <div className="alert alert-bad" role="alert">{err || errorText(error)}</div>}
        <div className="small muted">Sold a seat on your website, by phone or at the counter? Mark it here at once so RideBooking does not sell it again.
          If that sale is cancelled, give the seat back. Seats booked on RideBooking cannot be changed.</div>
        <div className="row small" style={{ gap: 14 }}>
          <span>Free on RideBooking: <b>{count('AVAILABLE')}</b></span><span>Booked here: <b>{count('BOOKED') + count('ON_HOLD')}</b></span>
          <span>Sold outside: <b>{count('SOLD_OUTSIDE')}</b></span><span>Kept: <b>{count('KEPT')}</b></span>
        </div>
        {data ? <SeatMap seats={seats} readOnly onPick={pick} statusOf={(s) => (picked.includes(s.seatNumber) ? 'picked' : LOOK[statusOf(s.seatNumber)])} />
          : <div className="muted">Loading…</div>}
        <div className="seat-legend">
          <span><i className="sw" />Free</span><span><i className="sw booked" />Booked on RideBooking</span><span><i className="sw locked" />Customer paying now</span>
          <span><i className="sw outside" />Sold outside</span><span><i className="sw kept" />Kept for you</span><span><i className="sw picked" />Chosen</span>
        </div>
        {picked.length > 0 && (
          <div className="card card-pad stack">
            <b>Chosen: {picked.join(', ')}</b>
            {freePicked.length > 0 && <>
              <TextField label="Your booking number (optional)" value={ref} onChange={setRef} placeholder="e.g. NISSY-1001" />
              <div className="row" style={{ gap: 8 }}>
                <button className="btn btn-primary" disabled={busy} onClick={() => run('OUTSIDE')}>Mark {freePicked.length} sold outside</button>
                <button className="btn" disabled={busy} onClick={() => run('QUOTA')}>Keep {freePicked.length} for us</button>
              </div>
            </>}
            {minePicked.length > 0 && <button className="btn" disabled={busy} onClick={() => run('RELEASE')}>Give {minePicked.length} back to RideBooking</button>}
          </div>
        )}
        {(data ?? []).some((s) => s.outsideRef) && (
          <div className="small"><b>Your booking numbers:</b> {(data ?? []).filter((s) => s.outsideRef).map((s) => `${s.seatNumber} ${s.outsideRef}`).join(' · ')}</div>
        )}
      </div>
    </Modal>
  );
}

interface ApiKey { id: number; name: string; keyPrefix: string; createdAt: string; lastUsedAt?: string; revokedAt?: string }

/** Website & API: keys for the operator's own website or booking software, and how to use them. Owner only. */
export function PartnerApiPage() {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, loading, reload } = useAsync(() => api.get<ApiKey[]>('/api/operator/api-keys'), []);
  const [name, setName] = useState('');
  const [made, setMade] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const create = async () => {
    setBusy(true); setErr('');
    try { const r = await api.post<{ apiKey: string }>('/api/operator/api-keys', { name: name.trim() }); setMade(r.apiKey); setName(''); reload(); }
    catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };
  const revoke = async (k: ApiKey) => {
    try { await api.del(`/api/operator/api-keys/${k.id}`); toast('Key revoked. It stops working now.'); reload(); } catch (e) { toast(errorText(e), true); }
  };
  const base = `${API_BASE}/api/partner/v1`;
  const { data: fees } = useAsync(() => api.get<{ commissionPercent: number; outsideSeatFee: number; monthlyApiFee: number; monthlyBusFee?: number }>('/api/operator/fees'), []);
  return (
    <>
      <PageHeader title="Website & API" subtitle="Already sell tickets on your own website or booking software? Connect it, so a seat sold in one place is never sold again in the other." />
      <div className="card card-pad stack">
        <h2>Three ways to sell on RideBooking and on your own website</h2>
        <ol className="stack small" style={{ margin: 0 }}>
          <li><b>Seat quota</b> – in <b>Buses → Seats on RideBooking</b>, give only some seats to RideBooking. The rest stay with you.</li>
          <li><b>Whole bus, mark outside sales</b> – put all seats on RideBooking, and when you sell a seat yourself, open <b>Trips → Seats</b> and mark it
            <i> sold outside</i>. RideBooking stops selling it at once.</li>
          <li><b>Connect your website (API)</b> – your website marks its sales here automatically and reads RideBooking's sales. Give your developer a key
            from below and this guide.</li>
        </ol>
        {fees && <div className="alert alert-info small" style={{ margin: 0 }}>
          <b>RideBooking charges:</b> {Number(fees.commissionPercent)}% commission on tickets sold on RideBooking
          {Number(fees.outsideSeatFee) > 0 && <> · ₹{Number(fees.outsideSeatFee)} for each seat you mark sold outside (no charge if you give it back before the bus leaves)</>}
          {Number(fees.monthlyBusFee ?? 0) > 0 && <> · ₹{Number(fees.monthlyBusFee)} a month for each bus</>}
          {Number(fees.monthlyApiFee) > 0 && <> · ₹{Number(fees.monthlyApiFee)} a month while you have an active API key</>}.
          These are taken from your settlement.</div>}
      </div>
      <div className="card card-pad stack">
        <h2>API keys</h2>
        {err && <div className="alert alert-bad" role="alert">{err}</div>}
        {made && (
          <div className="alert alert-info stack" role="status">
            <b>Copy this key now. It is shown only once.</b>
            <div className="key-box" aria-label="New API key">{made}</div>
            <div className="row" style={{ gap: 8 }}>
              <button className="btn btn-sm" onClick={() => navigator.clipboard?.writeText(made).then(() => toast('Copied'))}>Copy</button>
              <button className="btn btn-sm" onClick={() => setMade(null)}>Done</button>
            </div>
            <div className="small">Keep it secret: put it only on your website's server, never in web page code or an app.</div>
          </div>
        )}
        <div className="row" style={{ gap: 8, alignItems: 'flex-end' }}>
          <TextField label="Key name" value={name} onChange={setName} placeholder="e.g. Our website" />
          <button className="btn btn-primary" onClick={create} disabled={busy || !name.trim()}>{busy ? 'Creating…' : 'Create key'}</button>
        </div>
        <DataTable<ApiKey> rows={data} loading={loading} error={error} onRetry={reload} caption="API keys" rowKey={(k) => k.id} emptyText="No keys yet"
          columns={[
            { key: 'name', header: 'Name', render: (k) => <b>{k.name}</b> },
            { key: 'prefix', header: 'Key starts with', render: (k) => <span className="mono">{k.keyPrefix}…</span> },
            { key: 'created', header: 'Created', render: (k) => dateTime(k.createdAt) },
            { key: 'used', header: 'Last used', render: (k) => (k.lastUsedAt ? dateTime(k.lastUsedAt) : '—') },
            { key: 'state', header: 'Status', render: (k) => (k.revokedAt ? <span className="muted">Revoked {dateTime(k.revokedAt)}</span> : 'Active') },
            { key: 'act', header: '', render: (k) => !k.revokedAt && <button className="btn btn-sm btn-danger" onClick={() => revoke(k)}>Revoke</button> },
          ]} />
      </div>
      <div className="card card-pad stack">
        <h2>Guide for your developer</h2>
        <p className="small">Send the key in the <code>X-Api-Key</code> header from your server. Times are ISO-8601 (UTC). Every call sees only your buses.</p>
        <pre className="code">{`GET  ${base}/trips?from=2026-12-20&to=2026-12-27   your trips with seat counts
GET  ${base}/trips/{tripId}/seats                   each seat: AVAILABLE, ON_HOLD, BOOKED,
                                                    SOLD_OUTSIDE, KEPT, UNAVAILABLE
PUT  ${base}/trips/{tripId}/external-ref            {"externalRef": "your trip id"}
POST ${base}/trips/{tripId}/hold                    {"seats": ["L5","L6"], "ref": "your booking no."}
     → you sold them: RideBooking stops selling them (409 SEAT_NOT_FREE if one is taken here)
POST ${base}/trips/{tripId}/release                 {"seats": ["L5"]}
     → your sale was cancelled: RideBooking may sell them again
GET  ${base}/tickets?since=2026-12-20T00:00:00Z      tickets sold or cancelled on RideBooking;
     call every minute with the returned nextSince and mark those seats sold on your side
     (a ticket can come twice: match by id and status)`}</pre>
        <pre className="code">{`curl -X POST ${base}/trips/123/hold \\
  -H "X-Api-Key: rbp_…" -H "Content-Type: application/json" \\
  -d '{"seats":["L5"],"ref":"RAJ-1001"}'`}</pre>
        <p className="small muted">Sell a seat on your side only after <code>hold</code> answers 200. Revoke a key here if it leaks; it stops working at once.</p>
      </div>
    </>
  );
}
