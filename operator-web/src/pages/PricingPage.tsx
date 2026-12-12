import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { MANAGE, OWNER } from '../nav';
import { useStaffCan } from '../op';
import { BoolBadge, DataTable, PageHeader, Tabs, dateOnly, useAsync } from '../ui/components';
import { CancellationRule, PricingRule, TiersEditor, TiersTable, ruleFields, rulePayload } from '../ui/policy';
import { FormButton, toValues } from '../ui/resource';
import { RouteView, routeLabel, useCities } from './FleetPages';

export function PricingPage() {
  const [tab, setTab] = useState<'rules' | 'cancel'>('rules');
  return (
    <>
      <PageHeader title="Prices & Cancellation" subtitle="Base fare is set per trip. Rules raise or lower it (weekend, festival, early bird…) inside the limits Admin sets. The price is frozen once seats are held." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'rules', label: 'Dynamic price rules' }, { id: 'cancel', label: 'Cancellation refunds' }]} />
      {tab === 'rules' ? <Rules /> : <CancelPolicy />}
    </>
  );
}

function Rules() {
  const { api } = useAuth();
  const canManage = useStaffCan(MANAGE);
  const { data: cities } = useCities();
  const { data: routes } = useAsync(() => api.get<RouteView[]>('/api/operator/routes'), []);
  const { data, error, loading, reload } = useAsync(() => api.get<PricingRule[]>('/api/operator/pricing-rules'), []);
  const fields = ruleFields((routes ?? []).map((r) => ({ value: String(r.route.id), label: routeLabel(r.route, cities) })));
  const routeName = (id?: number) => { if (!id) return 'All routes'; const r = routes?.find((x) => x.route.id === id); return r ? routeLabel(r.route, cities) : '#' + id; };
  return (
    <div className="card">
      <div className="card-head"><h2>Price rules</h2>
        {canManage && <FormButton label="Add rule" primary small title="Add price rule" fields={fields} initial={{ active: true, multiplier: '1.10', ruleType: 'WEEKEND' }}
          onSubmit={(p) => api.post('/api/operator/pricing-rules', rulePayload(p))} onDone={reload} />}
      </div>
      <DataTable<PricingRule> rows={data} loading={loading} error={error} onRetry={reload} caption="Price rules" rowKey={(r) => r.id} emptyText="No rules – base fare is used"
        columns={[
          { key: 'name', header: 'Rule', render: (r) => <><b>{r.name}</b><div className="small muted">{r.ruleType.replace('_', ' ')}</div></> },
          { key: 'mult', header: 'Change', render: (r) => { const pct = Math.round((Number(r.multiplier) - 1) * 100); return <b>{pct >= 0 ? '+' : ''}{pct}%</b>; } },
          { key: 'scope', header: 'Applies to', render: (r) => <>{routeName(r.routeId)}{r.seatType && <div className="small muted">{r.seatType}</div>}</> },
          { key: 'when', header: 'When', render: (r) => r.startDate ? `${dateOnly(r.startDate)} – ${dateOnly(r.endDate)}` : r.minDaysBefore ? `≥ ${r.minDaysBefore} days before` : r.maxHoursBefore ? `≤ ${r.maxHoursBefore} h before` : r.ruleType === 'WEEKEND' ? 'Sat & Sun' : 'Always' },
          { key: 'active', header: 'Active', render: (r) => <BoolBadge value={r.active} /> },
          { key: 'act', header: '', render: (r) => canManage && <FormButton label="Edit" small title={'Edit ' + r.name} fields={fields}
            initial={toValues(r as unknown as Record<string, unknown>, fields)} onSubmit={(p) => api.put(`/api/operator/pricing-rules/${r.id}`, rulePayload(p))} onDone={reload} /> },
        ]} />
    </div>
  );
}

function CancelPolicy() {
  const { api } = useAuth();
  const isOwner = useStaffCan([OWNER]);
  const [edit, setEdit] = useState(false);
  const { data, error, loading, reload } = useAsync(() => api.get<CancellationRule[]>('/api/operator/cancellation-policy'), []);
  return (
    <div className="card">
      <div className="card-head"><h2>Refund tiers for passenger cancellation</h2>
        {isOwner && <button className="btn btn-sm btn-primary" onClick={() => setEdit(true)}>Change tiers</button>}
      </div>
      <div className="card-pad"><p className="small muted" style={{ marginTop: 0 }}>If you have no own tiers, platform tiers are used (48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%). If you cancel a trip, passengers always get 100%. Only the owner can change tiers.</p></div>
      {error || loading ? <DataTable rows={undefined} columns={[]} loading={loading} error={error} onRetry={reload} /> : <TiersTable tiers={data} />}
      {edit && <TiersEditor initial={data ?? []} onClose={() => setEdit(false)}
        onSave={async (tiers, reason) => { await api.put('/api/operator/cancellation-policy', { tiers, reason }); reload(); }} />}
    </div>
  );
}
