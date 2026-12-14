import React from 'react';
import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { CITY, SUPER } from '../nav';
import { BoolBadge, DataTable, ErrorState, KeyValues, LoadingState, Modal, PageHeader, SelectField, StatusBadge, Tabs, TextArea, TextField, dateTime, errorText, useAsync, useToast } from '../ui/components';
import { ActionButton, ApiTable, FormButton, FormField, RunButton, toValues } from '../ui/resource';
import { City } from './GeoPages';

// ---------------- SOS & safety ----------------
interface Sos { id: number; incidentRef: string; userId: number; rideType?: string; rideId?: number; latitude?: number; longitude?: number; message?: string; status: string; lastLocationAt?: string; acknowledgedAt?: string; resolvedAt?: string; resolutionNote?: string; createdAt: string }
interface ContactAlert { id: number; contactName: string; contactPhone: string; channel: string; provider: string; status: string; failureReason?: string; createdAt: string }
interface UserReport { id: number; reporterId: number; reportedId: number; rideType?: string; rideId?: number; reason: string; details?: string; status: string; reviewNote?: string; createdAt: string }

export function SosPage() {
  const [tab, setTab] = useState<'sos' | 'reports'>('sos');
  return (
    <>
      <PageHeader title="SOS & Safety" subtitle="Open SOS alerts first. This page checks for new alerts every 15 seconds. Trusted-contact SMS marked TEST_ONLY was only written to the server log – real SMS needs an SMS provider." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'sos', label: 'SOS alerts' }, { id: 'reports', label: 'User reports' }]} />
      {tab === 'sos' ? <SosList /> : <Reports />}
    </>
  );
}

/** Polls the open SOS count every 15 s (the server also pushes live SOS events on /topic/admin/sos). */
export function useNewSosWatch(onNew: () => void, everyMs = 15000) {
  const { api } = useAuth();
  const [fresh, setFresh] = useState(0);
  const last = React.useRef<number | null>(null);
  const cb = React.useRef(onNew);
  cb.current = onNew;
  React.useEffect(() => {
    let alive = true;
    const check = async () => {
      try {
        const p = await api.get<{ totalElements: number }>('/api/admin/sos?status=OPEN&page=0');
        if (!alive) return;
        const n = p.totalElements ?? 0;
        if (last.current != null && n > last.current) { setFresh(n - last.current); cb.current(); }
        last.current = n;
      } catch { /* keep the page working; the next check tries again */ }
    };
    check();
    const id = window.setInterval(check, everyMs);
    return () => { alive = false; window.clearInterval(id); };
  }, [api, everyMs]);
  return fresh;
}

function SosList() {
  const { api } = useAuth();
  const [status, setStatus] = useState('OPEN');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  const detail = useAsync(async () => (open == null ? null : await api.get<{ incident: Sos; contactAlerts: ContactAlert[] }>(`/api/admin/sos/${open}`)), [open, tick]);
  const note: FormField[] = [{ name: 'note', label: 'Note', type: 'textarea' }];
  const inc = detail.data?.incident;
  const fresh = useNewSosWatch(() => setTick((t) => t + 1));
  return (
    <div className="card">
      {fresh > 0 && <div className="alert alert-bad" role="alert"><b>{fresh} new SOS alert{fresh > 1 ? 's' : ''}.</b> The list below was refreshed.</div>}
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'OPEN', 'ACKNOWLEDGED', 'RESOLVED', 'SAFE'].map((s) => ({ value: s, label: s || 'Any' }))} />
        <button className="btn btn-sm" onClick={() => setTick(tick + 1)}>Refresh</button>
      </div>
      <ApiTable<Sos> refreshKey={tick} path={(page) => '/api/admin/sos' + query({ status, page })} caption="SOS alerts" emptyText="No SOS alerts"
        columns={[
          { key: 'ref', header: 'Alert', render: (s) => <b className="mono">{s.incidentRef}</b> },
          { key: 'at', header: 'Raised', render: (s) => dateTime(s.createdAt) },
          { key: 'user', header: 'User', render: (s) => '#' + s.userId },
          { key: 'ride', header: 'Ride', render: (s) => (s.rideType ? `${s.rideType} #${s.rideId}` : '—') },
          { key: 'loc', header: 'Last location', render: (s) => (s.latitude != null ? <a href={`https://www.openstreetmap.org/?mlat=${s.latitude}&mlon=${s.longitude}#map=16/${s.latitude}/${s.longitude}`} target="_blank" rel="noreferrer">{Number(s.latitude).toFixed(5)}, {Number(s.longitude).toFixed(5)}</a> : '—') },
          { key: 'status', header: 'Status', render: (s) => <StatusBadge value={s.status} /> },
          { key: 'act', header: '', render: (s) => <button className="btn btn-sm" onClick={() => setOpen(s.id)}>Open</button> },
        ]} />
      {open != null && (
        <Modal title="SOS alert" onClose={() => setOpen(null)} footer={inc && <>
          {inc.status === 'OPEN' && <FormButton label="Acknowledge" title="Acknowledge SOS" fields={note} onSubmit={(p) => api.post(`/api/admin/sos/${open}/acknowledge`, p)} onDone={() => setTick(tick + 1)} />}
          {['OPEN', 'ACKNOWLEDGED'].includes(inc.status) && <FormButton label="Resolve" primary title="Resolve SOS" fields={[{ name: 'note', label: 'What was done', type: 'textarea', required: true }]}
            onSubmit={(p) => api.post(`/api/admin/sos/${open}/resolve`, p)} onDone={() => setTick(tick + 1)} />}
        </>}>
          {detail.error ? <ErrorState error={detail.error} onRetry={detail.reload} /> : !detail.data || !inc ? <LoadingState /> : (
            <div className="stack">
              <div className="alert alert-warn">If the person is in danger, call 112 (India emergency number) first.</div>
              <KeyValues data={{ Alert: inc.incidentRef, Status: inc.status, User: '#' + inc.userId, Message: inc.message, Ride: inc.rideType ? `${inc.rideType} #${inc.rideId}` : undefined,
                Location: inc.latitude != null ? `${inc.latitude}, ${inc.longitude}` : undefined, 'Location updated': dateTime(inc.lastLocationAt), Acknowledged: dateTime(inc.acknowledgedAt),
                Resolved: dateTime(inc.resolvedAt), 'Resolution note': inc.resolutionNote }} />
              <DataTable<ContactAlert> rows={detail.data.contactAlerts} rowKey={(a) => a.id} caption="Trusted contacts alerted" emptyText="No trusted contacts"
                columns={[
                  { key: 'name', header: 'Contact', render: (a) => `${a.contactName} (${a.contactPhone})` },
                  { key: 'ch', header: 'Channel', render: (a) => `${a.channel} via ${a.provider}` },
                  { key: 'st', header: 'Status', render: (a) => <>{a.provider === 'LOG_TEST' ? <span className="badge badge-warn">Not really sent (testing)</span> : <StatusBadge value={a.status} />}{a.failureReason && <div className="small muted">{a.failureReason}</div>}</> },
                ]} />
            </div>
          )}
        </Modal>
      )}
    </div>
  );
}

function Reports() {
  const { api } = useAuth();
  const [status, setStatus] = useState('OPEN');
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'OPEN', 'REVIEWED', 'ACTION_TAKEN', 'DISMISSED'].map((s) => ({ value: s, label: s ? s.replace('_', ' ') : 'Any' }))} />
      </div>
      <ApiTable<UserReport> refreshKey={tick} path={(page) => '/api/admin/safety/reports' + query({ status, page })} caption="User reports" emptyText="No reports"
        columns={[
          { key: 'at', header: 'Reported', render: (r) => dateTime(r.createdAt) },
          { key: 'who', header: 'Reporter → reported', render: (r) => `#${r.reporterId} → #${r.reportedId}` },
          { key: 'reason', header: 'Reason', render: (r) => <><b>{r.reason.replace('_', ' ')}</b><div className="small muted">{r.details}</div></> },
          { key: 'ride', header: 'Ride', render: (r) => (r.rideType ? `${r.rideType} #${r.rideId}` : '—') },
          { key: 'status', header: 'Status', render: (r) => <><StatusBadge value={r.status} />{r.reviewNote && <div className="small muted">{r.reviewNote}</div>}</> },
          { key: 'act', header: '', render: (r) => r.status === 'OPEN' && <FormButton label="Review" small title="Review report"
            fields={[{ name: 'status', label: 'Outcome', type: 'select', required: true, options: ['REVIEWED', 'ACTION_TAKEN', 'DISMISSED'].map((s) => ({ value: s, label: s.replace('_', ' ') })) },
              { name: 'note', label: 'Note (required, audited)', type: 'textarea', required: true }]}
            onSubmit={(p) => api.post(`/api/admin/safety/reports/${r.id}/review`, p)} onDone={() => setTick(tick + 1)} /> },
        ]} />
    </div>
  );
}

// ---------------- Support tickets ----------------
interface Ticket { id: number; ticketRef: string; userId: number; requesterRole: string; category: string; subject: string; description?: string; status: string; priority: string; relatedType?: string; relatedId?: number; assignedTo?: number; createdAt: string; updatedAt: string }
interface TicketMessage { id: number; senderUserId: number; fromStaff: boolean; message: string; createdAt: string }
export const TICKET_CATEGORIES = ['BOOKING', 'PAYMENT', 'CANCELLATION', 'REFUND', 'TICKET', 'SUBSCRIPTION', 'EARNINGS', 'DOCUMENTS', 'RIDE', 'OTHER'];

export function SupportPage() {
  const [status, setStatus] = useState('OPEN');
  const [category, setCategory] = useState('');
  const [mine, setMine] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  return (
    <>
      <PageHeader title="Support Tickets" subtitle="Reply in the thread; the first staff reply moves the ticket to IN PROGRESS and assigns it to you. Users get an in-app notification." />
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Status" value={status} onChange={setStatus} options={['', 'OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map((s) => ({ value: s, label: s ? s.replace('_', ' ') : 'Any' }))} />
          <SelectField label="Category" value={category} onChange={setCategory} options={['', ...TICKET_CATEGORIES].map((s) => ({ value: s, label: s || 'Any' }))} />
          <SelectField label="Assigned" value={mine} onChange={setMine} options={[{ value: '', label: 'Anyone' }, { value: 'true', label: 'Mine' }]} />
        </div>
        <ApiTable<Ticket> refreshKey={tick} path={(page) => '/api/admin/support/tickets' + query({ status, category, mine, page })} caption="Tickets" emptyText="No tickets"
          columns={[
            { key: 'ref', header: 'Ticket', render: (t) => <><b className="mono">{t.ticketRef}</b><div className="small muted">{t.requesterRole}</div></> },
            { key: 'subject', header: 'Subject', render: (t) => <>{t.subject}<div className="small muted">{t.category}{t.relatedType ? ` · ${t.relatedType} #${t.relatedId}` : ''}</div></> },
            { key: 'priority', header: 'Priority', render: (t) => <StatusBadge value={t.priority} /> },
            { key: 'status', header: 'Status', render: (t) => <StatusBadge value={t.status} /> },
            { key: 'assigned', header: 'Assigned', render: (t) => (t.assignedTo ? '#' + t.assignedTo : '—') },
            { key: 'updated', header: 'Updated', render: (t) => dateTime(t.updatedAt) },
            { key: 'act', header: '', render: (t) => <button className="btn btn-sm" onClick={() => setOpen(t.id)}>Open</button> },
          ]} />
      </div>
      {open != null && <TicketView id={open} onClose={() => { setOpen(null); setTick(tick + 1); }} />}
    </>
  );
}

function TicketView({ id, onClose }: { id: number; onClose: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, loading, reload } = useAsync(() => api.get<{ ticket: Ticket; messages: TicketMessage[] }>(`/api/admin/support/tickets/${id}`), [id]);
  const [reply, setReply] = useState('');
  const [busy, setBusy] = useState(false);
  const t = data?.ticket;
  const send = async () => {
    if (!reply.trim()) return;
    setBusy(true);
    try { await api.post(`/api/admin/support/tickets/${id}/reply`, { message: reply.trim() }); setReply(''); toast('Reply sent'); reload(); }
    catch (e) { toast(errorText(e), true); } finally { setBusy(false); }
  };
  return (
    <Modal title={t ? `${t.ticketRef} · ${t.subject}` : 'Ticket'} onClose={onClose}>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading || !data || !t ? <LoadingState /> : (
        <div className="stack">
          <div className="row" style={{ flexWrap: 'wrap', gap: 6 }}>
            <StatusBadge value={t.status} /> <StatusBadge value={t.priority} />
            <RunButton label="Assign to me" run={() => api.post(`/api/admin/support/tickets/${id}/assign`, { assigneeId: null, reason: 'Taking this ticket' })} onDone={reload} />
            <FormButton label="Change status" small title="Ticket status / priority"
              fields={[{ name: 'status', label: 'Status', type: 'select', options: ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map((s) => ({ value: s, label: s.replace('_', ' ') })) },
                { name: 'priority', label: 'Priority', type: 'select', options: ['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((s) => ({ value: s, label: s })) },
                { name: 'note', label: 'Note to the user', type: 'textarea' }]}
              initial={{ status: t.status, priority: t.priority }} onSubmit={(p) => api.post(`/api/admin/support/tickets/${id}/status`, p)} onDone={reload} />
          </div>
          {t.description && <div className="card card-pad small">{t.description}</div>}
          <div className="stack" style={{ maxHeight: 320, overflow: 'auto' }} aria-label="Messages">
            {data.messages.map((m) => (
              <div key={m.id} className={'card card-pad small' + (m.fromStaff ? '' : ' muted')} style={{ marginLeft: m.fromStaff ? 40 : 0, marginRight: m.fromStaff ? 0 : 40 }}>
                <div className="small muted">{m.fromStaff ? 'Staff #' + m.senderUserId : 'User'} · {dateTime(m.createdAt)}</div>
                <div style={{ whiteSpace: 'pre-wrap' }}>{m.message}</div>
              </div>
            ))}
          </div>
          {t.status !== 'CLOSED' ? <>
            <TextArea label="Reply" value={reply} onChange={setReply} />
            <div><button className="btn btn-primary" onClick={send} disabled={busy || !reply.trim()}>{busy ? 'Sending…' : 'Send reply'}</button></div>
          </> : <p className="small muted">This ticket is closed. No more messages.</p>}
        </div>
      )}
    </Modal>
  );
}

// ---------------- Chatbot ----------------
interface Intent { id: number; role: string; topic: string; languageCode: string; keywords: string; answer: string; active: boolean; sortOrder: number; updatedAt: string }

export function ChatbotPage() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const [role, setRole] = useState('');
  const [lang, setLang] = useState('');
  const { data, error, loading, reload } = useAsync(() => api.get<Intent[]>('/api/admin/chatbot/intents'), []);
  const rows = (data ?? []).filter((i) => (!role || i.role === role) && (!lang || i.languageCode === lang));
  const fields: FormField[] = [
    { name: 'role', label: 'For', type: 'select', required: true, options: ['CUSTOMER', 'DRIVER', 'OPERATOR', 'ADMIN'].map((r) => ({ value: r, label: r })) },
    { name: 'topic', label: 'Topic', required: true, pattern: /^.{1,40}$/, patternMessage: 'At most 40 characters' },
    { name: 'languageCode', label: 'Language', type: 'select', required: true, options: [{ value: 'en', label: 'English' }, { value: 'te', label: 'Telugu' }, { value: 'hi', label: 'Hindi' }] },
    { name: 'keywords', label: 'Keywords (comma separated)', required: true },
    { name: 'answer', label: 'Answer', type: 'textarea', required: true },
    { name: 'sortOrder', label: 'Order', type: 'number', min: 0, max: 1000 },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
  return (
    <>
      <PageHeader title="Chatbot" subtitle="Rule-based answers matched by keywords. If nothing matches, the app offers to create a support ticket."
        actions={isSuper && <FormButton label="Add answer" primary title="Add chatbot answer" fields={fields} reason initial={{ active: true, languageCode: 'en', role: 'CUSTOMER', sortOrder: '100' }}
          onSubmit={(p, reason) => api.post('/api/admin/chatbot/intents', { ...p, reason })} onDone={reload} />} />
      <div className="card">
        <div className="card-head filters">
          <SelectField label="For" value={role} onChange={setRole} options={['', 'CUSTOMER', 'DRIVER', 'OPERATOR', 'ADMIN'].map((r) => ({ value: r, label: r || 'Everyone' }))} />
          <SelectField label="Language" value={lang} onChange={setLang} options={[{ value: '', label: 'All' }, { value: 'en', label: 'English' }, { value: 'te', label: 'Telugu' }, { value: 'hi', label: 'Hindi' }]} />
          <ChatTester />
        </div>
        <DataTable<Intent> rows={data ? rows : undefined} loading={loading} error={error} onRetry={reload} rowKey={(i) => i.id} caption="Chatbot answers" emptyText="No answers"
          columns={[
            { key: 'topic', header: 'Topic', render: (i) => <><b>{i.topic}</b><div className="small muted">{i.role} · {i.languageCode}</div></> },
            { key: 'keywords', header: 'Keywords', render: (i) => <span className="small">{i.keywords}</span> },
            { key: 'answer', header: 'Answer', render: (i) => <span className="small">{i.answer.length > 120 ? i.answer.slice(0, 120) + '…' : i.answer}</span> },
            { key: 'active', header: 'Active', render: (i) => <BoolBadge value={i.active} /> },
            { key: 'act', header: '', render: (i) => isSuper && <div className="row" style={{ gap: 4 }}>
              <FormButton label="Edit" small title={'Edit ' + i.topic} fields={fields} reason initial={toValues(i as unknown as Record<string, unknown>, fields)}
                onSubmit={(p, reason) => api.put(`/api/admin/chatbot/intents/${i.id}`, { ...p, reason })} onDone={reload} />
              <ActionButton label="Delete" danger title={'Delete ' + i.topic} run={(reason) => api.del(`/api/admin/chatbot/intents/${i.id}`, { reason })} onDone={reload} />
            </div> },
          ]} />
      </div>
    </>
  );
}

function ChatTester() {
  const { api } = useAuth();
  const [open, setOpen] = useState(false);
  const [msg, setMsg] = useState('');
  const [role, setRole] = useState('CUSTOMER');
  const [lang, setLang] = useState('en');
  const [reply, setReply] = useState<Record<string, unknown> | null>(null);
  const [err, setErr] = useState('');
  return (
    <>
      <button className="btn btn-sm" onClick={() => setOpen(true)}>Test the chatbot</button>
      {open && (
        <Modal title="Test the chatbot" onClose={() => setOpen(false)}>
          <form className="stack" onSubmit={async (e) => { e.preventDefault(); setErr(''); try { setReply(await api.post('/api/chatbot/ask', { message: msg, role, language: lang })); } catch (x) { setErr(errorText(x)); } }}>
            <div className="form-grid">
              <SelectField label="As" value={role} onChange={setRole} options={['CUSTOMER', 'DRIVER', 'OPERATOR', 'ADMIN'].map((r) => ({ value: r, label: r }))} />
              <SelectField label="Language" value={lang} onChange={setLang} options={[{ value: 'en', label: 'English' }, { value: 'te', label: 'Telugu' }, { value: 'hi', label: 'Hindi' }]} />
            </div>
            <TextField label="Question" value={msg} onChange={setMsg} />
            <div><button className="btn btn-primary" type="submit" disabled={!msg.trim()}>Ask</button></div>
            {err && <div className="alert alert-bad">{err}</div>}
            {reply && <KeyValues data={{ Matched: reply.matched ? 'Yes' : 'No', Topic: reply.topic, Answer: reply.answer }} />}
          </form>
        </Modal>
      )}
    </>
  );
}

// ---------------- Languages & translations ----------------
interface Language { code: string; name: string; nativeName: string; enabled: boolean; isDefault?: boolean; default?: boolean; sortOrder: number }
interface Translation { id: number; languageCode: string; msgKey: string; value?: string; draftValue?: string; published: boolean; updatedAt: string }

export function LanguagesPage() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const canCity = useCan(SUPER, CITY);
  const [tab, setTab] = useState<'langs' | 'texts' | 'cities'>('langs');
  const langs = useAsync(() => api.get<Language[]>('/api/admin/languages'), []);
  return (
    <>
      <PageHeader title="Languages" subtitle="English, Telugu and Hindi texts. Edits are saved as drafts; users see them only after Publish." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'langs', label: 'Languages' }, ...(isSuper ? [{ id: 'texts' as const, label: 'Translations' }] : []), ...(canCity ? [{ id: 'cities' as const, label: 'City default language' }] : [])]} />
      {tab === 'langs' && (
        <div className="card">
          <DataTable<Language> rows={langs.data} loading={langs.loading} error={langs.error} onRetry={langs.reload} rowKey={(l) => l.code} caption="Languages"
            columns={[
              { key: 'name', header: 'Language', render: (l) => <><b>{l.name}</b> <span className="muted">{l.nativeName}</span> <span className="mono small">{l.code}</span></> },
              { key: 'enabled', header: 'Enabled', render: (l) => <BoolBadge value={l.enabled} /> },
              { key: 'default', header: 'Default', render: (l) => <BoolBadge value={l.isDefault ?? l.default} /> },
              { key: 'sortOrder', header: 'Order' },
              { key: 'act', header: '', render: (l) => isSuper && <div className="row" style={{ gap: 4 }}>
                <FormButton label="Edit" small title={'Edit ' + l.name} reason fields={[{ name: 'enabled', label: 'Enabled', type: 'checkbox' }, { name: 'sortOrder', label: 'Order', type: 'number', min: 0, max: 100 }]}
                  initial={{ enabled: l.enabled, sortOrder: String(l.sortOrder) }} onSubmit={(p, reason) => api.put(`/api/admin/languages/${l.code}`, { ...p, reason })} onDone={langs.reload} />
                {!(l.isDefault ?? l.default) && l.enabled && <ActionButton label="Make default" title={'Make ' + l.name + ' the default'} run={(reason) => api.post(`/api/admin/languages/${l.code}/default`, { reason })} onDone={langs.reload} />}
              </div> },
            ]} />
        </div>
      )}
      {tab === 'texts' && <Translations langs={langs.data ?? []} />}
      {tab === 'cities' && <CityLanguages langs={(langs.data ?? []).filter((l) => l.enabled)} />}
    </>
  );
}

function Translations({ langs }: { langs: Language[] }) {
  const { api } = useAuth();
  const toast = useToast();
  const [lang, setLang] = useState('te');
  const [q, setQ] = useState('');
  const [tick, setTick] = useState(0);
  const exportJson = async () => {
    try {
      const data = await api.get<Record<string, string>>(`/api/admin/translations/${lang}/export`);
      const a = document.createElement('a');
      a.href = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
      a.download = `translations_${lang}.json`;
      a.click();
    } catch (e) { toast(errorText(e), true); }
  };
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Language" value={lang} onChange={setLang} options={langs.map((l) => ({ value: l.code, label: l.name }))} />
        <TextField label="Search key or text" value={q} onChange={setQ} />
        <FormButton label="Add / edit text" small title="Save draft text" fields={[{ name: 'key', label: 'Key', required: true, hint: 'e.g. home.title' }, { name: 'value', label: 'Text', type: 'textarea', required: true }]}
          onSubmit={(p) => api.put('/api/admin/translations', { ...p, languageCode: lang })} onDone={() => setTick(tick + 1)} />
        <ActionButton label="Publish drafts" title={'Publish all ' + lang + ' drafts'} description="Users get the new texts on their next app start." run={(reason) => api.post(`/api/admin/translations/${lang}/publish`, { reason })} onDone={() => setTick(tick + 1)} />
        <button className="btn btn-sm" onClick={exportJson}>Export JSON</button>
        <ImportButton lang={lang} onDone={() => setTick(tick + 1)} />
      </div>
      <ApiTable<Translation> refreshKey={tick} path={(page) => '/api/admin/translations' + query({ lang, q, page })} caption="Translations" emptyText="No texts"
        columns={[
          { key: 'key', header: 'Key', render: (t) => <span className="mono small">{t.msgKey}</span> },
          { key: 'value', header: 'Published text', render: (t) => t.value ?? <span className="muted">—</span> },
          { key: 'draft', header: 'Draft', render: (t) => (t.draftValue && t.draftValue !== t.value ? <span className="badge badge-warn">{t.draftValue}</span> : '—') },
          { key: 'pub', header: 'Published', render: (t) => <BoolBadge value={t.published} /> },
          { key: 'act', header: '', render: (t) => <div className="row" style={{ gap: 4 }}>
            <FormButton label="Edit" small title={t.msgKey} fields={[{ name: 'value', label: 'Text', type: 'textarea', required: true }]} initial={{ value: t.draftValue ?? t.value ?? '' }}
              onSubmit={(p) => api.put('/api/admin/translations', { languageCode: lang, key: t.msgKey, value: p.value })} onDone={() => setTick(tick + 1)} />
            <ActionButton label="Delete" danger title={'Delete ' + t.msgKey} run={(reason) => api.del(`/api/admin/translations/${t.id}`, { reason })} onDone={() => setTick(tick + 1)} />
          </div> },
        ]} />
    </div>
  );
}

/** Import must be a flat JSON object of key → text. */
export function parseImport(text: string): Record<string, string> {
  let data: unknown;
  try { data = JSON.parse(text); } catch { throw new Error('This is not valid JSON'); }
  if (!data || typeof data !== 'object' || Array.isArray(data)) throw new Error('Expected an object like {"key": "text"}');
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(data as Record<string, unknown>)) {
    if (typeof v !== 'string') throw new Error(`Value of "${k}" must be text`);
    out[k] = v;
  }
  if (Object.keys(out).length === 0) throw new Error('The file has no texts');
  return out;
}

function ImportButton({ lang, onDone }: { lang: string; onDone: () => void }) {
  const { api } = useAuth();
  return <FormButton label="Import JSON" small title={'Import drafts for ' + lang} reason
    fields={[{ name: 'json', label: 'Paste JSON ({"key": "text"})', type: 'textarea', required: true }]}
    onSubmit={(p, reason) => api.post(`/api/admin/translations/${lang}/import`, { entries: parseImport(String(p.json)), reason })} onDone={onDone} />;
}

function CityLanguages({ langs }: { langs: Language[] }) {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<City[]>('/api/admin/cities'), []);
  return (
    <div className="card">
      <DataTable<City> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(c) => c.id} caption="City default language"
        columns={[
          { key: 'name', header: 'City' }, { key: 'defaultLanguage', header: 'Default language' },
          { key: 'act', header: '', render: (c) => <FormButton label="Change" small title={'Default language for ' + c.name} reason
            fields={[{ name: 'languageCode', label: 'Language', type: 'select', required: true, options: langs.map((l) => ({ value: l.code, label: l.name })) }]}
            initial={{ languageCode: c.defaultLanguage }} onSubmit={(p, reason) => api.put(`/api/admin/languages/city-default/${c.id}`, { ...p, reason })} onDone={reload} /> },
        ]} />
    </div>
  );
}
