import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { CITY, SUPER, SUPPORT } from '../nav';
import { BoolBadge, DataTable, ErrorState, KeyValues, LoadingState, Modal, PageHeader, SelectField, StatusBadge, Tabs, dateOnly, dateTime, errorText, money, useAsync, useToast } from '../ui/components';
import { ActionButton, ApiTable, FormButton, FormField } from '../ui/resource';
import { City } from './GeoPages';

export interface DriverProfile {
  userId: number; status: string; cityId: number; online: boolean; activeVehicleId?: number; ratingAvg: number; ratingCount: number; settlementCycle: string;
  localrideBlocked: boolean; friendlyrideBlocked: boolean; restrictionReason?: string; reviewNote?: string; submittedAt?: string; approvedAt?: string; createdAt: string;
}
export interface Vehicle { id: number; ownerUserId: number; vehicleType: string; registrationNumber: string; make?: string; model?: string; color?: string; seats: number; status: string; reviewNote?: string; createdAt: string }
export interface VDoc { id: number; ownerType: string; ownerId: number; userId: number; docType: string; docNumber?: string; originalName?: string; contentType?: string; fileSize: number; expiresOn?: string; status: string; reviewNote?: string; createdAt: string }
/** One document a driver or vehicle needs, with its review state (from the backend; never decided in the browser). */
export interface DocRequirement { ownerType: string; ownerId: number; docType: string; state: string; documentId?: number; note?: string; expiresOn?: string }
const DOC_NAMES: Record<string, string> = { IDENTITY: 'Identity proof', DRIVING_LICENCE: 'Driving licence', VEHICLE_RC: 'Vehicle RC', INSURANCE: 'Insurance', PERMIT: 'Permit', FITNESS: 'Fitness certificate' };
const STATE_NAMES: Record<string, string> = { NOT_UPLOADED: 'Not uploaded', PENDING_REVIEW: 'Pending review', APPROVED: 'Approved', REJECTED: 'Rejected', RESUBMIT: 'Resubmission required', EXPIRED: 'Expired' };
export const docName = (t: string) => DOC_NAMES[t] ?? t;
export const stateName = (s: string) => STATE_NAMES[s] ?? s;

/** Summary line: what is still needed and what waits for review, kept apart. */
export function requirementSummary(reqs: DocRequirement[] | undefined, legacyMissing: string[], vehicles: Vehicle[] = []): { needed: string; waiting: string } {
  if (!reqs) return { needed: legacyMissing.length ? legacyMissing.join(', ') : 'None', waiting: '—' };
  const label = (r: DocRequirement) => {
    const v = r.ownerType === 'VEHICLE' ? vehicles.find((x) => x.id === r.ownerId) : undefined;
    return docName(r.docType) + (v ? ` (${v.registrationNumber})` : '') + (r.state === 'NOT_UPLOADED' ? '' : ` – ${stateName(r.state).toLowerCase()}`);
  };
  const needed = reqs.filter((r) => ['NOT_UPLOADED', 'REJECTED', 'RESUBMIT', 'EXPIRED'].includes(r.state)).map(label);
  const waiting = reqs.filter((r) => r.state === 'PENDING_REVIEW').map((r) => docName(r.docType) + (r.ownerType === 'VEHICLE' ? ` (${vehicles.find((x) => x.id === r.ownerId)?.registrationNumber ?? 'vehicle'})` : ''));
  return { needed: needed.length ? needed.join(', ') : 'None', waiting: waiting.length ? waiting.join(', ') : 'None' };
}

interface ProfileView { profile: DriverProfile; fullName: string; phone: string; vehicles: Vehicle[]; documents: VDoc[]; missing: string[]; requirements?: DocRequirement[]; activeSubscription?: { kind: string; status: string; endAt: string } }
interface LedgerEntry { id?: number; entryType?: string; type?: string; amount: number; createdAt?: string; note?: string; description?: string }

export const DRIVER_STATUSES = ['', 'DRAFT', 'PENDING', 'MORE_INFO', 'APPROVED', 'REJECTED', 'SUSPENDED'];
export const VEHICLE_STATUSES = ['', 'PENDING', 'MORE_INFO', 'APPROVED', 'REJECTED', 'SUSPENDED'];

export function useCityNames() {
  const { api } = useAuth();
  const { data } = useAsync(() => api.get<City[]>('/api/admin/cities').catch(() => [] as City[]), []);
  return (id?: number) => (id == null ? '—' : data?.find((c) => c.id === id)?.name ?? '#' + id);
}

/** APPROVE needs no note; REJECT / MORE_INFO / SUSPEND need a reason the person will see. */
export function checkDecision(decision: string, note: string): string | null {
  if (!decision) return 'Choose a decision';
  if (decision !== 'APPROVE' && note.trim().length < 3) return 'Please write the reason (at least 3 characters). The driver sees it.';
  return null;
}

function decisionFields(options: string[]): FormField[] {
  return [
    { name: 'decision', label: 'Decision', type: 'select', required: true, options: options.map((o) => ({ value: o, label: o.replace('_', ' ') })) },
    { name: 'note', label: 'Reason / note to the driver', type: 'textarea' },
  ];
}

export function DecisionButton({ label = 'Review', title, options, path, onDone }: { label?: string; title: string; options: string[]; path: string; onDone: () => void }) {
  const { api } = useAuth();
  return (
    <FormButton label={label} small title={title} fields={decisionFields(options)} submitLabel="Save decision"
      onSubmit={async (p) => {
        const d = String(p.decision ?? ''), n = String(p.note ?? '');
        const err = checkDecision(d, n);
        if (err) throw new Error(err);
        await api.post(path, { decision: d, note: n.trim() || null });
      }} onDone={onDone} />
  );
}

/** Opens a protected document in a new tab (the file is fetched with the admin token). */
export function DocLink({ doc }: { doc: VDoc }) {
  const { api } = useAuth();
  const toast = useToast();
  return (
    <button className="btn btn-sm btn-ghost" onClick={async () => {
      try {
        const b = await api.blob(`/api/admin/drivers/documents/${doc.id}/file`);
        const url = URL.createObjectURL(b);
        window.open(url, '_blank', 'noopener');
        setTimeout(() => URL.revokeObjectURL(url), 60000);
      } catch (e) { toast(errorText(e), true); }
    }}>Open file</button>
  );
}

export function DocTable({ docs, onChanged, canReview }: { docs: VDoc[]; onChanged: () => void; canReview: boolean }) {
  return (
    <DataTable<VDoc> rows={docs} rowKey={(d) => d.id} caption="Documents" emptyText="No documents uploaded"
      columns={[
        { key: 'type', header: 'Document', render: (d) => <><b>{d.docType.replace(/_/g, ' ')}</b><div className="small muted">{d.docNumber ?? ''}</div></> },
        { key: 'exp', header: 'Expires', render: (d) => (d.expiresOn ? dateOnly(d.expiresOn) : '—') },
        { key: 'status', header: 'Status', render: (d) => <><StatusBadge value={d.status} />{d.reviewNote && <div className="small muted">{d.reviewNote}</div>}</> },
        { key: 'up', header: 'Uploaded', render: (d) => dateTime(d.createdAt) },
        { key: 'act', header: '', render: (d) => d.status !== 'REPLACED' && <div className="row" style={{ gap: 4 }}>
          <DocLink doc={d} />
          {canReview && ['SUBMITTED', 'MORE_INFO', 'APPROVED'].includes(d.status) &&
            <DecisionButton title={'Review ' + d.docType.replace(/_/g, ' ')} options={['APPROVE', 'REJECT', 'MORE_INFO']} path={`/api/admin/drivers/documents/${d.id}/review`} onDone={onChanged} />}
        </div> },
      ]} />
  );
}

// ---------------- Drivers ----------------

export function DriversPage() {
  const [tab, setTab] = useState<'drivers' | 'docs'>('drivers');
  return (
    <>
      <PageHeader title="Drivers" subtitle="Approve documents first, then the driver. Vehicles are approved separately (Vehicles page). All actions are audited." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'drivers', label: 'Drivers' }, { id: 'docs', label: 'Documents waiting' }]} />
      {tab === 'drivers' ? <DriverList /> : <PendingDocs />}
    </>
  );
}

function DriverList() {
  const cityName = useCityNames();
  const [status, setStatus] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={DRIVER_STATUSES.map((s) => ({ value: s, label: s ? s.replace('_', ' ') : 'Any' }))} />
      </div>
      <ApiTable<DriverProfile> refreshKey={tick} path={(page) => '/api/admin/drivers' + query({ status, page })} caption="Drivers" emptyText="No drivers"
        columns={[
          { key: 'id', header: 'Driver', render: (d) => <span className="mono">#{d.userId}</span> },
          { key: 'city', header: 'City', render: (d) => cityName(d.cityId) },
          { key: 'status', header: 'Status', render: (d) => <StatusBadge value={d.status} /> },
          { key: 'online', header: 'Online', render: (d) => <BoolBadge value={d.online} yes="Online" no="Offline" /> },
          { key: 'rating', header: 'Rating', render: (d) => (d.ratingCount ? `${Number(d.ratingAvg ?? 0).toFixed(1)} (${d.ratingCount})` : 'New') },
          { key: 'blocks', header: 'Restrictions', render: (d) => [d.localrideBlocked && 'LocalRide blocked', d.friendlyrideBlocked && 'FriendlyRide blocked'].filter(Boolean).join(', ') || '—' },
          { key: 'sub', header: 'Submitted', render: (d) => dateTime(d.submittedAt) },
          { key: 'act', header: '', render: (d) => <button className="btn btn-sm" onClick={() => setOpen(d.userId)}>Open</button> },
        ]} />
      {open != null && <DriverDetail userId={open} onClose={() => { setOpen(null); setTick(tick + 1); }} />}
    </div>
  );
}

function DriverDetail({ userId, onClose }: { userId: number; onClose: () => void }) {
  const { api } = useAuth();
  const cityName = useCityNames();
  const canReview = useCan(SUPER, CITY);
  const canSuspend = useCan(SUPER, CITY, SUPPORT);
  const canAdjust = useCan(SUPER);
  const { data, error, loading, reload } = useAsync(() => api.get<ProfileView>(`/api/admin/drivers/${userId}`), [userId]);
  const [tab, setTab] = useState<'docs' | 'vehicles' | 'earnings'>('docs');
  const p = data?.profile;
  return (
    <Modal title={data ? `${data.fullName} · ${data.phone}` : 'Driver #' + userId} onClose={onClose}>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading || !data || !p ? <LoadingState /> : (
        <div className="stack">
          <div className="row" style={{ flexWrap: 'wrap', gap: 6 }}>
            {canReview && <DecisionButton label="Decide driver" title="Driver decision" options={['APPROVE', 'REJECT', 'MORE_INFO']} path={`/api/admin/drivers/${userId}/review`} onDone={reload} />}
            {canSuspend && p.status !== 'SUSPENDED' && <ActionButton label="Suspend" danger title="Suspend driver" description="The driver goes offline and cannot take rides."
              run={(reason) => api.post(`/api/admin/drivers/${userId}/suspend`, { reason })} onDone={reload} />}
            {canReview && p.status === 'SUSPENDED' && <ActionButton label="Reinstate" title="Reinstate driver" run={(reason) => api.post(`/api/admin/drivers/${userId}/reinstate`, { reason })} onDone={reload} />}
            {canSuspend && <RestrictButton userId={userId} profile={p} onDone={reload} />}
            {canAdjust && <FormButton label="Ledger adjustment" small title="Ledger adjustment (Super Admin)" reason
              fields={[{ name: 'amount', label: 'Amount (₹, minus to deduct)', type: 'number', required: true, step: '0.01', min: -100000, max: 100000 }]}
              onSubmit={(v, reason) => { if (Number(v.amount) === 0) throw new Error('Amount cannot be zero'); return api.post(`/api/admin/drivers/${userId}/ledger-adjustment`, { amount: v.amount, reason }); }}
              onDone={reload} />}
          </div>
          <KeyValues data={{ Status: p.status, City: cityName(p.cityId), Online: p.online ? 'Yes' : 'No', 'Settlement cycle': p.settlementCycle,
            Subscription: data.activeSubscription ? `${data.activeSubscription.kind} until ${dateTime(data.activeSubscription.endAt)}` : 'None',
            'Still needed from driver': requirementSummary(data.requirements, data.missing, data.vehicles).needed,
            'Waiting for your review': requirementSummary(data.requirements, data.missing, data.vehicles).waiting,
            'Review note': p.reviewNote, Restriction: p.restrictionReason }} />
          <Tabs value={tab} onChange={setTab} tabs={[{ id: 'docs', label: 'Documents' }, { id: 'vehicles', label: 'Vehicles' }, { id: 'earnings', label: 'Earnings' }]} />
          {tab === 'docs' && <DocTable docs={data.documents} onChanged={reload} canReview={canReview} />}
          {tab === 'vehicles' && <DataTable<Vehicle> rows={data.vehicles} rowKey={(v) => v.id} caption="Vehicles" emptyText="No vehicles"
            columns={[
              { key: 'reg', header: 'Number', render: (v) => <span className="mono">{v.registrationNumber}</span> },
              { key: 'type', header: 'Type', render: (v) => v.vehicleType },
              { key: 'status', header: 'Status', render: (v) => <StatusBadge value={v.status} /> },
              { key: 'active', header: 'Active vehicle', render: (v) => <BoolBadge value={v.id === p.activeVehicleId} /> },
            ]} />}
          {tab === 'earnings' && <Earnings userId={userId} />}
        </div>
      )}
    </Modal>
  );
}

function RestrictButton({ userId, profile, onDone }: { userId: number; profile: DriverProfile; onDone: () => void }) {
  const { api } = useAuth();
  const fields: FormField[] = [
    { name: 'localride', label: 'Block LocalRide', type: 'checkbox' },
    { name: 'friendlyride', label: 'Block FriendlyRide', type: 'checkbox' },
  ];
  return <FormButton label="Restrictions" small title="Service restrictions" fields={fields} reason
    initial={{ localride: profile.localrideBlocked, friendlyride: profile.friendlyrideBlocked }}
    onSubmit={(p, reason) => api.post(`/api/admin/drivers/${userId}/restrictions`, { ...p, reason })} onDone={onDone} />;
}

function Earnings({ userId }: { userId: number }) {
  const { api } = useAuth();
  const [period, setPeriod] = useState('MONTHLY');
  const { data, error, loading, reload } = useAsync(() => api.get<Record<string, unknown>>(`/api/admin/drivers/${userId}/earnings?period=${period}`), [userId, period]);
  const entries = (data?.entries ?? data?.ledger ?? []) as LedgerEntry[];
  const totals = data ? Object.fromEntries(Object.entries(data).filter(([, v]) => typeof v === 'number' || typeof v === 'string')) : {};
  return (
    <div className="stack">
      <SelectField label="Period" value={period} onChange={setPeriod} options={['DAILY', 'WEEKLY', 'MONTHLY'].map((p) => ({ value: p, label: p }))} />
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState /> : <>
        <KeyValues data={totals} />
        {entries.length > 0 && <DataTable<LedgerEntry> rows={entries} caption="Ledger" rowKey={(e) => String(e.id ?? Math.random())}
          columns={[
            { key: 'type', header: 'Type', render: (e) => (e.entryType ?? e.type ?? '').replace(/_/g, ' ') },
            { key: 'amount', header: 'Amount', render: (e) => money(e.amount) },
            { key: 'at', header: 'When', render: (e) => dateTime(e.createdAt) },
            { key: 'note', header: 'Note', render: (e) => e.note ?? e.description ?? '' },
          ]} />}
      </>}
    </div>
  );
}

function PendingDocs() {
  const canReview = useCan(SUPER, CITY);
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <ApiTable<VDoc> refreshKey={tick} path={(page) => '/api/admin/drivers/documents/pending' + query({ page })} caption="Documents waiting for review" emptyText="No documents waiting"
        columns={[
          { key: 'user', header: 'Driver', render: (d) => <span className="mono">#{d.userId}</span> },
          { key: 'owner', header: 'For', render: (d) => (d.ownerType === 'VEHICLE' ? 'Vehicle #' + d.ownerId : 'Driver') },
          { key: 'type', header: 'Document', render: (d) => d.docType.replace(/_/g, ' ') },
          { key: 'exp', header: 'Expires', render: (d) => (d.expiresOn ? dateOnly(d.expiresOn) : '—') },
          { key: 'up', header: 'Uploaded', render: (d) => dateTime(d.createdAt) },
          { key: 'act', header: '', render: (d) => <div className="row" style={{ gap: 4 }}><DocLink doc={d} />
            {canReview && <DecisionButton title={'Review ' + d.docType.replace(/_/g, ' ')} options={['APPROVE', 'REJECT', 'MORE_INFO']} path={`/api/admin/drivers/documents/${d.id}/review`} onDone={() => setTick(tick + 1)} />}</div> },
        ]} />
    </div>
  );
}

// ---------------- Vehicles ----------------

export function VehiclesPage() {
  const { api } = useAuth();
  const canReview = useCan(SUPER, CITY);
  const [status, setStatus] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  const detail = useAsync(async () => (open == null ? null : await api.get<{ vehicle: Vehicle; documents: VDoc[]; missing: string[]; requirements?: DocRequirement[] }>(`/api/admin/vehicles/${open}`)), [open, tick]);
  return (
    <>
      <PageHeader title="Vehicles" subtitle="Each vehicle needs RC + insurance (and permit / fitness for some types) approved before the vehicle can be approved." />
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Status" value={status} onChange={setStatus} options={VEHICLE_STATUSES.map((s) => ({ value: s, label: s ? s.replace('_', ' ') : 'Any' }))} />
        </div>
        <ApiTable<Vehicle> refreshKey={tick} path={(page) => '/api/admin/vehicles' + query({ status, page })} caption="Vehicles" emptyText="No vehicles"
          columns={[
            { key: 'reg', header: 'Number', render: (v) => <span className="mono">{v.registrationNumber}</span> },
            { key: 'type', header: 'Type', render: (v) => v.vehicleType },
            { key: 'model', header: 'Model', render: (v) => [v.make, v.model, v.color].filter(Boolean).join(' ') || '—' },
            { key: 'seats', header: 'Seats' },
            { key: 'owner', header: 'Driver', render: (v) => <span className="mono">#{v.ownerUserId}</span> },
            { key: 'status', header: 'Status', render: (v) => <StatusBadge value={v.status} /> },
            { key: 'act', header: '', render: (v) => <button className="btn btn-sm" onClick={() => setOpen(v.id)}>Open</button> },
          ]} />
      </div>
      {open != null && (
        <Modal title="Vehicle" onClose={() => setOpen(null)}>
          {detail.error ? <ErrorState error={detail.error} onRetry={detail.reload} /> : !detail.data ? <LoadingState /> : (
            <div className="stack">
              <div className="row">
                {canReview && <DecisionButton label="Decide vehicle" title="Vehicle decision" options={['APPROVE', 'REJECT', 'MORE_INFO', 'SUSPEND']}
                  path={`/api/admin/vehicles/${open}/review`} onDone={() => setTick(tick + 1)} />}
              </div>
              <KeyValues data={{ Number: detail.data.vehicle.registrationNumber, Type: detail.data.vehicle.vehicleType, Status: detail.data.vehicle.status,
                Seats: detail.data.vehicle.seats,
                'Still needed from driver': requirementSummary(detail.data.requirements, detail.data.missing).needed,
                'Waiting for your review': requirementSummary(detail.data.requirements, detail.data.missing).waiting,
                'Review note': detail.data.vehicle.reviewNote }} />
              <DocTable docs={detail.data.documents} canReview={canReview} onChanged={() => setTick(tick + 1)} />
            </div>
          )}
        </Modal>
      )}
    </>
  );
}

// ---------------- Subscriptions ----------------

interface Plan { id: number; vehicleType: string; name: string; amount: number; durationDays: number; trialDays: number; active: boolean }
interface DriverSub { id: number; driverUserId: number; planId?: number; kind: string; status: string; startAt: string; endAt: string; amount: number; note?: string }

const planFields: FormField[] = [
  { name: 'vehicleType', label: 'Vehicle type', type: 'select', required: true, options: ['BIKE', 'AUTO', 'CAB'].map((v) => ({ value: v, label: v })) },
  { name: 'name', label: 'Plan name', required: true },
  { name: 'amount', label: 'Price (₹)', type: 'number', required: true, min: 0, step: '0.01' },
  { name: 'durationDays', label: 'Days', type: 'number', required: true, min: 1, max: 366 },
  { name: 'trialDays', label: 'Free trial days', type: 'number', required: true, min: 0, max: 90 },
  { name: 'active', label: 'Active', type: 'checkbox' },
];

export function SubscriptionsPage() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const plans = useAsync(() => api.get<Plan[]>('/api/admin/subscriptions/plans'), []);
  const [tick, setTick] = useState(0);
  const planName = (id?: number) => plans.data?.find((p) => p.id === id)?.name ?? (id ? '#' + id : '—');
  return (
    <>
      <PageHeader title="Driver Subscriptions" subtitle="LocalRide drivers need an active subscription to go online. Online payment for renewals needs a payment provider (sandbox in testing)."
        actions={isSuper && <>
          <FormButton label="Add plan" primary title="Add plan" fields={planFields} initial={{ active: true, trialDays: '0' }} reason
            onSubmit={(p, reason) => api.post('/api/admin/subscriptions/plans', { ...p, reason })} onDone={plans.reload} />
          <FormButton label="Grant days" title="Grant subscription days" reason
            fields={[
              { name: 'driverUserId', label: 'Driver user id', type: 'number', required: true, min: 1 },
              { name: 'kind', label: 'Kind', type: 'select', required: true, options: ['FREE_ACCESS', 'CUSTOM', 'TRIAL'].map((k) => ({ value: k, label: k.replace('_', ' ') })) },
              { name: 'days', label: 'Days', type: 'number', required: true, min: 1, max: 366 },
            ]}
            onSubmit={(p, reason) => api.post('/api/admin/subscriptions/grant', { ...p, reason })} onDone={() => setTick(tick + 1)} />
        </>} />
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="card-head"><h2>Plans</h2></div>
        <DataTable<Plan> rows={plans.data} loading={plans.loading} error={plans.error} onRetry={plans.reload} rowKey={(p) => p.id} caption="Plans"
          columns={[
            { key: 'name', header: 'Plan', render: (p) => <b>{p.name}</b> }, { key: 'vehicleType', header: 'Vehicle' },
            { key: 'amount', header: 'Price', render: (p) => money(p.amount) }, { key: 'durationDays', header: 'Days' }, { key: 'trialDays', header: 'Trial days' },
            { key: 'active', header: 'Active', render: (p) => <BoolBadge value={p.active} /> },
            { key: 'act', header: '', render: (p) => isSuper && <FormButton label="Edit" small title={'Edit ' + p.name} fields={planFields} reason
              initial={Object.fromEntries(planFields.map((f) => [f.name, f.type === 'checkbox' ? !!(p as unknown as Record<string, unknown>)[f.name] : String((p as unknown as Record<string, unknown>)[f.name] ?? '')]))}
              onSubmit={(v, reason) => api.put(`/api/admin/subscriptions/plans/${p.id}`, { ...v, reason })} onDone={plans.reload} /> },
          ]} />
      </div>
      <div className="card">
        <div className="card-head"><h2>Driver subscriptions</h2></div>
        <ApiTable<DriverSub> refreshKey={tick} path={(page) => '/api/admin/subscriptions' + query({ page })} caption="Subscriptions" emptyText="No subscriptions"
          columns={[
            { key: 'driver', header: 'Driver', render: (s) => <span className="mono">#{s.driverUserId}</span> },
            { key: 'plan', header: 'Plan', render: (s) => planName(s.planId) },
            { key: 'kind', header: 'Kind' },
            { key: 'status', header: 'Status', render: (s) => <StatusBadge value={s.status} /> },
            { key: 'period', header: 'Period', render: (s) => `${dateTime(s.startAt)} – ${dateTime(s.endAt)}` },
            { key: 'amount', header: 'Amount', render: (s) => money(s.amount) },
            { key: 'act', header: '', render: (s) => isSuper && s.status === 'ACTIVE' && <ActionButton label="Cancel" danger title="Cancel subscription"
              description="If LocalRide needs a subscription, the driver is taken offline." run={(reason) => api.post(`/api/admin/subscriptions/${s.id}/cancel`, { reason })} onDone={() => setTick(tick + 1)} /> },
          ]} />
      </div>
    </>
  );
}

// ---------------- Bonuses ----------------

interface BonusPlan { id: number; vehicleType: string; cityId?: number; name: string; rideTarget: number; bonusAmount: number; minRating?: number; validFrom: string; validTo: string; active: boolean }
interface DriverBonus { id: number; planId: number; driverUserId: number; ridesCounted: number; status: string; amount: number; note?: string; approvedAt?: string; paidAt?: string }

export function BonusesPage() {
  const { api } = useAuth();
  const canEdit = useCan(SUPER, CITY);
  const isSuper = useCan(SUPER);
  const cityName = useCityNames();
  const { data: cities } = useAsync(() => api.get<City[]>('/api/admin/cities').catch(() => [] as City[]), []);
  const plans = useAsync(() => api.get<BonusPlan[]>('/api/admin/bonuses/plans'), []);
  const [open, setOpen] = useState<BonusPlan | null>(null);
  const fields: FormField[] = [
    { name: 'name', label: 'Name', required: true },
    { name: 'vehicleType', label: 'Vehicle type', type: 'select', required: true, options: ['BIKE', 'AUTO', 'CAB', 'CAR'].map((v) => ({ value: v, label: v })) },
    { name: 'cityId', label: 'City', type: 'select', searchable: true, options: (cities ?? []).map((c) => ({ value: String(c.id), label: c.name })), hint: 'City Admin must choose one of their cities' },
    { name: 'rideTarget', label: 'Ride target', type: 'number', required: true, min: 1, max: 10000 },
    { name: 'bonusAmount', label: 'Bonus (₹)', type: 'number', required: true, min: 1, step: '0.01' },
    { name: 'minRating', label: 'Minimum rating', type: 'number', min: 1, max: 5, step: '0.1' },
    { name: 'validFrom', label: 'From', type: 'date', required: true },
    { name: 'validTo', label: 'To', type: 'date', required: true },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
  const payload = (p: Record<string, unknown>, reason: string) => {
    if (String(p.validTo) < String(p.validFrom)) throw new Error('"To" date must be on or after "From"');
    return { ...p, cityId: p.cityId == null ? null : Number(p.cityId), reason };
  };
  return (
    <>
      <PageHeader title="Driver Bonuses" subtitle="Evaluate a plan to count rides; Super Admin approves each eligible driver. Approved bonuses are paid with the next settlement."
        actions={canEdit && <FormButton label="Add bonus plan" primary title="Add bonus plan" fields={fields} initial={{ active: true }} reason
          onSubmit={(p, r) => api.post('/api/admin/bonuses/plans', payload(p, r))} onDone={plans.reload} />} />
      <div className="card">
        <DataTable<BonusPlan> rows={plans.data} loading={plans.loading} error={plans.error} onRetry={plans.reload} rowKey={(p) => p.id} caption="Bonus plans" emptyText="No bonus plans"
          columns={[
            { key: 'name', header: 'Plan', render: (p) => <><b>{p.name}</b><div className="small muted">{p.vehicleType} · {p.cityId ? cityName(p.cityId) : 'All cities'}</div></> },
            { key: 'target', header: 'Target', render: (p) => `${p.rideTarget} rides` + (p.minRating ? ` · ★${p.minRating}+` : '') },
            { key: 'amount', header: 'Bonus', render: (p) => money(p.bonusAmount) },
            { key: 'dates', header: 'Valid', render: (p) => `${dateOnly(p.validFrom)} – ${dateOnly(p.validTo)}` },
            { key: 'active', header: 'Active', render: (p) => <BoolBadge value={p.active} /> },
            { key: 'act', header: '', render: (p) => <div className="row" style={{ gap: 4 }}>
              <button className="btn btn-sm" onClick={() => setOpen(p)}>Drivers</button>
              {canEdit && <FormButton label="Edit" small title={'Edit ' + p.name} fields={fields} reason
                initial={Object.fromEntries(fields.map((f) => [f.name, f.type === 'checkbox' ? !!(p as unknown as Record<string, unknown>)[f.name] : String((p as unknown as Record<string, unknown>)[f.name] ?? '')]))}
                onSubmit={(v, r) => api.put(`/api/admin/bonuses/plans/${p.id}`, payload(v, r))} onDone={plans.reload} />}
            </div> },
          ]} />
      </div>
      {open && <BonusDrivers plan={open} canEvaluate={canEdit} canDecide={isSuper} onClose={() => setOpen(null)} />}
    </>
  );
}

function BonusDrivers({ plan, canEvaluate, canDecide, onClose }: { plan: BonusPlan; canEvaluate: boolean; canDecide: boolean; onClose: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, loading, reload, setData } = useAsync(() => api.get<DriverBonus[]>(`/api/admin/bonuses/plans/${plan.id}/drivers`), [plan.id]);
  return (
    <Modal title={'Bonus: ' + plan.name} onClose={onClose} footer={<>
      {canEvaluate && <button className="btn" onClick={async () => { try { setData(await api.post<DriverBonus[]>(`/api/admin/bonuses/plans/${plan.id}/evaluate`)); toast('Rides counted'); } catch (e) { toast(errorText(e), true); } }}>Count rides now</button>}
      <button className="btn btn-primary" onClick={onClose}>Close</button>
    </>}>
      <DataTable<DriverBonus> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(b) => b.id} caption="Drivers" emptyText="No drivers counted yet – press Count rides now"
        columns={[
          { key: 'driver', header: 'Driver', render: (b) => <span className="mono">#{b.driverUserId}</span> },
          { key: 'rides', header: 'Rides', render: (b) => `${b.ridesCounted} / ${plan.rideTarget}` },
          { key: 'status', header: 'Status', render: (b) => <StatusBadge value={b.status} /> },
          { key: 'amount', header: 'Amount', render: (b) => money(b.amount) },
          { key: 'act', header: '', render: (b) => canDecide && b.status === 'ELIGIBLE' && <div className="row" style={{ gap: 4 }}>
            <ActionButton label="Approve" title="Approve bonus" run={(note) => api.post(`/api/admin/bonuses/${b.id}/approve`, { decision: 'APPROVE', note })} onDone={reload} />
            <ActionButton label="Reject" danger title="Reject bonus" run={(reason) => api.post(`/api/admin/bonuses/${b.id}/reject`, { reason })} onDone={reload} />
          </div> },
        ]} />
    </Modal>
  );
}
