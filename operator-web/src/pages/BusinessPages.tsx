import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { BarChart, BoolBadge, DataTable, ErrorState, LoadingState, PageHeader, StatTile, StatusBadge, TextField, dateOnly, dateTime, money, useAsync } from '../ui/components';
import { FormButton, FormField, RunButton } from '../ui/resource';

export interface RoutePerf { routeId: number; from: string; to: string; trips: number; ticketsSold: number; revenue: number }
export interface Analytics {
  operatorId: number; operatorName: string; from: string; to: string; bookings: number; revenue: number; cancelledTickets: number; refunds: number;
  netRevenue: number; ratingAvg: number; ratingCount: number; occupancyPercent: number; onTimePercent: number; departedTrips: number; routes: RoutePerf[];
}
export interface OperatorSettlement {
  id: number; operatorId: number; periodStart: string; periodEnd: string; grossAmount: number; commissionAmount: number; refundAmount: number;
  netAmount: number; status: string; note?: string; createdAt: string; processedAt?: string;
  commissionPercent?: number; outsideSeats?: number; outsideSeatFee?: number; apiFee?: number; birthdayTopup?: number; launchFreeAmount?: number; busFee?: number; busFeeDays?: number;
}

const ist = (d: Date) => d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });

export function AnalyticsView({ a }: { a: Analytics }) {
  return (
    <>
      <div className="grid grid-4" style={{ marginBottom: 16 }}>
        <StatTile label="Bookings" value={Number(a.bookings).toLocaleString('en-IN')} />
        <StatTile label="Revenue" value={money(a.revenue)} hint={'Net ' + money(a.netRevenue)} />
        <StatTile label="Cancelled tickets" value={a.cancelledTickets} hint={'Refunds ' + money(a.refunds)} />
        <StatTile label="Occupancy" value={Number(a.occupancyPercent).toFixed(1) + '%'} />
        <StatTile label="On time" value={Number(a.onTimePercent).toFixed(1) + '%'} hint={a.departedTrips + ' departed trips'} />
        <StatTile label="Rating" value={a.ratingCount ? Number(a.ratingAvg ?? 0).toFixed(1) : 'New'} hint={a.ratingCount ? a.ratingCount + ' ratings' : 'No ratings yet'} />
      </div>
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="card-head"><h2>Revenue by route</h2></div>
        <div className="card-pad"><BarChart data={(a.routes ?? []).map((r) => ({ label: `${r.from}→${r.to}`, value: Number(r.revenue) }))} format={(n) => '₹' + Math.round(n).toLocaleString('en-IN')} /></div>
        <DataTable<RoutePerf> rows={a.routes} rowKey={(r) => r.routeId} caption="Route performance" emptyText="No trips in this period"
          columns={[
            { key: 'route', header: 'Route', render: (r) => `${r.from} → ${r.to}` },
            { key: 'trips', header: 'Trips' }, { key: 'ticketsSold', header: 'Tickets sold' },
            { key: 'revenue', header: 'Revenue', render: (r) => money(r.revenue) },
          ]} />
      </div>
    </>
  );
}

export function AnalyticsPage() {
  const { api } = useAuth();
  const [from, setFrom] = useState(ist(new Date(Date.now() - 30 * 86400000)));
  const [to, setTo] = useState(ist(new Date()));
  const { data, error, loading, reload } = useAsync(() => api.get<Analytics>('/api/operator/analytics' + query({ from, to })), [from, to]);
  const csv = () => {
    if (!data) return;
    const lines = [['Route', 'Trips', 'Tickets sold', 'Revenue'], ...(data.routes ?? []).map((r) => [`${r.from} - ${r.to}`, r.trips, r.ticketsSold, r.revenue])];
    const blob = new Blob([lines.map((l) => l.join(',')).join('\n')], { type: 'text/csv' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `routes_${from}_${to}.csv`;
    a.click();
    URL.revokeObjectURL(a.href);
  };
  return (
    <>
      <PageHeader title="Analytics & Reports" subtitle="Bookings, revenue, cancellations, occupancy and on-time performance for your trips."
        actions={<button className="btn" onClick={csv} disabled={!data}>Download CSV</button>} />
      <div className="card card-pad filters" style={{ marginBottom: 16 }}>
        <TextField label="From" type="date" value={from} onChange={setFrom} />
        <TextField label="To" type="date" value={to} onChange={setTo} />
      </div>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading || !data ? <LoadingState /> : <AnalyticsView a={data} />}
    </>
  );
}

export function settlementColumns() {
  return [
    { key: 'period', header: 'Period', render: (s: OperatorSettlement) => `${dateOnly(s.periodStart)} – ${dateOnly(s.periodEnd)}` },
    { key: 'gross', header: 'Ticket sales', render: (s: OperatorSettlement) => money(s.grossAmount) },
    { key: 'refunds', header: 'Refunds', render: (s: OperatorSettlement) => money(s.refundAmount) },
    { key: 'birthday', header: 'Birthday offers', render: (s: OperatorSettlement) => (Number(s.birthdayTopup ?? 0) > 0 ? <>+ {money(s.birthdayTopup!)}<div className="small muted">paid by RideBooking</div></> : '—') },
    { key: 'commission', header: 'Commission', render: (s: OperatorSettlement) => <>{money(s.commissionAmount)}{s.commissionPercent != null && <div className="small muted">{Number(s.commissionPercent)}%</div>}
      {Number(s.launchFreeAmount ?? 0) > 0 && <div className="small muted">launch offer: no commission on {money(s.launchFreeAmount!)}</div>}</> },
    { key: 'busfee', header: 'Monthly bus fee', render: (s: OperatorSettlement) => <>{money(s.busFee ?? 0)}{Number(s.busFeeDays ?? 0) > 0 && <div className="small muted">{s.busFeeDays} bus days, charged per day</div>}</> },
    { key: 'fees', header: 'Outside seats / API fee', render: (s: OperatorSettlement) => <>{money(s.outsideSeatFee ?? 0)} / {money(s.apiFee ?? 0)}<div className="small muted">{s.outsideSeats ?? 0} seats sold outside</div></> },
    { key: 'net', header: 'Net payable', render: (s: OperatorSettlement) => Number(s.netAmount) < 0 ? <b>You owe {money(-Number(s.netAmount))}</b> : <b>{money(s.netAmount)}</b> },
    { key: 'status', header: 'Status', render: (s: OperatorSettlement) => <StatusBadge value={s.status} /> },
    { key: 'note', header: 'Note', render: (s: OperatorSettlement) => <span className="small">{s.note ?? '—'}{s.processedAt && <div className="muted">{dateTime(s.processedAt)}</div>}</span> },
  ];
}

/** A bus (or the whole company) in its free months of the launch offer. */
interface LaunchGrant { id: number; kind: string; name?: string; endAt: string }

export function SettlementsPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<OperatorSettlement[]>('/api/operator/settlements'), []);
  const { data: free } = useAsync(() => api.get<LaunchGrant[]>('/api/operator/launch-offer').catch(() => [] as LaunchGrant[]), []);
  const now = Date.now();
  const active = (Array.isArray(free) ? free : []).filter((g) => new Date(g.endAt).getTime() > now);
  return (
    <>
      <PageHeader title="Settlements" subtitle="RideBooking prepares a settlement for each finished period. The bank transfer is done outside the app; the status shows when it is paid." />
      {active.length > 0 && (
        <div className="alert alert-info" style={{ marginBottom: 16 }}>
          <b>Launch offer: no monthly bus fee.</b> {active.map((g) => `${g.kind === 'OPERATOR' ? 'All your buses' : g.name} until ${dateOnly(g.endAt)}`).join(' · ')}
        </div>
      )}
      <div className="card">
        <DataTable<OperatorSettlement> rows={data} loading={loading} error={error} onRetry={reload} caption="Settlements" rowKey={(s) => s.id} emptyText="No settlements yet"
          columns={settlementColumns()} />
      </div>
    </>
  );
}

interface StaffView { id: number; userId: number; name: string; phone: string; staffRole: string; active: boolean }
const staffFields: FormField[] = [
  { name: 'phone', label: 'Mobile number (must have a RideBooking account)', required: true, pattern: /^[6-9][0-9]{9}$/, patternMessage: 'Enter a 10-digit mobile number' },
  { name: 'staffRole', label: 'Staff role', type: 'select', required: true, options: [
    { value: 'MANAGER', label: 'Manager – everything except owner settings' },
    { value: 'BOOKING_STAFF', label: 'Booking staff – bookings and trips' },
    { value: 'BOARDING_STAFF', label: 'Boarding staff – scan tickets, trip status' },
  ] },
];

export function StaffPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<StaffView[]>('/api/operator/staff'), []);
  return (
    <>
      <PageHeader title="Staff" subtitle="People who work for your travels. Each person sees only what their role allows."
        actions={<FormButton label="Add staff" primary title="Add staff member" fields={staffFields} onSubmit={(p) => api.post('/api/operator/staff', p)} onDone={reload} />} />
      <div className="card">
        <DataTable<StaffView> rows={data} loading={loading} error={error} onRetry={reload} caption="Staff" rowKey={(s) => s.id}
          columns={[
            { key: 'name', header: 'Name' },
            { key: 'phone', header: 'Mobile', render: (s) => <span className="mono">{s.phone}</span> },
            { key: 'role', header: 'Role', render: (s) => s.staffRole.replace('_', ' ') },
            { key: 'active', header: 'Active', render: (s) => <BoolBadge value={s.active} /> },
            { key: 'act', header: '', render: (s) => s.staffRole !== 'OWNER' && s.active &&
              <RunButton label="Remove" danger onDone={reload}
                run={async () => { if (window.confirm(`Remove ${s.name}? They lose access to this dashboard at once.`)) await api.del(`/api/operator/staff/${s.id}`); }} /> },
          ]} />
      </div>
    </>
  );
}
