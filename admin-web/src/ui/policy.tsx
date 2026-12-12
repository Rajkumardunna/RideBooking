import { useState } from 'react';
import { DataTable, Modal, TextArea, TextField, errorText, money, useToast } from './components';
import { FormField } from './resource';

// Shared by the operator and admin dashboards (same file in both apps).

export interface Tier { hoursBeforeMin: number; refundPercent: number }
export interface CancellationRule extends Tier { id: number; operatorId?: number; active: boolean }

/** Tier rules: hours ≥ 0 and unique, refund 0–100 %, more notice never gives a smaller refund. */
export function checkTiers(tiers: { hoursBeforeMin: string; refundPercent: string }[]): string[] {
  const e: string[] = [];
  if (tiers.length === 0) e.push('Add at least one tier');
  const parsed = tiers.map((t, i) => {
    const h = Number(t.hoursBeforeMin), p = Number(t.refundPercent);
    if (t.hoursBeforeMin === '' || !Number.isInteger(h) || h < 0) e.push(`Tier ${i + 1}: hours must be a whole number, 0 or more`);
    if (t.refundPercent === '' || !Number.isInteger(p) || p < 0 || p > 100) e.push(`Tier ${i + 1}: refund must be 0–100 %`);
    return { h, p };
  });
  if (new Set(parsed.map((x) => x.h)).size !== parsed.length) e.push('Two tiers have the same hours');
  const sorted = [...parsed].sort((a, b) => b.h - a.h);
  for (let i = 1; i < sorted.length; i++) if (sorted[i].p > sorted[i - 1].p) e.push('Cancelling earlier must never give a smaller refund');
  return Array.from(new Set(e));
}

export function TiersTable({ tiers }: { tiers: CancellationRule[] | undefined }) {
  const rows = [...(tiers ?? [])].sort((a, b) => b.hoursBeforeMin - a.hoursBeforeMin);
  return (
    <DataTable<CancellationRule> rows={rows} rowKey={(t) => t.id} caption="Refund tiers" emptyText="No own tiers – platform tiers are used"
      columns={[
        { key: 'h', header: 'Cancelled at least', render: (t) => t.hoursBeforeMin + ' h before departure' },
        { key: 'p', header: 'Refund', render: (t) => <b>{t.refundPercent}%</b> },
        { key: 'ex', header: 'Example on ₹1,000', render: (t) => money((1000 * t.refundPercent) / 100) },
      ]} />
  );
}

export function TiersEditor({ initial, onClose, onSave }: { initial: Tier[]; onClose: () => void; onSave: (tiers: Tier[], reason: string) => Promise<unknown> }) {
  const toast = useToast();
  const [rows, setRows] = useState(initial.length ? initial.map((t) => ({ hoursBeforeMin: String(t.hoursBeforeMin), refundPercent: String(t.refundPercent) }))
    : [{ hoursBeforeMin: '48', refundPercent: '90' }, { hoursBeforeMin: '0', refundPercent: '0' }]);
  const [reason, setReason] = useState('');
  const [errs, setErrs] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const save = async () => {
    const e = checkTiers(rows);
    if (reason.trim().length < 3) e.push('Please write a reason (at least 3 characters)');
    setErrs(e);
    if (e.length) return;
    setBusy(true);
    try { await onSave(rows.map((r) => ({ hoursBeforeMin: Number(r.hoursBeforeMin), refundPercent: Number(r.refundPercent) })), reason.trim()); toast('Saved'); onClose(); }
    catch (x) { setErrs([errorText(x)]); } finally { setBusy(false); }
  };
  return (
    <Modal title="Cancellation refund tiers" onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? 'Saving…' : 'Save tiers'}</button>
    </>}>
      <div className="stack">
        <p className="small muted">Applies to new cancellations only. Example: "24 h → 75%" means cancelling 24 hours or more before departure refunds 75%.</p>
        {errs.length > 0 && <div className="alert alert-bad" role="alert">{errs.map((x) => <div key={x}>{x}</div>)}</div>}
        {rows.map((r, i) => (
          <div key={i} className="row">
            <TextField label={`Tier ${i + 1}: hours before`} type="number" value={r.hoursBeforeMin} min={0} onChange={(v) => setRows(rows.map((x, j) => (j === i ? { ...x, hoursBeforeMin: v } : x)))} />
            <TextField label="Refund %" type="number" value={r.refundPercent} min={0} max={100} onChange={(v) => setRows(rows.map((x, j) => (j === i ? { ...x, refundPercent: v } : x)))} />
            <button className="btn btn-sm btn-danger" style={{ alignSelf: 'flex-end' }} onClick={() => setRows(rows.filter((_, j) => j !== i))}>Remove</button>
          </div>
        ))}
        <div><button className="btn btn-sm" onClick={() => setRows([...rows, { hoursBeforeMin: '', refundPercent: '' }])}>+ Add tier</button></div>
        <TextArea label="Reason (required)" value={reason} onChange={setReason} hint="Saved in the audit log." />
      </div>
    </Modal>
  );
}

// ---------- dynamic pricing rules ----------
export interface PricingRule {
  id: number; name: string; ruleType: string; operatorId?: number; routeId?: number; seatType?: string; multiplier: number;
  startDate?: string; endDate?: string; minDaysBefore?: number; maxHoursBefore?: number; active: boolean;
}
export const RULE_TYPES = ['WEEKEND', 'FESTIVAL', 'PEAK_SEASON', 'EARLY_BIRD', 'LAST_MINUTE', 'ROUTE', 'SEAT_CATEGORY'];

export function ruleFields(routeOpts: { value: string; label: string }[]): FormField[] {
  return [
    { name: 'name', label: 'Name', hint: 'Shown in the fare breakdown' },
    { name: 'ruleType', label: 'Rule type', type: 'select', required: true, options: RULE_TYPES.map((t) => ({ value: t, label: t.replace('_', ' ') })) },
    { name: 'multiplier', label: 'Price multiplier', type: 'number', required: true, min: 0.1, max: 5, step: '0.01', hint: '1.10 = +10%, 0.90 = −10%. Admin limits apply.' },
    { name: 'routeId', label: 'Only this route', type: 'select', options: routeOpts },
    { name: 'seatType', label: 'Only this seat type', type: 'select', options: ['SEATER', 'SEMI_SLEEPER', 'SLEEPER'].map((s) => ({ value: s, label: s })) },
    { name: 'startDate', label: 'Start date (festival / peak)', type: 'date' },
    { name: 'endDate', label: 'End date (festival / peak)', type: 'date' },
    { name: 'minDaysBefore', label: 'Early bird: days before', type: 'number', min: 1, max: 365 },
    { name: 'maxHoursBefore', label: 'Last minute: hours before', type: 'number', min: 1, max: 72 },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
}

/** Rule-type specific checks the server also makes. */
export function checkRule(p: Record<string, unknown>): string | null {
  const t = p.ruleType;
  if ((t === 'FESTIVAL' || t === 'PEAK_SEASON') && (!p.startDate || !p.endDate)) return 'Festival and peak-season rules need start and end dates';
  if (p.startDate && p.endDate && String(p.endDate) < String(p.startDate)) return 'End date must be on or after the start date';
  if (t === 'EARLY_BIRD' && p.minDaysBefore == null) return 'Early bird needs "days before"';
  if (t === 'LAST_MINUTE' && p.maxHoursBefore == null) return 'Last minute needs "hours before"';
  if (t === 'ROUTE' && p.routeId == null) return 'A route rule needs a route';
  if (t === 'SEAT_CATEGORY' && p.seatType == null) return 'A seat-type rule needs a seat type';
  return null;
}

export function rulePayload(p: Record<string, unknown>) {
  const err = checkRule(p);
  if (err) throw new Error(err);
  return { ...p, routeId: p.routeId == null ? null : Number(p.routeId) };
}
