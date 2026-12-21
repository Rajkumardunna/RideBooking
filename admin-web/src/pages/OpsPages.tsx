import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { SUPER } from '../nav';
import { DataTable, PageHeader, SelectField, StatTile, StatusBadge, Tabs, TextField, dateTime, display, money, useAsync } from '../ui/components';
import { ApiTable, FormButton } from '../ui/resource';
import { BusAnalytics, BusFeeReport, OperatorSettlements } from './BusPages';
import { DashboardPage } from './DashboardPage';

interface DriverSettlement { id: number; driverUserId: number; cycle: string; periodEnd: string; amount: number; entryCount: number; status: string; reference?: string; failureReason?: string; processedAt?: string; createdAt: string }

export function SettlementsPage() {
  const [tab, setTab] = useState<'drivers' | 'operators' | 'fees'>('drivers');
  const isSuper = useCan(SUPER);
  return (
    <>
      <PageHeader title="Settlements" subtitle="Money owed to drivers and bus operators. Bank transfers are made outside the app (no payout provider is connected – automatic payout is BLOCKED)." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'drivers', label: 'Driver settlements' }, { id: 'operators', label: 'Bus operator settlements' },
        ...(isSuper ? [{ id: 'fees' as const, label: 'Bus convenience fee & GST' }] : [])]} />
      {tab === 'drivers' ? <DriverSettlements /> : tab === 'fees' && isSuper ? <BusFeeReport /> : <OperatorSettlements />}
    </>
  );
}

function DriverSettlements() {
  const { api } = useAuth();
  const isSuper = useCan(SUPER);
  const [status, setStatus] = useState('');
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={['', 'PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'].map((s) => ({ value: s, label: s || 'Any' }))} />
        {isSuper && <FormButton label="Run settlement now" small title="Create driver settlements"
          fields={[{ name: 'cycle', label: 'Cycle', type: 'select', required: true, options: ['DAILY', 'WEEKLY', 'MONTHLY'].map((c) => ({ value: c, label: c })) }]}
          submitLabel="Run" onSubmit={(p) => api.post('/api/admin/settlements/run', p)} onDone={() => setTick(tick + 1)} />}
      </div>
      <ApiTable<DriverSettlement> refreshKey={tick} path={(page) => '/api/admin/settlements' + query({ status, page })} caption="Driver settlements" emptyText="No settlements"
        columns={[
          { key: 'driver', header: 'Driver', render: (s) => <span className="mono">#{s.driverUserId}</span> },
          { key: 'cycle', header: 'Cycle', render: (s) => `${s.cycle} to ${dateTime(s.periodEnd)}` },
          { key: 'amount', header: 'Amount', render: (s) => <b>{money(s.amount)}</b> },
          { key: 'entries', header: 'Entries', render: (s) => s.entryCount },
          { key: 'status', header: 'Status', render: (s) => <><StatusBadge value={s.status} /><div className="small muted">{s.reference ?? s.failureReason ?? ''}</div></> },
          { key: 'act', header: '', render: (s) => isSuper && ['PENDING', 'PROCESSING'].includes(s.status) && <FormButton label="Update" small title="Settlement status"
            fields={[{ name: 'status', label: 'Status', type: 'select', required: true, options: ['PROCESSING', 'COMPLETED', 'FAILED'].map((x) => ({ value: x, label: x })) },
              { name: 'referenceOrReason', label: 'Bank reference (completed) or reason (failed)', type: 'textarea' }]}
            onSubmit={(p) => { if (p.status !== 'PROCESSING' && !p.referenceOrReason) throw new Error('Give the bank reference or the failure reason'); return api.post(`/api/admin/settlements/${s.id}/status`, p); }}
            onDone={() => setTick(tick + 1)} /> },
        ]} />
    </div>
  );
}

export function ReportsPage() {
  const [tab, setTab] = useState<'bus' | 'local' | 'friendly' | 'summary'>('bus');
  return (
    <>
      <PageHeader title="Reports" subtitle="Business numbers by period. LocalRide and FriendlyRide reports can be downloaded as CSV (opens in Excel)." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'bus', label: 'Bus operators' }, { id: 'local', label: 'LocalRide' }, { id: 'friendly', label: 'FriendlyRide' }, { id: 'summary', label: 'Platform summary' }]} />
      {tab === 'bus' ? <BusAnalytics /> : tab === 'local' ? <RideReport kind="localride" /> : tab === 'friendly' ? <RideReport kind="friendlyride" /> : <DashboardPage />}
    </>
  );
}

type ReportRow = Record<string, string | number>;

/** LocalRide / FriendlyRide daily report (GET /api/admin/reports/{kind}); City Admin gets only assigned cities (server rule). */
function RideReport({ kind }: { kind: 'localride' | 'friendlyride' }) {
  const { api } = useAuth();
  const ist = (d: Date) => d.toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const [from, setFrom] = useState(ist(new Date(Date.now() - 29 * 86400000)));
  const [to, setTo] = useState(ist(new Date()));
  const [dlError, setDlError] = useState('');
  const path = `/api/admin/reports/${kind}`;
  const { data, error, loading, reload } = useAsync(() => api.get<ReportRow[]>(path + query({ from, to })), [kind, from, to]);
  const sum = (k: string) => (data ?? []).reduce((s, r) => s + Number(r[k] ?? 0), 0);
  const download = async () => {
    setDlError('');
    try {
      const blob = await api.blob(path + query({ from, to, format: 'csv' }));
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `${kind}-report-${from}-to-${to}.csv`;
      a.click();
      URL.revokeObjectURL(url);
    } catch (e) { setDlError(e instanceof Error ? e.message : 'Download failed'); }
  };
  const columns = kind === 'localride'
    ? [{ key: 'day', header: 'Day' }, { key: 'vehicleType', header: 'Type' }, { key: 'requested', header: 'Requested' }, { key: 'completed', header: 'Completed' },
      { key: 'cancelled', header: 'Cancelled' }, { key: 'noDriver', header: 'No driver' },
      { key: 'revenue', header: 'Revenue', render: (r: ReportRow) => money(r.revenue) }, { key: 'cancellationFees', header: 'Cancellation fees', render: (r: ReportRow) => money(r.cancellationFees) }]
    : [{ key: 'day', header: 'Day' }, { key: 'trips', header: 'Trips' }, { key: 'completed', header: 'Completed' }, { key: 'cancelled', header: 'Cancelled' },
      { key: 'seatsOffered', header: 'Seats offered' }, { key: 'seatsBooked', header: 'Seats booked' }];
  return (
    <>
      <div className="card card-pad filters" style={{ marginBottom: 16 }}>
        <TextField label="From" type="date" value={from} onChange={setFrom} />
        <TextField label="To" type="date" value={to} onChange={setTo} />
        <button className="btn" onClick={download}>Download CSV</button>
        {dlError && <span className="small" role="alert">{dlError}</span>}
      </div>
      {data && data.length > 0 && (
        <div className="grid grid-4" style={{ marginBottom: 16 }}>
          {kind === 'localride' ? <>
            <StatTile label="Rides requested" value={sum('requested')} />
            <StatTile label="Completed" value={sum('completed')} />
            <StatTile label="Revenue" value={money(sum('revenue'))} />
            <StatTile label="Cancelled" value={sum('cancelled')} hint={'Fees ' + money(sum('cancellationFees'))} />
          </> : <>
            <StatTile label="Trips" value={sum('trips')} />
            <StatTile label="Completed" value={sum('completed')} />
            <StatTile label="Seats booked" value={sum('seatsBooked')} hint={'of ' + sum('seatsOffered') + ' offered'} />
            <StatTile label="Platform fee" value="Free at launch" />
          </>}
        </div>
      )}
      <div className="card">
        <DataTable<ReportRow> rows={data} loading={loading} error={error} onRetry={reload} caption={kind + ' report'} emptyText="No rides in these dates"
          rowKey={(r, i) => String(r.day) + String(r.vehicleType ?? '') + i}
          columns={columns.map((c) => ({ ...c, render: c.render ?? ((r: ReportRow) => display(r[c.key])) }))} />
      </div>
    </>
  );
}

interface AdminRouteView {
  route: { id: number; operatorId: number; fromCityId: number; toCityId: number; distanceKm: number; durationMinutes: number; active: boolean };
  operatorName?: string;
  stops: { id: number; name: string; stopType: string }[];
}

/** All operators' routes (GET /api/admin/bus/routes). City Admin gets only routes touching assigned cities (server rule). */
function AllRoutes() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<AdminRouteView[]>('/api/admin/bus/routes'), []);
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities').catch(() => [] as { id: number; name: string }[]), []);
  const city = (id: number) => cities?.find((c) => c.id === id)?.name ?? `#${id}`;
  return (
    <div className="card" style={{ marginBottom: 16 }}>
      <div className="card-head"><h2>All operator routes</h2></div>
      <DataTable rows={data} loading={loading} error={error} onRetry={reload} caption="All operator routes" emptyText="No routes yet" rowKey={(r) => r.route.id}
        columns={[
          { key: 'id', header: 'Route', render: (r) => <span className="mono">#{r.route.id}</span> },
          { key: 'op', header: 'Operator', render: (r) => r.operatorName ?? `#${r.route.operatorId}` },
          { key: 'way', header: 'From → To', render: (r) => `${city(r.route.fromCityId)} → ${city(r.route.toCityId)}` },
          { key: 'dist', header: 'Distance / time', render: (r) => `${r.route.distanceKm} km · ${Math.floor(r.route.durationMinutes / 60)}h ${r.route.durationMinutes % 60}m` },
          { key: 'stops', header: 'Stops', render: (r) => r.stops.map((s) => s.name).join(', ') || '—' },
          { key: 'active', header: 'Status', render: (r) => <StatusBadge value={r.route.active ? 'ACTIVE' : 'INACTIVE'} /> },
        ]} />
    </div>
  );
}

export function RoutesPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<Record<string, unknown>[]>('/api/public/bus/popular-routes'), []);
  const keys = data && data.length ? Object.keys(data[0]).filter((k) => typeof data[0][k] !== 'object').slice(0, 6) : [];
  return (
    <>
      <PageHeader title="Routes" subtitle="Bus routes and stops are created by operators (Operator dashboard). Admin controls cities and service areas." />
      <AllRoutes />
      <div className="card">
        <div className="card-head"><h2>Popular routes (public)</h2></div>
        <DataTable rows={data} loading={loading} error={error} onRetry={reload} caption="Popular routes" emptyText="No routes yet" rowKey={(r) => JSON.stringify(r)}
          columns={keys.map((k) => ({ key: k, header: k.replace(/([A-Z])/g, ' $1'), render: (r: Record<string, unknown>) => display(r[k]) }))} />
      </div>
    </>
  );
}
