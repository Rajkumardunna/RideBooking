import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { CITY, SUPER, SUPPORT } from '../nav';
import { BarChart, BoolBadge, DataTable, ErrorState, KeyValues, LoadingState, Modal, PageHeader, SelectField, StatTile, StatusBadge, Tabs, TextField, dateOnly, dateTime, errorText, money, useAsync, useToast } from '../ui/components';
import { CancellationRule, PricingRule, TiersEditor, TiersTable, ruleFields, rulePayload } from '../ui/policy';
import { ActionButton, ApiTable, FormButton, FormField, toValues } from '../ui/resource';

// ---------- shared types ----------
export interface BusOperator {
  id: number; name: string; legalName?: string; contactPhone: string; email?: string; gstNumber?: string; status: string; statusReason?: string;
  supportsTransfer: boolean; ratingAvg: number; ratingCount: number; ownerUserId: number; createdAt: string; approvedAt?: string;
  /** City the operator is based in; a City Admin of this city may approve or reject it. */
  baseCityId?: number | null;
  /** Own commission % on RideBooking ticket sales; null = system rate (bus.commission.percent). */
  commissionPercent?: number | null;
  /** true = the operator charges its own GST; RideBooking adds no ticket GST on its buses. */
  chargesOwnGst?: boolean;
}
interface PassengerView { id: number; seatNumber: string; name: string; age: number; gender: string; fare: number; status: string; ticketNo: string; boardedAt?: string; refundAmount?: number; listedForResale: boolean }
export interface BookingView {
  id: number; bookingRef: string; status: string; source?: string; passengers: PassengerView[]; baseAmount: number; offerCode?: string; offerDiscount?: number;
  totalAmount: number; refundedAmount: number; createdAt: string; paymentStatus?: string;
  birthdayDiscount?: number; birthdayLabel?: string; convenienceFee?: number; feeGstAmount?: number; feeLabel?: string; gstLabel?: string; taxLines?: { label: string; amount: number }[];
  trip: { tripId: number; fromCity: string; toCity: string; departureAt: string; operatorName: string; busNumber: string; tripStatus: string; boardingPoint?: string; droppingPoint?: string };
}
interface RoutePerf { routeId: number; from: string; to: string; trips: number; ticketsSold: number; revenue: number }
interface Analytics { operatorId: number; operatorName: string; bookings: number; revenue: number; cancelledTickets: number; refunds: number; netRevenue: number; ratingAvg: number; ratingCount: number; occupancyPercent: number; onTimePercent: number; departedTrips: number; routes: RoutePerf[] }
interface OperatorSettlement { id: number; operatorId: number; periodStart: string; periodEnd: string; grossAmount: number; commissionAmount: number; refundAmount: number; netAmount: number; status: string; note?: string; processedAt?: string;
  commissionPercent?: number; outsideSeats?: number; outsideSeatFee?: number; apiFee?: number; birthdayTopup?: number; launchFreeAmount?: number; busFee?: number; busFeeDays?: number }

export function useOperators() {
  const { api } = useAuth();
  return useAsync(() => api.get<BusOperator[]>('/api/admin/bus/operators'), []);
}

// ---------- Bus operators (+ corporate accounts) ----------

export function OperatorsPage() {
  const [tab, setTab] = useState<'ops' | 'corp'>('ops');
  const seesCorporate = useCan(SUPER, SUPPORT);
  return (
    <>
      <PageHeader title="Bus Operators" subtitle="Approve or reject new operators. City Admin sees the operators based in their cities. Only Super Admin suspends or reinstates; a suspended operator takes no new bookings and confirmed trips are not cancelled silently." />
      {seesCorporate && <Tabs value={tab} onChange={setTab} tabs={[{ id: 'ops', label: 'Operators' }, { id: 'corp', label: 'Corporate accounts' }]} />}
      {tab === 'ops' || !seesCorporate ? <OperatorList /> : <Corporate />}
    </>
  );
}

function OperatorList() {
  const { api } = useAuth();
  // Approve / reject: Super Admin and City Admin (backend limits City Admin to its own cities). Suspend / reinstate: Super Admin.
  // City Admin approval can be switched off by Super Admin (System Configuration > BUS > bus.operator_approval.city_admin).
  const isCity = useCan(CITY);
  const isSuper = useCan(SUPER);
  const { data: policy } = useAsync(() => api.get<{ cityAdminCanApprove: boolean }>('/api/admin/bus/operators/approval-policy').catch(() => ({ cityAdminCanApprove: false })), []);
  const canApprove = isSuper || (isCity && !!policy?.cityAdminCanApprove);
  const [status, setStatus] = useState('');
  const { data, error, loading, reload } = useAsync(() => api.get<BusOperator[]>('/api/admin/bus/operators' + query({ status })), [status]);
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities').catch(() => [] as { id: number; name: string }[]), []);
  const cityName = (id?: number | null) => (id ? cities?.find((c) => c.id === id)?.name ?? '#' + id : null);
  const cityFields: FormField[] = [{ name: 'cityId', label: 'Base city', type: 'select', searchable: true, required: true, options: (cities ?? []).map((c) => ({ value: String(c.id), label: c.name })) }];
  const [staffOf, setStaffOf] = useState<BusOperator | null>(null);
  const action = (o: BusOperator, label: string, st: string, danger?: boolean, desc?: string) => (
    <ActionButton key={st} label={label} danger={danger} title={`${label}: ${o.name}`} description={desc}
      run={(reason) => api.post(`/api/admin/bus/operators/${o.id}/status`, { status: st, reason })} onDone={reload} />
  );
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'PENDING', 'APPROVED', 'REJECTED', 'SUSPENDED'].map((s) => ({ value: s, label: s || 'Any' }))} />
      </div>
      {isCity && !isSuper && policy && !policy.cityAdminCanApprove &&
        <div className="alert alert-info" role="status">Operator approval by City Admin is turned off. Super Admin approves new operators.</div>}
      <DataTable<BusOperator> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(o) => o.id} caption="Operators" emptyText="No operators"
        columns={[
          { key: 'name', header: 'Operator', render: (o) => <><b>{o.name}</b><div className="small muted">{o.legalName}</div></> },
          { key: 'contact', header: 'Contact', render: (o) => <><span className="mono">{o.contactPhone}</span><div className="small muted">{o.email}</div></> },
          { key: 'city', header: 'Base city', render: (o) => cityName(o.baseCityId) ?? <span className="small muted">Not set</span> },
          { key: 'gst', header: 'GST', render: (o) => <><span className="mono small">{o.gstNumber ?? '—'}</span>{o.chargesOwnGst && <div className="small muted">Charges its own GST</div>}</> },
          { key: 'status', header: 'Status', render: (o) => <><StatusBadge value={o.status} />{o.statusReason && <div className="small muted">{o.statusReason}</div>}</> },
          { key: 'commission', header: 'Commission', render: (o) => o.commissionPercent != null ? <b>{Number(o.commissionPercent)}% (own)</b> : <span className="small muted">System rate</span> },
          { key: 'resale', header: 'Resale', render: (o) => <BoolBadge value={o.supportsTransfer} yes="Allowed" no="No" /> },
          { key: 'rating', header: 'Rating', render: (o) => (o.ratingCount ? `${Number(o.ratingAvg ?? 0).toFixed(1)} (${o.ratingCount})` : 'New') },
          { key: 'created', header: 'Registered', render: (o) => dateTime(o.createdAt) },
          { key: 'act', header: '', render: (o) => <div className="row" style={{ gap: 4, flexWrap: 'wrap' }}>
            <button className="btn btn-sm" onClick={() => setStaffOf(o)}>Staff</button>
            {canApprove && o.status === 'PENDING' && [action(o, 'Approve', 'APPROVED'), action(o, 'Reject', 'REJECTED', true)]}
            {canApprove && o.status === 'REJECTED' && action(o, 'Approve', 'APPROVED')}
            {isSuper && o.status === 'APPROVED' && action(o, 'Suspend', 'SUSPENDED', true, 'No new bookings or trips. Existing confirmed tickets stay valid.')}
            {isSuper && o.status === 'SUSPENDED' && action(o, 'Reinstate', 'APPROVED')}
            {isSuper && <FormButton label={o.baseCityId ? 'Change city' : 'Set city'} small title={'Base city of ' + o.name} fields={cityFields} reason
              initial={o.baseCityId ? { cityId: String(o.baseCityId) } : {}}
              onSubmit={(p, reason) => api.put(`/api/admin/bus/operators/${o.id}/city`, { cityId: Number(p.cityId), reason })} onDone={reload} />}
            {isSuper && <FormButton label="Commission" small title={'Commission of ' + o.name} reason
              fields={[{ name: 'percent', label: 'Commission % on RideBooking sales (empty = system rate)', type: 'number', min: 0, max: 50, step: '0.01' }]}
              initial={o.commissionPercent != null ? { percent: String(o.commissionPercent) } : {}}
              onSubmit={(p, reason) => api.put(`/api/admin/bus/operators/${o.id}/commission`, { percent: p.percent === '' || p.percent == null ? null : Number(p.percent), reason })} onDone={reload} />}
            {isSuper && <FormButton label="GST" small title={'Ticket GST of ' + o.name} reason
              fields={[{ name: 'own', label: 'Who charges GST on the ticket fare?', type: 'select', required: true,
                options: [{ value: 'false', label: 'RideBooking adds ticket GST (when it is ON in settings)' }, { value: 'true', label: 'The operator charges its own GST (e.g. a company)' }],
                hint: 'Ask your CA. "Operator charges its own GST" = no ticket GST line on this operator\'s buses. New bookings only.' }]}
              initial={{ own: String(!!o.chargesOwnGst) }}
              onSubmit={(p, reason) => api.put(`/api/admin/bus/operators/${o.id}/own-gst`, { chargesOwnGst: String(p.own) === 'true', reason })} onDone={reload} />}
          </div> },
        ]} />
      {staffOf && <OperatorStaff op={staffOf} onClose={() => setStaffOf(null)} />}
    </div>
  );
}

function OperatorStaff({ op, onClose }: { op: BusOperator; onClose: () => void }) {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<{ id: number; name: string; phone: string; staffRole: string; active: boolean }[]>(`/api/admin/bus/operators/${op.id}/staff`), [op.id]);
  return (
    <Modal title={'Staff of ' + op.name} onClose={onClose}>
      <DataTable rows={data} loading={loading} error={error} onRetry={reload} rowKey={(s) => s.id} caption="Staff"
        columns={[{ key: 'name', header: 'Name' }, { key: 'phone', header: 'Mobile' }, { key: 'staffRole', header: 'Role' }, { key: 'active', header: 'Active', render: (s) => <BoolBadge value={s.active} /> }]} />
    </Modal>
  );
}

interface Corp { id: number; name: string; gstNumber?: string; billingEmail?: string; discountPercent: number; active: boolean }
const corpFields: FormField[] = [
  { name: 'name', label: 'Company name', required: true },
  { name: 'gstNumber', label: 'GST number', pattern: /^[0-9A-Z]{15}$/, patternMessage: '15 letters/digits' },
  { name: 'billingEmail', label: 'Billing email', pattern: /^[^@\s]+@[^@\s]+\.[^@\s]+$/, patternMessage: 'Enter a valid email' },
  { name: 'discountPercent', label: 'Discount %', type: 'number', required: true, min: 0, max: 50, step: '0.5' },
  { name: 'active', label: 'Active', type: 'checkbox' },
];

function Corporate() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const { data, error, loading, reload } = useAsync(() => api.get<Corp[]>('/api/admin/bus/corporate'), []);
  return (
    <div className="card">
      <div className="card-head"><h2>Corporate accounts</h2>
        {isSuper && <FormButton label="Add company" small primary title="Add corporate account" fields={corpFields} reason initial={{ active: true, discountPercent: '0' }}
          onSubmit={(p, reason) => api.post('/api/admin/bus/corporate', { ...p, reason })} onDone={reload} />}
      </div>
      <DataTable<Corp> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(c) => c.id} caption="Corporate accounts" emptyText="No corporate accounts"
        columns={[
          { key: 'name', header: 'Company', render: (c) => <b>{c.name}</b> }, { key: 'gstNumber', header: 'GST' }, { key: 'billingEmail', header: 'Billing email' },
          { key: 'disc', header: 'Discount', render: (c) => c.discountPercent + '%' }, { key: 'active', header: 'Active', render: (c) => <BoolBadge value={c.active} /> },
          { key: 'act', header: '', render: (c) => isSuper && <div className="row" style={{ gap: 4 }}>
            <FormButton label="Edit" small title={'Edit ' + c.name} fields={corpFields} reason initial={toValues(c as unknown as Record<string, unknown>, corpFields)}
              onSubmit={(p, reason) => api.put(`/api/admin/bus/corporate/${c.id}`, { ...p, reason })} onDone={reload} />
            <FormButton label="Add member" small title={'Add member to ' + c.name}
              fields={[{ name: 'phone', label: 'Mobile number', required: true, pattern: /^[6-9][0-9]{9}$/, patternMessage: '10-digit mobile' },
                { name: 'role', label: 'Role', type: 'select', required: true, options: [{ value: 'MEMBER', label: 'Member' }, { value: 'ADMIN', label: 'Company admin' }] }]}
              onSubmit={(p) => api.post(`/api/admin/bus/corporate/${c.id}/members`, p)} onDone={reload} />
          </div> },
        ]} />
    </div>
  );
}

// ---------- Offers ----------
interface Offer {
  id: number; code: string; title: string; description?: string; offerType: string; discountType: string; discountValue: number; maxDiscount?: number; minAmount: number;
  minPassengers: number; routeId?: number; operatorId?: number; validFrom: string; validTo: string; usageLimitTotal?: number; usageLimitPerUser: number; usedCount: number; cashback: boolean; active: boolean;
}

/** PERCENT must be 1–100; FLAT must be > 0; dates in order. */
export function checkOffer(p: Record<string, unknown>): string | null {
  const v = Number(p.discountValue);
  if (p.discountType === 'PERCENT' && (!(v > 0) || v > 100)) return 'Percent discount must be 1–100';
  if (p.discountType === 'FLAT' && !(v > 0)) return 'Flat discount must be more than zero';
  if (p.validFrom && p.validTo && Date.parse(String(p.validTo)) <= Date.parse(String(p.validFrom))) return 'End must be after start';
  return null;
}

export function OffersPage() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const ops = useOperators();
  const { data, error, loading, reload } = useAsync(() => api.get<Offer[]>('/api/admin/bus/offers'), []);
  const fields: FormField[] = [
    { name: 'code', label: 'Code', required: true, pattern: /^[A-Z0-9]{3,20}$/, patternMessage: '3–20 capital letters / digits' },
    { name: 'title', label: 'Title', required: true },
    { name: 'description', label: 'Description', type: 'textarea' },
    { name: 'offerType', label: 'Offer type', type: 'select', required: true, options: ['FIRST_BOOKING', 'FESTIVAL', 'ROUTE', 'OPERATOR', 'FAMILY', 'GROUP', 'PROMO'].map((t) => ({ value: t, label: t.replace('_', ' ') })) },
    { name: 'discountType', label: 'Discount type', type: 'select', required: true, options: [{ value: 'PERCENT', label: 'Percent' }, { value: 'FLAT', label: 'Flat ₹' }] },
    { name: 'discountValue', label: 'Discount value', type: 'number', required: true, min: 0.01, step: '0.01' },
    { name: 'maxDiscount', label: 'Max discount (₹)', type: 'number', min: 0, step: '0.01' },
    { name: 'minAmount', label: 'Min booking amount (₹)', type: 'number', min: 0, step: '0.01' },
    { name: 'minPassengers', label: 'Min passengers', type: 'number', min: 1, max: 10 },
    { name: 'operatorId', label: 'Only this operator', type: 'select', options: (ops.data ?? []).map((o) => ({ value: String(o.id), label: o.name })) },
    { name: 'validFrom', label: 'Valid from', type: 'datetime', required: true },
    { name: 'validTo', label: 'Valid to', type: 'datetime', required: true },
    { name: 'usageLimitTotal', label: 'Total uses (empty = no limit)', type: 'number', min: 1 },
    { name: 'usageLimitPerUser', label: 'Uses per customer', type: 'number', min: 1, max: 100 },
    { name: 'cashback', label: 'Give as cashback points (not instant discount)', type: 'checkbox' },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
  const payload = (p: Record<string, unknown>, reason: string) => {
    const err = checkOffer(p);
    if (err) throw new Error(err);
    return { ...p, code: String(p.code).toUpperCase(), operatorId: p.operatorId == null ? null : Number(p.operatorId), reason };
  };
  return (
    <>
      <PageHeader title="Offers" subtitle="Promo codes for bus tickets. Offer limits are checked on the server at booking time."
        actions={isSuper && <FormButton label="Add offer" primary title="Add offer" fields={fields} reason initial={{ active: true, discountType: 'PERCENT', usageLimitPerUser: '1', minPassengers: '1' }}
          onSubmit={(p, r) => api.post('/api/admin/bus/offers', payload(p, r))} onDone={reload} />} />
      <div className="card">
        <DataTable<Offer> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(o) => o.id} caption="Offers" emptyText="No offers"
          columns={[
            { key: 'code', header: 'Code', render: (o) => <><b className="mono">{o.code}</b><div className="small muted">{o.title}</div></> },
            { key: 'type', header: 'Type', render: (o) => o.offerType.replace('_', ' ') + (o.cashback ? ' · cashback' : '') },
            { key: 'disc', header: 'Discount', render: (o) => (o.discountType === 'PERCENT' ? o.discountValue + '%' : money(o.discountValue)) + (o.maxDiscount ? ` (max ${money(o.maxDiscount)})` : '') },
            { key: 'valid', header: 'Valid', render: (o) => `${dateTime(o.validFrom)} – ${dateTime(o.validTo)}` },
            { key: 'used', header: 'Used', render: (o) => `${o.usedCount}${o.usageLimitTotal ? ' / ' + o.usageLimitTotal : ''}` },
            { key: 'active', header: 'Active', render: (o) => <BoolBadge value={o.active} /> },
            { key: 'act', header: '', render: (o) => isSuper && <FormButton label="Edit" small title={'Edit ' + o.code} fields={fields} reason
              initial={toValues(o as unknown as Record<string, unknown>, fields)} onSubmit={(p, r) => api.put(`/api/admin/bus/offers/${o.id}`, payload(p, r))} onDone={reload} /> },
          ]} />
      </div>
    </>
  );
}

// ---------- Insurance (BLOCKED) ----------
interface Insurer { id: number; name: string; licenceNumber?: string; apiConfigured: boolean; active: boolean; createdAt: string }

export function InsurancePage() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const { data, error, loading, reload } = useAsync(() => api.get<Insurer[]>('/api/admin/bus/insurance-partners'), []);
  return (
    <>
      <PageHeader title="Travel Insurance" subtitle="Insurance partners for bus tickets."
        actions={isSuper && <FormButton label="Add partner (inactive)" title="Add insurance partner" reason
          fields={[{ name: 'name', label: 'Partner name', required: true }, { name: 'licenceNumber', label: 'IRDAI licence number' }]}
          onSubmit={(p, reason) => api.post('/api/admin/bus/insurance-partners', { ...p, active: false, reason })} onDone={reload} />} />
      <div className="alert alert-bad" role="status" style={{ marginBottom: 16 }}>
        <b>BLOCKED – insurance is not sold.</b> There is no authorised insurance partner and no partner policy API is integrated.
        A partner cannot be activated until its API is integrated and tested. Customers are told that insurance is not available.
      </div>
      <div className="card">
        <DataTable<Insurer> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(i) => i.id} caption="Insurance partners" emptyText="No partners configured"
          columns={[
            { key: 'name', header: 'Partner', render: (i) => <b>{i.name}</b> }, { key: 'licenceNumber', header: 'Licence' },
            { key: 'api', header: 'Policy API', render: (i) => <BoolBadge value={i.apiConfigured} yes="Integrated" no="Not integrated" /> },
            { key: 'active', header: 'Selling', render: (i) => <BoolBadge value={i.active} yes="Active" no="Blocked" /> },
            { key: 'created', header: 'Added', render: (i) => dateTime(i.createdAt) },
          ]} />
      </div>
    </>
  );
}

// ---------- Bus pricing + cancellation (used on Pricing page) ----------

export function BusPricingRules() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const ops = useOperators();
  const { data, error, loading, reload } = useAsync(() => api.get<PricingRule[]>('/api/admin/bus/pricing-rules'), []);
  const fields = ruleFields([]).filter((f) => f.name !== 'routeId');
  const opName = (id?: number) => (id ? ops.data?.find((o) => o.id === id)?.name ?? '#' + id : 'Platform (all operators)');
  return (
    <div className="card">
      <div className="card-head"><h2>Bus price rules</h2>
        {isSuper && <FormButton label="Add platform rule" small primary title="Add platform price rule" fields={fields} initial={{ active: true, ruleType: 'FESTIVAL', multiplier: '1.10' }}
          onSubmit={(p) => api.post('/api/admin/bus/pricing-rules', rulePayload(p))} onDone={reload} />}
      </div>
      <div className="card-pad"><p className="small muted" style={{ margin: 0 }}>Minimum and maximum multipliers are System Configuration settings (bus.pricing.*). Operators' own rules are listed too.</p></div>
      <DataTable<PricingRule> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(r) => r.id} caption="Bus price rules" emptyText="No rules"
        columns={[
          { key: 'name', header: 'Rule', render: (r) => <><b>{r.name}</b><div className="small muted">{r.ruleType.replace('_', ' ')}</div></> },
          { key: 'owner', header: 'Owner', render: (r) => opName(r.operatorId) },
          { key: 'mult', header: 'Multiplier', render: (r) => '×' + Number(r.multiplier).toFixed(2) },
          { key: 'when', header: 'When', render: (r) => (r.startDate ? `${dateOnly(r.startDate)} – ${dateOnly(r.endDate)}` : r.minDaysBefore ? `≥ ${r.minDaysBefore} days` : r.maxHoursBefore ? `≤ ${r.maxHoursBefore} h` : '—') },
          { key: 'active', header: 'Active', render: (r) => <BoolBadge value={r.active} /> },
          { key: 'act', header: '', render: (r) => isSuper && <FormButton label="Edit" small title={'Edit ' + r.name} fields={fields}
            initial={toValues(r as unknown as Record<string, unknown>, fields)} onSubmit={(p) => api.put(`/api/admin/bus/pricing-rules/${r.id}`, { ...rulePayload(p), routeId: r.routeId ?? null })} onDone={reload} /> },
        ]} />
    </div>
  );
}

export function BusCancellationPolicy() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const [edit, setEdit] = useState(false);
  const { data, error, loading, reload } = useAsync(() => api.get<CancellationRule[]>('/api/admin/bus/cancellation-policy'), []);
  return (
    <div className="card">
      <div className="card-head"><h2>Platform cancellation tiers (bus)</h2>
        {isSuper && <button className="btn btn-sm btn-primary" onClick={() => setEdit(true)}>Change tiers</button>}
      </div>
      <div className="card-pad"><p className="small muted" style={{ margin: 0 }}>Used when an operator has no own tiers. Operator trip cancellation always refunds 100%.</p></div>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <LoadingState /> : <TiersTable tiers={data} />}
      {edit && <TiersEditor initial={data ?? []} onClose={() => setEdit(false)} onSave={async (tiers, reason) => { await api.put('/api/admin/bus/cancellation-policy', { tiers, reason }); reload(); }} />}
    </div>
  );
}

// ---------- Bus bookings (used on Bookings page) ----------

/** Override refund must be a whole number 0–100 and at least one passenger chosen. */
export function checkOverride(percent: string, chosen: number): string | null {
  const n = Number(percent);
  if (percent.trim() === '' || !Number.isInteger(n) || n < 0 || n > 100) return 'Refund % must be a whole number from 0 to 100';
  if (chosen === 0) return 'Choose at least one passenger';
  return null;
}

export function BusBookings() {
  const ops = useOperators();
  const [status, setStatus] = useState('');
  const [ref, setRef] = useState('');
  const [operatorId, setOperatorId] = useState('');
  const [open, setOpen] = useState<BookingView | null>(null);
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'PENDING_PAYMENT', 'CONFIRMED', 'PARTIALLY_CANCELLED', 'CANCELLED', 'EXPIRED', 'FAILED'].map((s) => ({ value: s, label: s ? s.replace(/_/g, ' ') : 'Any' }))} />
        <SelectField label="Operator" value={operatorId} onChange={setOperatorId} options={[{ value: '', label: 'All' }, ...(ops.data ?? []).map((o) => ({ value: String(o.id), label: o.name }))]} />
        <TextField label="Reference" value={ref} onChange={(v) => setRef(v.trim().toUpperCase())} />
      </div>
      <ApiTable<BookingView> refreshKey={tick} path={(page) => '/api/admin/bus/bookings' + query({ status, ref, operatorId, page })} caption="Bus bookings" emptyText="No bookings"
        columns={[
          { key: 'ref', header: 'Reference', render: (b) => <span className="mono">{b.bookingRef}</span> },
          { key: 'trip', header: 'Trip', render: (b) => <>{b.trip?.fromCity} → {b.trip?.toCity}<div className="small muted">{dateTime(b.trip?.departureAt)} · {b.trip?.operatorName}</div></> },
          { key: 'seats', header: 'Seats', render: (b) => (b.passengers ?? []).map((p) => p.seatNumber).join(', ') },
          { key: 'amount', header: 'Amount', render: (b) => <>{money(b.totalAmount)}{Number(b.refundedAmount) > 0 && <div className="small muted">refunded {money(b.refundedAmount)}</div>}</> },
          { key: 'status', header: 'Status', render: (b) => <StatusBadge value={b.status} /> },
          { key: 'created', header: 'Booked', render: (b) => dateTime(b.createdAt) },
          { key: 'act', header: '', render: (b) => <button className="btn btn-sm" onClick={() => setOpen(b)}>Open</button> },
        ]} />
      {open && <BusBookingDetail booking={open} onClose={() => setOpen(null)} onChanged={() => { setOpen(null); setTick(tick + 1); }} />}
    </div>
  );
}

function BusBookingDetail({ booking: b, onClose, onChanged }: { booking: BookingView; onClose: () => void; onChanged: () => void }) {
  const canOverride = useCan(SUPER, SUPPORT);
  const canCancelTrip = useCan(SUPER, CITY);
  const { api } = useAuth();
  const [override, setOverride] = useState(false);
  return (
    <Modal title={'Booking ' + b.bookingRef} onClose={onClose} footer={<>
      {canCancelTrip && b.trip?.tripStatus !== 'CANCELLED' && <ActionButton label="Cancel whole trip" danger small={false} title="Cancel the whole trip"
        description="Every confirmed passenger on this trip gets a 100% refund and is notified." run={(reason) => api.post(`/api/admin/bus/trips/${b.trip.tripId}/cancel`, { reason })} onDone={onChanged} />}
      {canOverride && ['CONFIRMED', 'PARTIALLY_CANCELLED'].includes(b.status) && <button className="btn btn-danger" onClick={() => setOverride(true)}>Cancel with override</button>}
      <button className="btn btn-primary" onClick={onClose}>Close</button>
    </>}>
      <div className="stack">
        <KeyValues data={{ Status: b.status, Operator: b.trip?.operatorName, Trip: `${b.trip?.fromCity} → ${b.trip?.toCity}`, Departure: dateTime(b.trip?.departureAt), 'Trip status': b.trip?.tripStatus,
          Bus: b.trip?.busNumber, Offer: b.offerCode,
          ...(Number(b.birthdayDiscount ?? 0) > 0 ? { [b.birthdayLabel || 'Birthday discount']: '− ' + money(b.birthdayDiscount) } : {}),
          ...(Number(b.convenienceFee ?? 0) > 0 ? { [b.feeLabel || 'Convenience fee']: money(b.convenienceFee) } : {}),
          ...Object.fromEntries((b.taxLines ?? (Number(b.feeGstAmount ?? 0) > 0 ? [{ label: b.gstLabel || 'GST', amount: Number(b.feeGstAmount) }] : [])).map((t) => [t.label, money(t.amount)])), Total: money(b.totalAmount), Refunded: money(b.refundedAmount), Payment: b.paymentStatus }} />
        <DataTable<PassengerView> rows={b.passengers} rowKey={(p) => p.id} caption="Passengers"
          columns={[
            { key: 'seat', header: 'Seat', render: (p) => <b>{p.seatNumber}</b> }, { key: 'name', header: 'Name', render: (p) => `${p.name} (${p.gender}, ${p.age})` },
            { key: 'fare', header: 'Fare', render: (p) => money(p.fare) }, { key: 'status', header: 'Status', render: (p) => <StatusBadge value={p.status} /> },
            { key: 'resale', header: 'Resale', render: (p) => (p.listedForResale ? 'Listed' : '—') },
            { key: 'boarded', header: 'Boarded', render: (p) => (p.boardedAt ? dateTime(p.boardedAt) : '—') },
          ]} />
      </div>
      {override && <OverrideDialog booking={b} onClose={() => setOverride(false)} onDone={onChanged} />}
    </Modal>
  );
}

function OverrideDialog({ booking, onClose, onDone }: { booking: BookingView; onClose: () => void; onDone: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const active = booking.passengers.filter((p) => p.status === 'CONFIRMED');
  const [chosen, setChosen] = useState<number[]>(active.map((p) => p.id));
  const [percent, setPercent] = useState('100');
  const [reason, setReason] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  const fare = active.filter((p) => chosen.includes(p.id)).reduce((s, p) => s + Number(p.fare), 0);
  const save = async () => {
    const e = checkOverride(percent, chosen.length) ?? (reason.trim().length < 3 ? 'Please write a reason (at least 3 characters)' : null);
    setErr(e ?? '');
    if (e) return;
    setBusy(true);
    try { await api.post(`/api/admin/bus/bookings/${booking.id}/cancel`, { passengerIds: chosen, refundPercent: Number(percent), reason: reason.trim() }); toast('Cancelled'); onDone(); }
    catch (x) { setErr(errorText(x)); } finally { setBusy(false); }
  };
  return (
    <Modal title="Admin cancellation override" onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Back</button>
      <button className="btn btn-danger" onClick={save} disabled={busy}>{busy ? 'Cancelling…' : 'Cancel and refund'}</button>
    </>}>
      <div className="stack">
        <p className="small muted" style={{ margin: 0 }}>Ignores the tier rules. The refund % and reason are saved in the audit log.</p>
        {err && <div className="alert alert-bad" role="alert">{err}</div>}
        {active.map((p) => (
          <label key={p.id} className="check"><input type="checkbox" checked={chosen.includes(p.id)} onChange={(e) => setChosen(e.target.checked ? [...chosen, p.id] : chosen.filter((x) => x !== p.id))} />
            Seat {p.seatNumber} – {p.name} ({money(p.fare)})</label>
        ))}
        <TextField label="Refund %" type="number" value={percent} onChange={setPercent} min={0} max={100} hint={'Refund ≈ ' + money((fare * (Number(percent) || 0)) / 100)} />
        <label className="field"><span>Reason (required)</span><textarea className="input" rows={3} value={reason} onChange={(e) => setReason(e.target.value)} /></label>
      </div>
    </Modal>
  );
}

// ---------- Resale listings (by trip) ----------
export function ResaleListings() {
  const { api } = useAuth();
  const [tripId, setTripId] = useState('');
  const { data, error, loading, reload } = useAsync(() => api.get<Record<string, unknown>[]>('/api/admin/bus/resale' + (/^\d+$/.test(tripId) ? '?tripId=' + tripId : '')), [tripId]);
  return (
    <div className="card">
      <div className="card-head filters"><TextField label="Trip id" value={tripId} onChange={(v) => setTripId(v.replace(/\D/g, ''))} hint="Leave empty to see the newest 200 listings across all trips." /></div>
      <div className="card-pad"><p className="small muted" style={{ margin: 0 }}>Resale price limits and fee are System Configuration settings (bus.resale.*). Seller payout by bank transfer is BLOCKED (no payout provider).</p></div>
      {(
        <DataTable rows={data ?? undefined} loading={loading} error={error} onRetry={reload} caption="Resale listings" emptyText="No resale listings" rowKey={(r) => String(r.id)}
          columns={[
            { key: 'id', header: 'Listing', render: (r) => '#' + String(r.id) },
            { key: 'trip', header: 'Trip', render: (r) => '#' + String(r.tripId ?? '—') },
            { key: 'seat', header: 'Seat', render: (r) => String(r.seatNumber ?? r.passengerId ?? '—') },
            { key: 'price', header: 'Price', render: (r) => money(r.price ?? r.askingPrice) },
            { key: 'status', header: 'Status', render: (r) => <StatusBadge value={r.status} /> },
            { key: 'created', header: 'Listed', render: (r) => dateTime(r.createdAt) },
          ]} />
      )}
    </div>
  );
}

// ---------- Settlements + analytics ----------

export function OperatorSettlements() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const ops = useOperators();
  const { data, error, loading, reload } = useAsync(() => api.get<OperatorSettlement[]>('/api/admin/bus/settlements'), []);
  const opName = (id: number) => ops.data?.find((o) => o.id === id)?.name ?? '#' + id;
  return (
    <div className="card">
      <div className="card-head"><h2>Bus operator settlements</h2>
        {isSuper && <FormButton label="Create settlement" small primary title="Create operator settlement"
          fields={[{ name: 'operatorId', label: 'Operator', type: 'select', required: true, options: (ops.data ?? []).map((o) => ({ value: String(o.id), label: o.name })) },
            { name: 'from', label: 'From', type: 'date', required: true }, { name: 'to', label: 'To (must be over)', type: 'date', required: true }]}
          onSubmit={(p) => { if (String(p.to) < String(p.from)) throw new Error('"To" must be on or after "From"'); return api.post('/api/admin/bus/settlements', { ...p, operatorId: Number(p.operatorId) }); }} onDone={reload} />}
      </div>
      <DataTable<OperatorSettlement> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(s) => s.id} caption="Operator settlements" emptyText="No settlements"
        columns={[
          { key: 'op', header: 'Operator', render: (s) => opName(s.operatorId) },
          { key: 'period', header: 'Period', render: (s) => `${dateOnly(s.periodStart)} – ${dateOnly(s.periodEnd)}` },
          { key: 'gross', header: 'Sales', render: (s) => money(s.grossAmount) },
          { key: 'ref', header: 'Refunds', render: (s) => money(s.refundAmount) },
          { key: 'bday', header: 'Birthday offers', render: (s) => (Number(s.birthdayTopup ?? 0) > 0 ? '+ ' + money(s.birthdayTopup) : '—') },
          { key: 'comm', header: 'Commission', render: (s) => <>{money(s.commissionAmount)}{s.commissionPercent != null && <div className="small muted">{Number(s.commissionPercent)}%</div>}
            {Number(s.launchFreeAmount ?? 0) > 0 && <div className="small muted">launch offer: no commission on {money(s.launchFreeAmount)}</div>}</> },
          { key: 'busfee', header: 'Monthly bus fee', render: (s) => <>{money(s.busFee ?? 0)}{Number(s.busFeeDays ?? 0) > 0 && <div className="small muted">{s.busFeeDays} bus days</div>}</> },
          { key: 'fees', header: 'Outside seats + API fee', render: (s) => <>{money(Number(s.outsideSeatFee ?? 0) + Number(s.apiFee ?? 0))}<div className="small muted">{s.outsideSeats ?? 0} seats · API {money(s.apiFee ?? 0)}</div></> },
          { key: 'earn', header: 'RideBooking earns', render: (s) => <b>{money(Number(s.commissionAmount) + Number(s.busFee ?? 0) + Number(s.outsideSeatFee ?? 0) + Number(s.apiFee ?? 0) - Number(s.birthdayTopup ?? 0))}</b> },
          { key: 'net', header: 'Pay operator', render: (s) => Number(s.netAmount) < 0 ? <b style={{ color: "var(--bad)" }}>Operator owes {money(-Number(s.netAmount))}</b> : <b>{money(s.netAmount)}</b> },
          { key: 'status', header: 'Status', render: (s) => <><StatusBadge value={s.status} />{s.note && <div className="small muted">{s.note}</div>}</> },
          { key: 'act', header: '', render: (s) => isSuper && s.status !== 'COMPLETED' && <FormButton label="Update" small title="Settlement status"
            fields={[{ name: 'status', label: 'Status', type: 'select', required: true, options: ['PROCESSING', 'COMPLETED', 'FAILED'].map((x) => ({ value: x, label: x })) },
              { name: 'note', label: 'Bank reference or failure reason', type: 'textarea', required: true }]}
            onSubmit={(p) => api.post(`/api/admin/bus/settlements/${s.id}/status`, p)} onDone={reload} /> },
        ]} />
    </div>
  );
}

export interface FeeReport { from: string; to: string; bookings: number; feeCollected: number; gstCollected: number; feeRefunded: number; gstRefunded: number; netFee: number; netGst: number;
  ticketGstCollected?: number; ticketGstRefunded?: number; netTicketGst?: number; netCgst?: number; netSgst?: number; netIgst?: number; netUnsplitGst?: number }

/** Super Admin: RideBooking's own convenience fee + GST on bus tickets. Not part of operator settlements. */
export function BusFeeReport() {
  const { api } = useAuth();
  const ist = (d: Date) => d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const [from, setFrom] = useState(ist(new Date()).slice(0, 8) + '01');
  const [to, setTo] = useState(ist(new Date()));
  const { data, error, loading, reload } = useAsync(() => api.get<FeeReport>('/api/admin/bus/fee-report' + query({ from, to })), [from, to]);
  return (
    <div className="card">
      <div className="card-head"><h2>Bus convenience fee &amp; GST</h2></div>
      <div className="card-pad">
        <p className="muted small">Convenience fee, GST on it and GST on ticket fares that customers paid (bookings paid in these dates). This money stays with RideBooking and is not in any operator settlement.
          Turn the fee or GST on/off and change amounts in <b>Settings → BUS_FEES</b>. Ask your CA how to file the GST.</p>
        <div className="filters" style={{ marginBottom: 16 }}>
          <TextField label="From" type="date" value={from} onChange={setFrom} />
          <TextField label="To" type="date" value={to} onChange={setTo} />
        </div>
        {error ? <ErrorState error={error} onRetry={reload} /> : loading || !data ? <LoadingState /> : (
          <div className="grid grid-4">
            <StatTile label="Bookings with a fee" value={Number(data.bookings).toLocaleString('en-IN')} />
            <StatTile label="Fee collected" value={money(data.feeCollected)} hint={'Refunded ' + money(data.feeRefunded) + ' · Net ' + money(data.netFee)} />
            <StatTile label="GST on the fee" value={money(data.gstCollected)} hint={'Refunded ' + money(data.gstRefunded) + ' · Net ' + money(data.netGst)} />
            <StatTile label="GST on ticket fares" value={money(data.ticketGstCollected ?? 0)} hint={'Refunded ' + money(data.ticketGstRefunded ?? 0) + ' · Net ' + money(data.netTicketGst ?? 0)} />
            <StatTile label="CGST to pay" value={money(data.netCgst ?? 0)} hint="After refunds" />
            <StatTile label="SGST to pay" value={money(data.netSgst ?? 0)} hint="After refunds" />
            <StatTile label="IGST to pay" value={money(data.netIgst ?? 0)} hint="After refunds" />
            {Number(data.netUnsplitGst ?? 0) > 0 && <StatTile label="GST not split" value={money(data.netUnsplitGst)} hint="Booked with one GST line" />}
            <StatTile label="Fee + all GST kept" value={money(Number(data.netFee) + Number(data.netGst) + Number(data.netTicketGst ?? 0))} />
          </div>
        )}
      </div>
    </div>
  );
}

export function BusAnalytics() {
  const { api } = useAuth();
  const ist = (d: Date) => d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const [from, setFrom] = useState(ist(new Date(Date.now() - 30 * 86400000)));
  const [to, setTo] = useState(ist(new Date()));
  const { data, error, loading, reload } = useAsync(() => api.get<Analytics[]>('/api/admin/bus/analytics' + query({ from, to })), [from, to]);
  const total = (k: keyof Analytics) => (data ?? []).reduce((s, a) => s + Number(a[k] ?? 0), 0);
  return (
    <>
      <div className="card card-pad filters" style={{ marginBottom: 16 }}>
        <TextField label="From" type="date" value={from} onChange={setFrom} />
        <TextField label="To" type="date" value={to} onChange={setTo} />
      </div>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading || !data ? <LoadingState /> : <>
        <div className="grid grid-4" style={{ marginBottom: 16 }}>
          <StatTile label="Bus bookings" value={total('bookings').toLocaleString('en-IN')} />
          <StatTile label="Revenue" value={money(total('revenue'))} hint={'Net ' + money(total('netRevenue'))} />
          <StatTile label="Cancelled tickets" value={total('cancelledTickets')} hint={'Refunds ' + money(total('refunds'))} />
          <StatTile label="Operators" value={data.length} />
        </div>
        <div className="card">
          <div className="card-head"><h2>Revenue by operator</h2></div>
          <div className="card-pad"><BarChart data={data.map((a) => ({ label: a.operatorName, value: Number(a.revenue) }))} format={(n) => '₹' + Math.round(n).toLocaleString('en-IN')} /></div>
          <DataTable<Analytics> rows={data} rowKey={(a) => a.operatorId} caption="Operator performance"
            columns={[
              { key: 'name', header: 'Operator', render: (a) => <b>{a.operatorName}</b> }, { key: 'bookings', header: 'Bookings' },
              { key: 'rev', header: 'Revenue', render: (a) => money(a.revenue) }, { key: 'occ', header: 'Occupancy', render: (a) => Number(a.occupancyPercent).toFixed(1) + '%' },
              { key: 'ontime', header: 'On time', render: (a) => Number(a.onTimePercent).toFixed(1) + '%' }, { key: 'rating', header: 'Rating', render: (a) => (a.ratingCount ? Number(a.ratingAvg ?? 0).toFixed(1) : 'New') },
            ]} />
        </div>
      </>}
    </>
  );
}
