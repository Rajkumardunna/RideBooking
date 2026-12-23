import { useEffect, useMemo, useState } from 'react';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { SUPER } from '../nav';
import { DataTable, PageHeader, ReasonDialog, SelectField, StatusBadge, TextField, dateTime, useAsync, useToast } from '../ui/components';
import { ApiTable } from '../ui/resource';

export interface Setting { key: string; value: string; valueType: string; category: string; description?: string; updatedAt?: string; updatedBy?: number }

/** Checks a setting value against its type before sending (the server checks again). */
export function checkSettingValue(type: string, value: string): string | null {
  const v = value.trim();
  if (!v) return 'Value is required';
  if (type === 'INT' && !/^-?\d+$/.test(v)) return 'Must be a whole number';
  if (type === 'DECIMAL' && isNaN(Number(v))) return 'Must be a number';
  if (type === 'BOOLEAN' && v !== 'true' && v !== 'false') return 'Must be true or false';
  return null;
}

/** Settings with a fixed list of values: Admin chooses from the list instead of typing. The server checks the same list. */
export const SETTING_CHOICES: Record<string, { value: string; label: string }[]> = {
  'localride.ring.volume': [
    { value: 'ALARM', label: 'Alarm volume (rings on silent too)' },
    { value: 'RING', label: 'Ringtone volume' },
  ],
};

export interface RazorpayStatus { switchOn: boolean; keysConfigured: boolean; testMode?: boolean | null; onlineForCustomers: boolean }

/**
 * Razorpay ON/OFF status for Super Admin. The switch is the setting payment.razorpay.enabled; the keys stay on the
 * server (Render env) and are never shown here, only "configured: yes/no". Hidden when the status cannot be read.
 */
export function RazorpayStatusCard({ refreshKey = 0 }: { refreshKey?: number }) {
  const { api } = useAuth();
  const [s, setS] = useState<RazorpayStatus | null>(null);
  useEffect(() => {
    let live = true;
    api.get<RazorpayStatus>('/api/admin/payments/razorpay-status').then((r) => { if (live) setS(r); }).catch(() => { if (live) setS(null); });
    return () => { live = false; };
  }, [api, refreshKey]);
  if (!s) return null;
  const yes = (b: boolean) => (b ? 'Yes' : 'No');
  return (
    <div className="card" aria-label="Razorpay status">
      <div className="card-head"><strong>Razorpay online payment</strong>
        <span className={'badge ' + (s.onlineForCustomers ? 'badge-ok' : 'badge-warn')}>{s.onlineForCustomers ? 'ON for customers' : 'OFF (cash only)'}</span>
      </div>
      <div className="small">
        Admin switch <span className="mono">payment.razorpay.enabled</span>: <strong>{s.switchOn ? 'ON' : 'OFF'}</strong>
        {' · '}Keys configured on server: <strong>{yes(s.keysConfigured)}</strong>
        {s.keysConfigured && s.testMode != null && <>{' · '}Mode: <strong>{s.testMode ? 'Test (no real money)' : 'Live'}</strong></>}
      </div>
      {s.switchOn && !s.keysConfigured && (
        <div className="small muted">Switch is ON but Razorpay keys are not set on the server, so customers still see cash only. Add RB_RAZORPAY_KEY_ID, RB_RAZORPAY_KEY_SECRET and RB_RAZORPAY_WEBHOOK_SECRET in the server environment.</div>
      )}
    </div>
  );
}

export function SettingsPage() {
  const { api } = useAuth();
  const canEdit = useCan(SUPER);
  const [category, setCategory] = useState('');
  const { data, error, loading, reload } = useAsync(() => api.get<Setting[]>('/api/admin/settings'), []);
  const [edit, setEdit] = useState<Setting | null>(null);
  const categories = useMemo(() => Array.from(new Set((data ?? []).map((s) => s.category))).sort(), [data]);
  const rows = (data ?? []).filter((s) => !category || s.category === category);
  const [saved, setSaved] = useState(0);
  return (
    <>
      <PageHeader title="System Configuration" subtitle="Business settings. Changes work at once, without a new app version. Every change needs a reason and is audited." />
      {canEdit && (!category || category === 'PAYMENT') && <RazorpayStatusCard refreshKey={saved} />}
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Category" value={category} onChange={setCategory} options={[{ value: '', label: 'All' }, ...categories.map((c) => ({ value: c, label: c }))]} />
          {!canEdit && <span className="badge badge-warn">Read only – only Super Admin can change settings</span>}
        </div>
        <DataTable<Setting> rows={rows} loading={loading} error={error} onRetry={reload} caption="Settings" rowKey={(r) => r.key}
          columns={[
            { key: 'key', header: 'Setting', render: (s) => <><div className="mono">{s.key}</div><div className="small muted">{s.description}</div></> },
            { key: 'category', header: 'Category', render: (s) => <span className="badge">{s.category}</span> },
            { key: 'value', header: 'Value', render: (s) => <span className="mono">{s.value === '' ? '(empty)' : s.value}</span> },
            { key: 'valueType', header: 'Type' },
            { key: 'updatedAt', header: 'Updated', render: (s) => dateTime(s.updatedAt) },
            { key: 'act', header: '', render: (s) => canEdit && <button className="btn btn-sm" onClick={() => setEdit(s)}>Change</button> },
          ]} />
      </div>
      {edit && <SettingDialog setting={edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); reload(); setSaved((n) => n + 1); }} />}
    </>
  );
}

export function SettingDialog({ setting, onClose, onSaved }: { setting: Setting; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [value, setValue] = useState(setting.value);
  const [err, setErr] = useState<string | undefined>();
  const choices = setting.valueType === 'BOOLEAN'
    ? [{ value: 'true', label: 'true (on)' }, { value: 'false', label: 'false (off)' }]
    : SETTING_CHOICES[setting.key];
  return (
    <ReasonDialog title={'Change ' + setting.key} description={setting.description}
      onCancel={onClose}
      onConfirm={async (reason) => {
        const problem = checkSettingValue(setting.valueType, value);
        if (problem) { setErr(problem); throw new Error(problem); }
        await api.put(`/api/admin/settings/${encodeURIComponent(setting.key)}`, { value: value.trim(), reason });
        toast('Setting updated');
        onSaved();
      }}>
      {choices
        ? <SelectField label="New value" value={value} onChange={setValue} options={choices} />
        : <TextField label={'New value (' + setting.valueType + ')'} value={value} onChange={(v) => { setValue(v); setErr(undefined); }} error={err} />}
      <div className="small muted">Old value: <span className="mono">{setting.value || '(empty)'}</span></div>
    </ReasonDialog>
  );
}

interface Audit { id: number; actorUserId?: number; action: string; entityType: string; entityId?: string; oldValue?: string; newValue?: string; reason?: string; ipAddress?: string; createdAt: string }

export function AuditPage() {
  const [type, setType] = useState('');
  const [id, setId] = useState('');
  const [f, setF] = useState({ type: '', id: '' });
  return (
    <>
      <PageHeader title="Audit Logs" subtitle="Who changed what, when, with old value, new value and reason." />
      <div className="card">
        <form className="card-head filters" onSubmit={(e) => { e.preventDefault(); setF({ type: type.trim().toUpperCase(), id: id.trim() }); }}>
          <TextField label="Entity type" value={type} onChange={setType} placeholder="USER, SETTING, PAYMENT…" />
          <TextField label="Entity id" value={id} onChange={setId} />
          <button className="btn btn-primary" type="submit">Filter</button>
        </form>
        <ApiTable<Audit>
          path={(page) => '/api/admin/audit-logs' + query({ entityType: f.type, entityId: f.type ? f.id : '', page })}
          columns={[
            { key: 'createdAt', header: 'Time', render: (a) => dateTime(a.createdAt) },
            { key: 'actorUserId', header: 'By user', render: (a) => a.actorUserId ?? 'system' },
            { key: 'action', header: 'Action', render: (a) => <StatusBadge value={a.action} /> },
            { key: 'entity', header: 'Record', render: (a) => <span className="mono">{a.entityType} {a.entityId}</span> },
            { key: 'change', header: 'Old → New', render: (a) => <span className="mono small">{a.oldValue ?? '—'} → {a.newValue ?? '—'}</span> },
            { key: 'reason', header: 'Reason' },
            { key: 'ipAddress', header: 'IP' },
          ]} />
      </div>
    </>
  );
}
