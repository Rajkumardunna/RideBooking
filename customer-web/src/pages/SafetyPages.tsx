import { FormEvent, useState } from 'react';
import { useAuth } from '../lib/auth';
import { dateTime } from '../lib/format';
import { Async, Empty, errorText, Modal, StatusBadge, toast, useAsync } from '../ui/components';
import { Icon } from '../ui/Icon';

interface Contact { id: number; name: string; phone: string; relation?: string }
interface Block { id: number; blockedId: number; reason?: string; createdAt: string }
interface Report { id: number; reportedId: number; reason: string; status: string; createdAt: string }

const PHONE = /^[6-9][0-9]{9}$/;

/** Current position from the browser, or null when the user refuses or it is not available in time. */
export function currentPosition(timeoutMs = 8000): Promise<{ latitude: number; longitude: number } | null> {
  return new Promise((resolve) => {
    if (!('geolocation' in navigator)) return resolve(null);
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ latitude: p.coords.latitude, longitude: p.coords.longitude }),
      () => resolve(null), { enableHighAccuracy: true, timeout: timeoutMs, maximumAge: 30000 });
  });
}

/** SOS, trusted contacts, blocked people and reports (customer website). */
export function SafetyPage() {
  const { api, config } = useAuth();
  const contacts = useAsync(() => api.get<Contact[]>('/api/safety/trusted-contacts'), []);
  const blocks = useAsync(() => api.get<Block[]>('/api/safety/blocks'), []);
  const reports = useAsync(async () => {
    const r = await api.get<Report[] | { content: Report[] }>('/api/safety/reports');
    return Array.isArray(r) ? r : r.content ?? [];
  }, []);
  const [form, setForm] = useState({ name: '', phone: '', relation: '' });
  const [err, setErr] = useState<string | null>(null);
  const [sos, setSos] = useState<'idle' | 'confirm' | 'busy'>('idle');
  const emergency = (config as { emergencyNumber?: string }).emergencyNumber ?? '112';

  const add = async (e: FormEvent) => {
    e.preventDefault();
    if (form.name.trim().length < 2) return setErr('Enter the contact\'s name.');
    if (!PHONE.test(form.phone)) return setErr('Enter a valid 10-digit mobile number.');
    setErr(null);
    try {
      await api.post('/api/safety/trusted-contacts', { name: form.name.trim(), phone: form.phone, relation: form.relation.trim() || undefined });
      setForm({ name: '', phone: '', relation: '' });
      contacts.reload();
    } catch (x) { setErr(errorText(x)); }
  };

  const raise = async () => {
    setSos('busy');
    const pos = await currentPosition();
    if (!pos) {
      setSos('idle');
      toast(`Location is needed to send an SOS. If you are in danger call ${emergency} now.`, true);
      return;
    }
    try {
      const r = await api.post<{ contactAlerts: { status: string }[] }>('/api/sos', { ...pos, message: 'SOS from the website' });
      const sent = r.contactAlerts.filter((a) => a.status === 'SENT').length;
      toast(`SOS recorded. Support has been alerted${r.contactAlerts.length ? `; ${sent} of ${r.contactAlerts.length} trusted contacts got an SMS` : ''}. If you are in danger call ${emergency}.`);
    } catch (x) { toast(errorText(x), true); } finally { setSos('idle'); }
  };

  return (
    <div className="container page narrow">
      <div className="page-head"><div><h1>Safety</h1><p className="muted">SOS, trusted contacts, and people you have blocked or reported.</p></div></div>

      <div className="card card-pad stack sos-card">
        <h2><Icon name="alert" /> Emergency SOS</h2>
        <p className="muted">Sends your location to the RideBooking safety team and SMS to your trusted contacts. For police, fire or ambulance call <a href={`tel:${emergency}`}><b>{emergency}</b></a>.</p>
        <button className="btn btn-danger btn-lg" disabled={sos === 'busy'} onClick={() => setSos('confirm')}>{sos === 'busy' ? 'Sending SOS…' : 'Send SOS'}</button>
      </div>

      <div className="card card-pad stack">
        <h2>Trusted contacts</h2>
        <Async state={contacts} empty={(l) => (l.length ? null : <Empty icon="user" title="No trusted contacts">Add up to 5 people who should get your SOS.</Empty>)}>
          {(list) => <ul className="list">{list.map((c) => (
            <li key={c.id} className="row"><span><b>{c.name}</b> · +91 {c.phone}{c.relation ? ` · ${c.relation}` : ''}</span>
              <button className="btn btn-sm" onClick={async () => { try { await api.del(`/api/safety/trusted-contacts/${c.id}`); contacts.reload(); } catch (x) { toast(errorText(x), true); } }}>Remove</button></li>))}</ul>}
        </Async>
        <form className="form-grid" onSubmit={add} noValidate>
          <div className="field"><label htmlFor="tcn">Name</label><input id="tcn" className="input" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
          <div className="field"><label htmlFor="tcp">Mobile number</label><input id="tcp" className="input" inputMode="tel" maxLength={10} value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value.replace(/\D/g, '') })} /></div>
          <div className="field"><label htmlFor="tcr">Relation <span className="muted">(optional)</span></label><input id="tcr" className="input" value={form.relation} onChange={(e) => setForm({ ...form, relation: e.target.value })} /></div>
          {err && <div className="alert alert-bad" role="alert">{err}</div>}
          <button className="btn btn-primary">Add contact</button>
        </form>
      </div>

      <div className="card card-pad stack">
        <h2>Blocked people</h2>
        <p className="muted small">You are never matched with people you blocked, in either direction.</p>
        <Async state={blocks} empty={(l) => (l.length ? null : <Empty icon="shield" title="Nobody blocked">You can block a driver or passenger from a ride.</Empty>)}>
          {(list) => <ul className="list">{list.map((b) => (
            <li key={b.id} className="row"><span>User #{b.blockedId}{b.reason ? ` · ${b.reason}` : ''} · {dateTime(b.createdAt)}</span>
              <button className="btn btn-sm" onClick={async () => { try { await api.del(`/api/safety/blocks/${b.blockedId}`); blocks.reload(); } catch (x) { toast(errorText(x), true); } }}>Unblock</button></li>))}</ul>}
        </Async>
      </div>

      <div className="card card-pad stack">
        <h2>My reports</h2>
        <Async state={reports} empty={(l) => (l.length ? null : <Empty icon="list" title="No reports">Reports you make about a ride appear here.</Empty>)}>
          {(list) => <ul className="list">{list.map((r) => (
            <li key={r.id} className="row"><span>{r.reason} · {dateTime(r.createdAt)}</span><StatusBadge value={r.status} /></li>))}</ul>}
        </Async>
      </div>

      {sos === 'confirm' && (
        <Modal title="Send SOS?" onClose={() => setSos('idle')}>
          <div className="stack">
            <p>Your location goes to the RideBooking safety team and your trusted contacts.</p>
            <button className="btn btn-danger btn-lg" onClick={raise}>Yes, send SOS</button>
            <a className="btn btn-lg" href={`tel:${emergency}`}>Call {emergency}</a>
          </div>
        </Modal>
      )}
    </div>
  );
}

/** Report and/or block the other person of a ride. */
export function ReportBlockButton({ userId, rideType, rideId, who }: { userId: number; rideType: string; rideId: number; who: string }) {
  const { api } = useAuth();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('UNSAFE_DRIVING');
  const [details, setDetails] = useState('');
  const [block, setBlock] = useState(true);
  const [busy, setBusy] = useState(false);
  const send = async () => {
    setBusy(true);
    try {
      await api.post('/api/safety/reports', { reportedUserId: userId, rideType, rideId, reason, details: details.trim() || undefined });
      if (block) await api.post('/api/safety/blocks', { userId, reason });
      toast(block ? `Reported and blocked. You will not be matched with this ${who} again.` : 'Report sent to the safety team.');
      setOpen(false);
    } catch (x) { toast(errorText(x), true); } finally { setBusy(false); }
  };
  return (
    <>
      <button className="btn btn-sm" onClick={() => setOpen(true)}><Icon name="shield" />Report / block {who}</button>
      {open && (
        <Modal title={`Report ${who}`} onClose={() => setOpen(false)}>
          <div className="stack">
            <div className="field"><label htmlFor="rr">Reason</label>
              <select id="rr" className="input" value={reason} onChange={(e) => setReason(e.target.value)}>
                {['UNSAFE_DRIVING', 'HARASSMENT', 'FRAUD', 'RUDE_BEHAVIOUR', 'NO_SHOW', 'OTHER'].map((r) => <option key={r} value={r}>{r.replace(/_/g, ' ').toLowerCase()}</option>)}
              </select></div>
            <div className="field"><label htmlFor="rd">What happened <span className="muted">(optional)</span></label>
              <textarea id="rd" className="input" rows={3} maxLength={2000} value={details} onChange={(e) => setDetails(e.target.value)} /></div>
            <label className="row small"><input type="checkbox" checked={block} onChange={(e) => setBlock(e.target.checked)} /> Also block: never match me with this {who} again</label>
            <button className="btn btn-primary" disabled={busy} onClick={send}>{busy ? 'Sending…' : 'Send report'}</button>
          </div>
        </Modal>
      )}
    </>
  );
}
