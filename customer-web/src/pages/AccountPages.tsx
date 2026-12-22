import { FormEvent, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { UserView } from '../lib/api';
import { staffPortal, useAuth, useTheme, ThemeMode } from '../lib/auth';
import { addDays, dateTime, label, today, validBirthDate } from '../lib/format';
import { Async, Empty, errorText, Modal, StatusBadge, toast, useAsync } from '../ui/components';
import { Icon } from '../ui/Icon';
import { ChatbotPanel, DevicesSection, RewardsSection, SavedPlacesSection } from './MorePages';

export function AccountPage() {
  const { api, user, setUser, logout, config } = useAuth();
  const nav = useNavigate();
  const { mode, setMode } = useTheme();
  const [name, setName] = useState(user?.fullName ?? '');
  const [email, setEmail] = useState(user?.email ?? '');
  const [dob, setDob] = useState(user?.dateOfBirth ?? '');
  const dobLocked = !!user?.dateOfBirth && config.dateOfBirth?.locked !== false;
  const [busy, setBusy] = useState(false);
  const [pw, setPw] = useState({ current: '', next: '', again: '' });
  const [pwErr, setPwErr] = useState<string | null>(null);
  const saved = useAsync(() => api.get<{ id: number; name: string; age: number; gender: string }[]>('/api/bus/saved-passengers'), []);
  const portal = user ? staffPortal(user.roles) : null;

  const save = async (e: FormEvent) => {
    e.preventDefault();
    if (name.trim().length < 2) return toast('Enter your full name.', true);
    if (email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return toast('Enter a valid email address.', true);
    const newDob = !dobLocked && dob && dob !== user?.dateOfBirth ? dob : null;
    if (newDob && !validBirthDate(newDob)) return toast('Check your date of birth.', true);
    if (newDob && config.dateOfBirth?.locked !== false && !window.confirm(`Save ${newDob.split('-').reverse().join('-')} as your date of birth? You cannot change it later.`)) return;
    setBusy(true);
    try {
      const u = await api.put<UserView>('/api/me', { fullName: name.trim(), ...(email ? { email: email.trim() } : {}), ...(newDob ? { dateOfBirth: newDob } : {}) });
      setUser(u);
      toast('Profile saved.');
    } catch (err) { toast(errorText(err), true); } finally { setBusy(false); }
  };

  const changePw = async (e: FormEvent) => {
    e.preventDefault();
    if (pw.next.length < 8 || pw.next.length > 72) return setPwErr('New password needs 8 to 72 characters.');
    if (pw.next !== pw.again) return setPwErr('The new passwords do not match.');
    setPwErr(null);
    try {
      await api.put('/api/me/password', { currentPassword: pw.current, newPassword: pw.next });
      setPw({ current: '', next: '', again: '' });
      toast('Password changed.');
    } catch (err) { setPwErr(errorText(err)); }
  };

  const removePassenger = async (id: number) => {
    try { await api.del(`/api/bus/saved-passengers/${id}`); saved.reload(); } catch (err) { toast(errorText(err), true); }
  };

  return (
    <div className="container page narrow">
      <div className="profile-head card card-pad">
        <span className="avatar lg">{(user?.fullName ?? '?').charAt(0).toUpperCase()}</span>
        <div><h1>{user?.fullName}</h1><div className="muted">+91 {user?.phone}</div></div>
        <span className="spacer" />
        <button className="btn" onClick={async () => { if (window.confirm('Sign out of RideBooking in this browser?')) { await logout(); nav('/'); } }}><Icon name="logout" />Sign out</button>
      </div>
      {portal && <div className="alert alert-info">Your staff work is in the <b>{portal}</b>, a separate website.</div>}

      <div className="account-grid">
        <form className="card card-pad stack" onSubmit={save} noValidate>
          <h2>Personal information</h2>
          <div className="field"><label htmlFor="an">Full name</label><input id="an" className="input" value={name} onChange={(e) => setName(e.target.value)} /></div>
          <div className="field"><label htmlFor="ae">Email <span className="muted">(optional)</span></label><input id="ae" type="email" className="input" value={email} onChange={(e) => setEmail(e.target.value)} /></div>
          {user?.email && (
            <div className="row small">
              {user.emailVerified
                ? <span className="badge badge-ok">Email verified</span>
                : <><span className="badge badge-warn">Email not verified</span>
                  <button type="button" className="btn btn-sm" onClick={async () => {
                    try {
                      const r = await api.post<{ delivery: string }>('/api/me/email/verification');
                      toast(r.delivery === 'EMAIL' ? 'We emailed you a verification link. It works for 24 hours.'
                        : 'Your verification link is ready. Ask your administrator for it; it works for 24 hours.');
                    } catch (e) { toast(errorText(e), true); }
                  }}>Send verification link</button></>}
            </div>
          )}
          <div className="field"><label htmlFor="ad">Date of birth</label>
            <input id="ad" type="date" className="input" autoComplete="bday" max={addDays(today(), -1)} value={dobLocked ? user?.dateOfBirth ?? '' : dob} disabled={dobLocked} onChange={(e) => setDob(e.target.value)} />
            {(dobLocked ? config.dateOfBirth?.lockedNote : config.dateOfBirth?.note) && <div className="muted small">{dobLocked ? config.dateOfBirth?.lockedNote : config.dateOfBirth?.note}</div>}</div>
          <div className="field"><label>Mobile number</label><div className="muted">+91 {user?.phone} · cannot be changed here</div></div>
          <button className="btn btn-primary" disabled={busy}>{busy ? 'Saving…' : 'Save'}</button>
        </form>

        <form className="card card-pad stack" onSubmit={changePw} noValidate>
          <h2>Change password</h2>
          <div className="field"><label htmlFor="pc">Current password</label><input id="pc" type="password" autoComplete="current-password" className="input" value={pw.current} onChange={(e) => setPw({ ...pw, current: e.target.value })} /></div>
          <div className="field"><label htmlFor="pn">New password</label><input id="pn" type="password" autoComplete="new-password" className="input" value={pw.next} onChange={(e) => setPw({ ...pw, next: e.target.value })} /></div>
          <div className="field"><label htmlFor="pa">New password again</label><input id="pa" type="password" autoComplete="new-password" className="input" value={pw.again} onChange={(e) => setPw({ ...pw, again: e.target.value })} /></div>
          {pwErr && <div className="alert alert-bad" role="alert">{pwErr}</div>}
          <button className="btn" disabled={!pw.current || !pw.next}>Change password</button>
        </form>

        <section className="card card-pad">
          <h2>Saved passengers</h2>
          <Async state={saved} empty={(l) => (l.length ? null : <p className="muted">Tick "Save this passenger" when you book a bus to fill details faster next time.</p>)}>
            {(list) => <ul className="plain list">{list.map((p) => <li key={p.id} className="row between"><span>{p.name} <span className="muted small">· {p.age} · {label(p.gender)}</span></span>
              <button className="btn btn-sm btn-ghost" aria-label={'Remove ' + p.name} onClick={() => removePassenger(p.id)}>Remove</button></li>)}</ul>}
          </Async>
        </section>

        <SavedPlacesSection />
        <RewardsSection />
        <DevicesSection />

        <section className="card card-pad stack">
          <h2>Settings & help</h2>
          <div className="field"><label htmlFor="tm">Theme</label>
            <select id="tm" className="input" value={mode} onChange={(e) => setMode(e.target.value as ThemeMode)}>
              <option value="SYSTEM">Same as device</option><option value="LIGHT">Light</option><option value="DARK">Dark</option></select></div>
          <Link to="/support" className="btn"><Icon name="chat" />Help & support</Link>
          <Link to="/safety" className="btn"><Icon name="shield" />Safety, SOS and trusted contacts</Link>
          <Link to="/notifications" className="btn"><Icon name="bell" />Notifications</Link>
        </section>
      </div>
    </div>
  );
}

interface Ticket { id: number; ticketRef?: string; category: string; subject: string; status: string; createdAt: string; updatedAt?: string }
const CATS = ['BOOKING', 'PAYMENT', 'CANCELLATION', 'REFUND', 'TICKET', 'RIDE', 'OTHER'];

export function SupportPage() {
  const { api } = useAuth();
  const s = useAsync(async () => {
    const r = await api.get<Ticket[] | { content: Ticket[] }>('/api/support/tickets');
    return Array.isArray(r) ? r : r.content ?? [];
  }, []);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ category: 'BOOKING', subject: '', description: '' });
  const [err, setErr] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [view, setView] = useState<number | null>(null);

  const create = async () => {
    if (form.subject.trim().length < 3) return setErr('Write a short subject.');
    if (form.description.trim().length < 10) return setErr('Tell us a little more (at least 10 characters).');
    setBusy(true);
    setErr(null);
    try {
      await api.post('/api/support/tickets', { ...form, subject: form.subject.trim(), description: form.description.trim() });
      setOpen(false);
      setForm({ category: 'BOOKING', subject: '', description: '' });
      toast('Ticket created. Our support team will reply here.');
      s.reload();
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };

  return (
    <div className="container page narrow">
      <div className="page-head"><div><h1>Help & support</h1><p className="muted">Ask about a booking, payment, refund or ride. Replies appear here and in the app.</p></div>
        <button className="btn btn-primary" onClick={() => setOpen(true)}>New ticket</button></div>
      <Async state={s} empty={(l) => (l.length ? null : <Empty icon="chat" title="No tickets yet">Create one when you need help.</Empty>)}>
        {(list) => (
          <div className="card-list">
            {list.map((t) => (
              <button key={t.id} className="trip card linkcard as-btn" onClick={() => setView(t.id)}>
                <div className="trip-main"><div><div className="trip-op">{t.subject}</div><div className="muted small">{label(t.category)} · {dateTime(t.createdAt)}</div></div>
                  <div className="trip-price"><StatusBadge value={t.status} /></div></div>
              </button>
            ))}
          </div>
        )}
      </Async>
      <ChatbotPanel onTicket={(c) => { setForm((f) => ({ ...f, category: c && CATS.includes(c) ? c : f.category })); setOpen(true); }} />
      {open && (
        <Modal title="New support ticket" onClose={() => setOpen(false)}
          footer={<><button className="btn" onClick={() => setOpen(false)}>Cancel</button><button className="btn btn-primary" disabled={busy} onClick={create}>{busy ? 'Sending…' : 'Send'}</button></>}>
          <div className="stack">
            <div className="field"><label htmlFor="tc">Topic</label><select id="tc" className="input" value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })}>{CATS.map((c) => <option key={c} value={c}>{label(c)}</option>)}</select></div>
            <div className="field"><label htmlFor="ts">Subject</label><input id="ts" className="input" maxLength={150} value={form.subject} onChange={(e) => setForm({ ...form, subject: e.target.value })} /></div>
            <div className="field"><label htmlFor="td">What happened?</label><textarea id="td" className="input" maxLength={4000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></div>
            {err && <div className="alert alert-bad" role="alert">{err}</div>}
          </div>
        </Modal>
      )}
      {view != null && <TicketModal id={view} onClose={() => { setView(null); s.reload(); }} />}
    </div>
  );
}

interface TicketDetail { ticket?: Ticket & { description?: string }; messages?: { id: number; message: string; fromStaff?: boolean; senderRole?: string; authorName?: string; createdAt: string }[] }

function TicketModal({ id, onClose }: { id: number; onClose: () => void }) {
  const { api } = useAuth();
  const s = useAsync(() => api.get<TicketDetail & Ticket>(`/api/support/tickets/${id}`), [id]);
  const [msg, setMsg] = useState('');
  const send = async () => {
    if (!msg.trim()) return;
    try { await api.post(`/api/support/tickets/${id}/messages`, { message: msg.trim() }); setMsg(''); s.reload(); } catch (e) { toast(errorText(e), true); }
  };
  return (
    <Modal title="Support ticket" onClose={onClose}>
      <Async state={s}>
        {(d) => {
          const t = d.ticket ?? d;
          const closed = ['RESOLVED', 'CLOSED'].includes(t.status);
          return (
            <div className="stack">
              <div className="row between"><b>{t.subject}</b><StatusBadge value={t.status} /></div>
              {'description' in t && t.description && <p>{String(t.description)}</p>}
              <div className="thread">
                {(d.messages ?? []).map((m) => (
                  <div key={m.id} className={'bubble' + (m.fromStaff || (m.senderRole && m.senderRole !== 'CUSTOMER') ? ' staff' : '')}>
                    <div>{m.message}</div><div className="muted small">{m.authorName ?? ''} {dateTime(m.createdAt)}</div>
                  </div>
                ))}
              </div>
              {!closed && (
                <div className="row"><label className="sr-only" htmlFor="tm-msg">Message</label>
                  <input id="tm-msg" className="input grow" placeholder="Write a reply" value={msg} onChange={(e) => setMsg(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') send(); }} />
                  <button className="btn btn-primary" onClick={send}>Send</button></div>
              )}
            </div>
          );
        }}
      </Async>
    </Modal>
  );
}

/** Opened from the verification email: /verify-email?token=... (works without signing in). */
export function VerifyEmailPage() {
  const { api } = useAuth();
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [state, setState] = useState<'idle' | 'busy' | 'ok' | 'bad'>('idle');
  const [msg, setMsg] = useState('');
  const verify = async () => {
    setState('busy');
    try {
      await api.request('POST', '/api/auth/email/verify', { token }, { auth: false });
      setState('ok');
    } catch (e) {
      setMsg(errorText(e));
      setState('bad');
    }
  };
  return (
    <div className="container" style={{ maxWidth: 520, margin: '40px auto' }}>
      <div className="card card-pad stack">
        <h1>Verify your email</h1>
        {!token && <div className="alert alert-bad" role="alert">This link is incomplete. Open the full link from the email.</div>}
        {token && state !== 'ok' && <button className="btn btn-primary" disabled={state === 'busy'} onClick={verify}>{state === 'busy' ? 'Checking…' : 'Confirm my email'}</button>}
        {state === 'ok' && <div className="alert alert-ok" role="status">Your email is verified. <Link to="/account">Go to your account</Link></div>}
        {state === 'bad' && <div className="alert alert-bad" role="alert">{msg}</div>}
      </div>
    </div>
  );
}
