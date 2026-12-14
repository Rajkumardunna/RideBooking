import { ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { BarChart, ErrorState, LoadingState, PageHeader, StatTile, money, useAsync } from '../ui/components';

type Summary = Record<string, unknown>;

const LABELS: Record<string, string> = {
  users: 'Users', totalUsers: 'Users', bookings: 'Bus bookings', busBookings: 'Bus bookings', rides: 'Rides', localRides: 'Local rides',
  friendlyRideTrips: 'FriendlyRide trips', revenue: 'Revenue (paid)', refunds: 'Refunds', openSos: 'Open SOS', openTickets: 'Open tickets',
  pendingDriverVerifications: 'Pending driver checks', pendingOperatorApprovals: 'Pending operators',
};
const MONEY_KEYS = ['revenue', 'refunds', 'refundsAmount', 'revenueAmount', 'grossAmount', 'refundedAmount'];
LABELS.grossAmount = 'Payments received';
LABELS.refundedAmount = 'Refunded';
LABELS.successfulPayments = 'Successful payments';
LABELS.usersActive = 'Active users';
LABELS.usersTotal = 'Users';
LABELS.busBookingsTotal = 'Bus bookings';
LABELS.busBookingsConfirmed = 'Confirmed bus bookings';
LABELS.localRidesTotal = 'Local rides';
LABELS.localRidesActive = 'Rides in progress';
LABELS.refundsPending = 'Refunds pending';
LABELS.refundsCompleted = 'Refunds completed';
LABELS.openUserReports = 'Open user reports';

/** Dashboard: uses /api/admin/dashboard/summary when present; otherwise core numbers only. */
export function DashboardPage() {
  const { api, user } = useAuth();
  const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
  const { data, error, loading, reload } = useAsync(async () => {
    let summary: Summary | null = null;
    try { summary = await api.get<Summary>('/api/admin/dashboard/summary'); }
    catch (e) { if (!(e instanceof ApiError && (e.status === 404 || e.status === 405))) throw e; }
    // Account and payment totals are Super Admin / Support Admin data (server rule); City Admin does not ask for them.
    const wide = !!user?.roles.some((r) => r === 'SUPER_ADMIN' || r === 'SUPPORT_ADMIN');
    let users: Record<string, number> | null = null;
    if (wide) try { users = await api.get<Record<string, number>>('/api/admin/users/stats'); } catch { /* shown without it */ }
    let recon: { byStatus: { status: string; count: number; amount: number }[] } | null = null;
    if (wide) try { recon = await api.get('/api/admin/payments/reconciliation?date=' + today); } catch { /* shown without it */ }
    return { summary, users, recon };
  }, []);
  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (loading || !data) return <LoadingState />;
  const flat: [string, unknown][] = data.summary
    ? Object.entries(data.summary).filter(([, v]) => typeof v === 'number' || (typeof v === 'string' && !isNaN(Number(v))))
    : [];
  const rev = (data.summary?.revenue ?? null) as Record<string, unknown> | null;
  if (rev) {
    flat.push(['grossAmount', rev.grossAmount], ['refundedAmount', rev.refundedAmount], ['successfulPayments', rev.successfulPayments]);
  }
  const notAvailable = (data.summary?.notAvailable ?? []) as string[];
  return (
    <>
      <PageHeader title={'Good day, ' + (user?.fullName?.split(' ')[0] ?? '')} subtitle="Platform health at a glance (testing environment)." />
      <div className="grid grid-4" style={{ marginBottom: 16 }}>
        {flat.map(([k, v]) => <StatTile key={k} label={LABELS[k] ?? k.replace(/([A-Z])/g, ' $1')} value={MONEY_KEYS.includes(k) ? money(v) : Number(v).toLocaleString('en-IN')} />)}
        {!data.summary && data.users && <>
          <StatTile label="Users" value={data.users.total} hint={data.users.active + ' active'} />
          <StatTile label="Suspended" value={data.users.suspended} />
        </>}
      </div>
      {notAvailable.length > 0 && <div className="alert alert-info" style={{ marginBottom: 16 }}>Not counted yet (module tables missing): {notAvailable.join(', ')}</div>}
      {!data.summary && <div className="alert alert-info" style={{ marginBottom: 16 }}>Full dashboard numbers (bookings, rides, SOS) appear when the server offers /api/admin/dashboard/summary.</div>}
      {data.recon && (
        <div className="card">
          <div className="card-head"><h2>Payments today by status</h2><span className="small muted">{today}</span></div>
          <div className="card-pad"><BarChart data={data.recon.byStatus.map((s) => ({ label: s.status, value: Number(s.amount) }))} format={(n) => '₹' + Math.round(n).toLocaleString('en-IN')} /></div>
        </div>
      )}
    </>
  );
}
