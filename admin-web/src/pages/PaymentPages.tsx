import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { SUPER } from '../nav';
import { DataTable, ErrorState, KeyValues, LoadingState, Modal, PageHeader, ReasonDialog, SelectField, StatTile, StatusBadge, Tabs, TextField, dateTime, money, useAsync, useToast } from '../ui/components';
import { ActionButton, ApiTable } from '../ui/resource';

export interface Payment {
  id: number; paymentRef: string; userId: number; purpose: string; referenceId: number; amount: number; currency: string;
  method: string; provider: string; providerOrderId?: string; providerPaymentId?: string; status: string;
  refundedAmount: number; failureReason?: string; createdAt: string;
}
interface Refund { id: number; refundRef: string; paymentId: number; amount: number; reason: string; status: string; providerRefundId?: string; initiatedBy?: number; createdAt: string; processedAt?: string }

const STATUSES = ['', 'CREATED', 'SUCCESS', 'FAILED', 'REFUNDED', 'PARTIALLY_REFUNDED'];
const PURPOSES = ['', 'BUS_BOOKING', 'RESALE_PURCHASE', 'WAITLIST_BOOKING', 'DRIVER_SUBSCRIPTION', 'LOCAL_RIDE'];

/** Refund amount must be > 0 and not more than what is left to refund. */
export function checkRefundAmount(amountText: string, payment: Pick<Payment, 'amount' | 'refundedAmount'>): string | null {
  const n = Number(amountText);
  if (!amountText.trim() || isNaN(n)) return 'Enter an amount';
  if (n <= 0) return 'Amount must be more than zero';
  const left = Math.round((Number(payment.amount) - Number(payment.refundedAmount)) * 100) / 100;
  if (n > left) return 'Cannot refund more than ' + money(left) + ' (amount left)';
  if (Math.round(n * 100) !== n * 100) return 'Use at most 2 decimals';
  return null;
}

export function PaymentsPage() {
  const [tab, setTab] = useState<'list' | 'refunds' | 'recon'>('list');
  return (
    <>
      <PageHeader title="Payments & Refunds" subtitle="All payments with status. Payments marked SANDBOX_SIMULATOR are simulated: no real money moved." />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'list', label: 'Payments' }, { id: 'refunds', label: 'Refunds' }, { id: 'recon', label: 'Daily reconciliation' }]} />
      {tab === 'list' ? <PaymentList /> : tab === 'refunds' ? <RefundsPage embedded /> : <Reconciliation />}
    </>
  );
}

function PaymentList() {
  const [status, setStatus] = useState('');
  const [purpose, setPurpose] = useState('');
  const [open, setOpen] = useState<number | null>(null);
  const [tick, setTick] = useState(0);
  return (
    <div className="card">
      <div className="card-head filters">
        <SelectField label="Status" value={status} onChange={setStatus} options={STATUSES.map((s) => ({ value: s, label: s || 'Any' }))} />
        <SelectField label="Purpose" value={purpose} onChange={setPurpose} options={PURPOSES.map((s) => ({ value: s, label: s || 'Any' }))} />
      </div>
      <ApiTable<Payment> refreshKey={tick}
        path={(page) => '/api/admin/payments' + query({ status, purpose, page })}
        columns={[
          { key: 'paymentRef', header: 'Reference', render: (p) => <span className="mono">{p.paymentRef}</span> },
          { key: 'createdAt', header: 'Time', render: (p) => dateTime(p.createdAt) },
          { key: 'purpose', header: 'For', render: (p) => <><span className="badge">{p.purpose}</span> <span className="small muted">#{p.referenceId}</span></> },
          { key: 'amount', header: 'Amount', render: (p) => money(p.amount) },
          { key: 'method', header: 'Method', render: (p) => <>{p.method} <span className="small muted">{p.provider}</span></> },
          { key: 'status', header: 'Status', render: (p) => <StatusBadge value={p.status} /> },
          { key: 'refundedAmount', header: 'Refunded', render: (p) => (Number(p.refundedAmount) > 0 ? money(p.refundedAmount) : '—') },
          { key: 'act', header: '', render: (p) => <button className="btn btn-sm" onClick={() => setOpen(p.id)}>Details</button> },
        ]} />
      {open !== null && <PaymentDetail id={open} onClose={() => setOpen(null)} onChanged={() => setTick(tick + 1)} />}
    </div>
  );
}

function PaymentDetail({ id, onClose, onChanged }: { id: number; onClose: () => void; onChanged: () => void }) {
  const { api } = useAuth();
  const canRefund = useCan(SUPER);
  const { data, error, loading, reload } = useAsync(() => api.get<{ payment: Payment; refunds: Refund[] }>('/api/admin/payments/' + id), [id]);
  const [refund, setRefund] = useState(false);
  const p = data?.payment;
  const refundable = p && (p.status === 'SUCCESS' || p.status === 'PARTIALLY_REFUNDED');
  return (
    <Modal title="Payment details" onClose={onClose} footer={<>{canRefund && refundable && <button className="btn btn-danger" onClick={() => setRefund(true)}>Refund…</button>}<button className="btn" onClick={onClose}>Close</button></>}>
      {loading && <LoadingState />}
      {error ? <ErrorState error={error} /> : null}
      {p && (
        <div className="stack">
          <KeyValues data={{ Reference: p.paymentRef, Status: p.status, Amount: money(p.amount), Refunded: money(p.refundedAmount), Purpose: p.purpose + ' #' + p.referenceId,
            Method: p.method, Provider: p.provider, 'Provider order': p.providerOrderId, 'Provider payment': p.providerPaymentId, 'User id': p.userId, Created: dateTime(p.createdAt), 'Failure reason': p.failureReason }} />
          <h3>Refunds</h3>
          <DataTable<Refund> rows={data?.refunds} emptyText="No refunds" columns={[
            { key: 'refundRef', header: 'Ref', render: (r) => <span className="mono">{r.refundRef}</span> },
            { key: 'amount', header: 'Amount', render: (r) => money(r.amount) },
            { key: 'status', header: 'Status', render: (r) => <StatusBadge value={r.status} /> },
            { key: 'reason', header: 'Reason' },
          ]} />
        </div>
      )}
      {refund && p && <RefundDialog payment={p} onClose={() => setRefund(false)} onDone={() => { setRefund(false); reload(); onChanged(); }} />}
    </Modal>
  );
}

export function RefundDialog({ payment, onClose, onDone }: { payment: Payment; onClose: () => void; onDone: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const left = Number(payment.amount) - Number(payment.refundedAmount);
  const [amount, setAmount] = useState(String(left.toFixed(2)));
  const [err, setErr] = useState<string | undefined>();
  return (
    <ReasonDialog title={'Refund ' + payment.paymentRef} confirmLabel="Refund now" danger
      description={<>Paid {money(payment.amount)}, already refunded {money(payment.refundedAmount)}. Money goes back through the payment provider.</>}
      onCancel={onClose}
      onConfirm={async (reason) => {
        const problem = checkRefundAmount(amount, payment);
        if (problem) { setErr(problem); throw new Error(problem); }
        await api.post(`/api/admin/payments/${payment.id}/refund`, { amount: Number(amount), reason });
        toast('Refund created');
        onDone();
      }}>
      <TextField label="Refund amount (₹)" type="number" value={amount} onChange={(v) => { setAmount(v); setErr(undefined); }} error={err} min={0.01} max={left} step="0.01" />
    </ReasonDialog>
  );
}

function Reconciliation() {
  const { api } = useAuth();
  const [date, setDate] = useState(() => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' }));
  const { data, error, loading, reload } = useAsync(() => api.get<{ date: string; provider: string; byStatus: { status: string; count: number; amount: number; refunded: number }[]; refundsCompleted: number; stalePending: Payment[] }>(
    '/api/admin/payments/reconciliation?date=' + date), [date]);
  if (error) return <ErrorState error={error} onRetry={reload} />;
  const success = data?.byStatus.find((s) => s.status === 'SUCCESS');
  return (
    <div className="stack">
      <div className="card card-head filters">
        <TextField label="Date (India time)" type="date" value={date} onChange={setDate} />
        {data && <span className="badge badge-info">Provider: {data.provider}</span>}
      </div>
      {loading && !data ? <LoadingState /> : data && (
        <>
          <div className="grid grid-4">
            <StatTile label="Successful" value={money(success?.amount ?? 0)} hint={(success?.count ?? 0) + ' payments'} />
            <StatTile label="Refunds completed" value={money(data.refundsCompleted)} />
            <StatTile label="Stale pending" value={data.stalePending.length} hint="Waiting over 30 min – check provider" />
          </div>
          <div className="card">
            <div className="card-head"><h2>By status</h2></div>
            <DataTable rows={data.byStatus} emptyText="No payments this day" columns={[
              { key: 'status', header: 'Status', render: (r: { status: string }) => <StatusBadge value={r.status} /> },
              { key: 'count', header: 'Count' },
              { key: 'amount', header: 'Amount', render: (r: { amount: number }) => money(r.amount) },
              { key: 'refunded', header: 'Refunded', render: (r: { refunded: number }) => money(r.refunded) },
            ]} />
          </div>
          {data.stalePending.length > 0 && (
            <div className="card">
              <div className="card-head"><h2>Stale pending payments</h2></div>
              <DataTable<Payment> rows={data.stalePending} columns={[
                { key: 'paymentRef', header: 'Reference' }, { key: 'amount', header: 'Amount', render: (p) => money(p.amount) },
                { key: 'createdAt', header: 'Created', render: (p) => dateTime(p.createdAt) }, { key: 'provider', header: 'Provider' },
              ]} />
            </div>
          )}
        </>
      )}
    </div>
  );
}

export function RefundsPage({ embedded }: { embedded?: boolean }) {
  const { api } = useAuth();
  const canComplete = useCan(SUPER);
  const [status, setStatus] = useState('');
  const [tick, setTick] = useState(0);
  const sub = 'Online refunds complete through the provider. Cash refunds stay PENDING until staff pays and marks them complete.';
  return (
    <>
      {embedded ? <p className="muted small">{sub}</p> : <PageHeader title="Refunds" subtitle={sub} />}
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Status" value={status} onChange={setStatus} options={['', 'PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'].map((s) => ({ value: s, label: s || 'Any' }))} />
        </div>
        <ApiTable<Refund> refreshKey={tick}
          path={(page) => '/api/admin/payments/refunds' + query({ status, page })}
          columns={[
            { key: 'refundRef', header: 'Reference', render: (r) => <span className="mono">{r.refundRef}</span> },
            { key: 'createdAt', header: 'Created', render: (r) => dateTime(r.createdAt) },
            { key: 'paymentId', header: 'Payment id' },
            { key: 'amount', header: 'Amount', render: (r) => money(r.amount) },
            { key: 'status', header: 'Status', render: (r) => <StatusBadge value={r.status} /> },
            { key: 'reason', header: 'Reason' },
            { key: 'act', header: '', render: (r) => canComplete && (r.status === 'PENDING' || r.status === 'FAILED') &&
              <ActionButton label="Mark paid" description="Use only after the money was really paid back (for example cash refund)."
                run={(note) => api.post(`/api/admin/payments/refunds/${r.id}/complete`, { note })} onDone={() => setTick(tick + 1)} /> },
          ]} />
      </div>
    </>
  );
}
