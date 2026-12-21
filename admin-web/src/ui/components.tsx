import React, { createContext, useCallback, useContext, useEffect, useId, useRef, useState } from 'react';
import { ApiError } from '../lib/api';

// ---------- formatting ----------
const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 2 });
export const money = (v: unknown) => (v === null || v === undefined || v === '' ? '—' : inr.format(Number(v)));
export function dateTime(v: unknown): string {
  if (!v) return '—';
  const d = new Date(String(v));
  if (isNaN(d.getTime())) return String(v);
  return d.toLocaleString('en-IN', { timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}
export function dateOnly(v: unknown): string {
  if (!v) return '—';
  const d = new Date(String(v));
  if (isNaN(d.getTime())) return String(v);
  return d.toLocaleDateString('en-IN', { timeZone: 'Asia/Kolkata', day: '2-digit', month: 'short', year: 'numeric' });
}
export function errorText(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof Error) return e.message;
  return 'Something went wrong';
}

// ---------- hooks ----------
export function useAsync<T>(fn: () => Promise<T>, deps: React.DependencyList) {
  const [data, setData] = useState<T | undefined>(undefined);
  const [error, setError] = useState<unknown>(null);
  const [loading, setLoading] = useState(true);
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    fn().then((d) => { if (alive) { setData(d); setLoading(false); } })
      .catch((e) => { if (alive) { setError(e); setLoading(false); } });
    return () => { alive = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick]);
  const reload = useCallback(() => setTick((t) => t + 1), []);
  return { data, error, loading, reload, setData };
}

// ---------- toast ----------
type Toast = { id: number; text: string; bad?: boolean };
const ToastCtx = createContext<(text: string, bad?: boolean) => void>(() => {});
export function ToastProvider({ children }: { children: React.ReactNode }) {
  const [toast, setToast] = useState<Toast | null>(null);
  const show = useCallback((text: string, bad?: boolean) => {
    const id = Date.now();
    setToast({ id, text, bad });
    setTimeout(() => setToast((t) => (t && t.id === id ? null : t)), 3800);
  }, []);
  return (
    <ToastCtx.Provider value={show}>
      {children}
      {toast && <div role="status" className={'toast' + (toast.bad ? ' bad' : '')}>{toast.text}</div>}
    </ToastCtx.Provider>
  );
}
export const useToast = () => useContext(ToastCtx);

// ---------- states ----------
export function Spinner({ label = 'Loading' }: { label?: string }) {
  return <span className="spinner" role="progressbar" aria-label={label} />;
}
export function LoadingState() {
  return <div className="state"><Spinner /><div className="small muted" style={{ marginTop: 8 }}>Loading…</div></div>;
}
export function EmptyState({ title = 'Nothing here yet', text }: { title?: string; text?: string }) {
  return <div className="state"><div className="state-title">{title}</div>{text && <div>{text}</div>}</div>;
}
export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const notAvailable = error instanceof ApiError && (error.status === 404 || error.status === 405);
  if (notAvailable) return <NotAvailable />;
  const forbidden = error instanceof ApiError && error.status === 403;
  return (
    <div className="state" role="alert">
      <div className="state-title">{forbidden ? 'No permission' : 'Could not load'}</div>
      <div>{forbidden ? 'Your role cannot open this page.' : errorText(error)}</div>
      {onRetry && !forbidden && <button className="btn btn-sm" style={{ marginTop: 10 }} onClick={onRetry}>Try again</button>}
    </div>
  );
}
export function NotAvailable({ what }: { what?: string }) {
  return (
    <div className="state">
      <div className="state-title">Not available yet</div>
      <div>{what ?? 'The server does not offer this feature yet.'}</div>
    </div>
  );
}

// ---------- badges ----------
const OK = ['ACTIVE', 'APPROVED', 'SUCCESS', 'CONFIRMED', 'COMPLETED', 'SENT', 'RESOLVED', 'PAID', 'PUBLISHED', 'ON_TIME', 'ARRIVED', 'BOARDED', 'OPEN_FOR_BOOKING', 'ELIGIBLE', 'READ', 'TRUE'];
const WARN = ['PENDING', 'CREATED', 'PROCESSING', 'MORE_INFO', 'IN_PROGRESS', 'PARTIALLY_REFUNDED', 'PARTIALLY_CANCELLED', 'DELAYED', 'LOCKED', 'WAITING', 'OFFERED', 'TRIAL', 'QUEUED', 'DRAFT', 'ACKNOWLEDGED', 'SUBMITTED', 'NEGOTIATING', 'SEARCHING'];
const BAD = ['SUSPENDED', 'REJECTED', 'FAILED', 'CANCELLED', 'DELETED', 'EXPIRED', 'BLOCKED', 'OPEN_SOS', 'NO_DRIVER', 'FALSE'];
export function StatusBadge({ value }: { value: unknown }) {
  if (value === null || value === undefined || value === '') return <span className="muted">—</span>;
  const v = String(value).toUpperCase();
  const cls = OK.includes(v) ? 'badge-ok' : WARN.includes(v) ? 'badge-warn' : BAD.some((b) => v.startsWith(b)) ? 'badge-bad' : 'badge-info';
  return <span className={'badge ' + cls}>{String(value).replace(/_/g, ' ')}</span>;
}
export function BoolBadge({ value, yes = 'Yes', no = 'No' }: { value: unknown; yes?: string; no?: string }) {
  return value ? <span className="badge badge-ok">{yes}</span> : <span className="badge">{no}</span>;
}

// ---------- layout bits ----------
export function PageHeader({ title, subtitle, actions }: { title: string; subtitle?: string; actions?: React.ReactNode }) {
  return (
    <div className="page-head">
      <div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div>
      {actions && <div className="row">{actions}</div>}
    </div>
  );
}
export function StatTile({ label, value, hint }: { label: string; value: React.ReactNode; hint?: string }) {
  return (
    <div className="card stat">
      <div className="stat-label">{label}</div>
      <div className="stat-value">{value}</div>
      {hint && <div className="stat-hint">{hint}</div>}
    </div>
  );
}
export function Tabs<T extends string>({ tabs, value, onChange }: { tabs: { id: T; label: string }[]; value: T; onChange: (t: T) => void }) {
  return (
    <div className="tabs" role="tablist">
      {tabs.map((t) => (
        <button key={t.id} role="tab" className="tab" aria-selected={t.id === value} onClick={() => onChange(t.id)}>{t.label}</button>
      ))}
    </div>
  );
}

// ---------- form fields ----------
type FieldProps = { label: string; error?: string; hint?: string; children: (id: string) => React.ReactNode };
export function Field({ label, error, hint, children }: FieldProps) {
  const id = useId();
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children(id)}
      {hint && !error && <span className="hint">{hint}</span>}
      {error && <span className="err" role="alert">{error}</span>}
    </div>
  );
}
export function TextField(props: { label: string; value: string; onChange: (v: string) => void; type?: string; error?: string; hint?: string; placeholder?: string; required?: boolean; disabled?: boolean; min?: string | number; max?: string | number; step?: string; inputMode?: 'text' | 'numeric' | 'tel' | 'email' | 'decimal'; autoComplete?: string }) {
  const { label, value, onChange, type = 'text', error, hint, ...rest } = props;
  return (
    <Field label={label} error={error} hint={hint}>
      {(id) => <input id={id} className="input" type={type} value={value} aria-invalid={!!error} onChange={(e) => onChange(e.target.value)} {...rest} />}
    </Field>
  );
}
export function SelectField(props: { label: string; value: string; onChange: (v: string) => void; options: { value: string; label: string }[]; error?: string; hint?: string; disabled?: boolean }) {
  const { label, value, onChange, options, error, hint, disabled } = props;
  return (
    <Field label={label} error={error} hint={hint}>
      {(id) => (
        <select id={id} className="input" value={value} disabled={disabled} aria-invalid={!!error} onChange={(e) => onChange(e.target.value)}>
          {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      )}
    </Field>
  );
}
/**
 * A dropdown you can type in to filter (combobox). Same props as SelectField; options with an empty value are
 * treated as the placeholder. Long lists show the first matches only, so typing narrows them.
 */
export function SearchSelect(props: {
  label: string; value: string; onChange: (v: string) => void; options: { value: string; label: string }[];
  error?: string; hint?: string; disabled?: boolean; placeholder?: string; clearable?: boolean; limit?: number;
}) {
  const { label, value, onChange, options, error, hint, disabled, clearable, limit = 100 } = props;
  const real = options.filter((o) => o.value !== '');
  const placeholder = props.placeholder ?? options.find((o) => o.value === '')?.label ?? 'Type to search…';
  const selected = real.find((o) => o.value === value);
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const listRef = useRef<HTMLUListElement>(null);
  const listId = useId();

  const q = query.trim().toLowerCase();
  const matches = q
    ? [...real.filter((o) => o.label.toLowerCase().startsWith(q)), ...real.filter((o) => !o.label.toLowerCase().startsWith(q) && o.label.toLowerCase().includes(q))]
    : real;
  const shown = matches.slice(0, limit);

  useEffect(() => { setActive(0); }, [query, open]);
  useEffect(() => {
    const el = listRef.current?.children[active] as HTMLElement | undefined;
    el?.scrollIntoView?.({ block: 'nearest' });
  }, [active]);

  const choose = (o: { value: string }) => { onChange(o.value); setOpen(false); setQuery(''); };
  const onKey = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown') { e.preventDefault(); if (!open) setOpen(true); else setActive((a) => Math.min(a + 1, shown.length - 1)); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); setActive((a) => Math.max(a - 1, 0)); }
    else if (e.key === 'Enter') { if (open && shown[active]) { e.preventDefault(); choose(shown[active]); } }
    else if (e.key === 'Escape') { if (open) { e.preventDefault(); setOpen(false); setQuery(''); } }
  };

  return (
    <Field label={label} error={error} hint={hint}>
      {(id) => (
        <div className="combo">
          <input id={id} className="input" role="combobox" aria-expanded={open} aria-controls={listId} aria-autocomplete="list"
            aria-invalid={!!error} disabled={disabled} autoComplete="off"
            aria-activedescendant={open && shown[active] ? `${listId}-${active}` : undefined}
            placeholder={selected ? selected.label : placeholder}
            value={open ? query : selected?.label ?? (value ? value : '')}
            onChange={(e) => { setQuery(e.target.value); setOpen(true); }}
            onFocus={() => setOpen(true)} onClick={() => setOpen(true)}
            onBlur={() => { setOpen(false); setQuery(''); }} onKeyDown={onKey} />
          {clearable && value && !disabled && (
            <button type="button" className="combo-clear" aria-label={'Clear ' + label.replace(/\s*\*$/, '')}
              onMouseDown={(e) => e.preventDefault()} onClick={() => choose({ value: '' })}>×</button>
          )}
          {open && !disabled && (
            <ul className="combo-list" role="listbox" id={listId} ref={listRef} aria-label={label}>
              {shown.map((o, i) => (
                <li key={o.value} id={`${listId}-${i}`} role="option" aria-selected={o.value === value}
                  className={'combo-opt' + (i === active ? ' active' : '') + (o.value === value ? ' selected' : '')}
                  onMouseDown={(e) => e.preventDefault()} onMouseEnter={() => setActive(i)} onClick={() => choose(o)}>{o.label}</li>
              ))}
              {shown.length === 0 && <li className="combo-note" role="presentation">No match for “{query}”</li>}
              {matches.length > shown.length && <li className="combo-note" role="presentation">Showing {shown.length} of {matches.length}. Type more letters to narrow.</li>}
            </ul>
          )}
        </div>
      )}
    </Field>
  );
}
export function TextArea(props: { label: string; value: string; onChange: (v: string) => void; error?: string; hint?: string; rows?: number }) {
  const { label, value, onChange, error, hint, rows } = props;
  return (
    <Field label={label} error={error} hint={hint}>
      {(id) => <textarea id={id} className="input" rows={rows} value={value} aria-invalid={!!error} onChange={(e) => onChange(e.target.value)} />}
    </Field>
  );
}
export function Check({ label, checked, onChange, disabled }: { label: string; checked: boolean; onChange: (v: boolean) => void; disabled?: boolean }) {
  return <label className="check"><input type="checkbox" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />{label}</label>;
}

// ---------- modal ----------
export function Modal({ title, onClose, children, footer }: { title: string; onClose: () => void; children: React.ReactNode; footer?: React.ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    ref.current?.querySelector<HTMLElement>('input,select,textarea,button')?.focus();
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);
  return (
    <div className="modal-back" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className="modal" role="dialog" aria-modal="true" aria-label={title} ref={ref}>
        <div className="modal-head"><h2>{title}</h2><button className="btn btn-ghost btn-sm" aria-label="Close" onClick={onClose}>✕</button></div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-foot">{footer}</div>}
      </div>
    </div>
  );
}

/**
 * Asks for a reason before a sensitive change. The backend requires a reason too,
 * so this only helps the user give it at the right time.
 */
export function ReasonDialog({ title, description, confirmLabel = 'Save change', danger, onCancel, onConfirm, children, initialReason }: {
  title: string; description?: React.ReactNode; confirmLabel?: string; danger?: boolean;
  onCancel: () => void; onConfirm: (reason: string) => Promise<void> | void; children?: React.ReactNode; initialReason?: string;
}) {
  const [reason, setReason] = useState(initialReason ?? '');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);
  const submit = async () => {
    if (reason.trim().length < 3) { setErr('Please write a reason (at least 3 characters). It is saved in the audit log.'); return; }
    setBusy(true);
    setErr('');
    try { await onConfirm(reason.trim()); } catch (e) { setErr(errorText(e)); setBusy(false); }
  };
  return (
    <Modal title={title} onClose={onCancel} footer={<>
      <button className="btn" onClick={onCancel} disabled={busy}>Cancel</button>
      <button className={'btn ' + (danger ? 'btn-danger' : 'btn-primary')} onClick={submit} disabled={busy}>{busy ? 'Saving…' : confirmLabel}</button>
    </>}>
      <div className="stack">
        {description && <div className="muted">{description}</div>}
        {children}
        <TextArea label="Reason (required)" value={reason} onChange={setReason} error={err} hint="Saved with your name and the time in the audit log." />
      </div>
    </Modal>
  );
}

// ---------- table ----------
export interface Column<T> { key: string; header: string; render?: (row: T) => React.ReactNode; width?: string }
export function DataTable<T>({ columns, rows, loading, error, onRetry, emptyText, page, totalPages, onPage, rowKey, caption }: {
  columns: Column<T>[]; rows: T[] | undefined; loading?: boolean; error?: unknown; onRetry?: () => void; emptyText?: string;
  page?: number; totalPages?: number; onPage?: (p: number) => void; rowKey?: (row: T, i: number) => React.Key; caption?: string;
}) {
  if (error) return <ErrorState error={error} onRetry={onRetry} />;
  if (loading && !rows) return <LoadingState />;
  if (!rows || rows.length === 0) return <EmptyState title={emptyText ?? 'No records'} />;
  return (
    <>
      <div className="table-wrap">
        <table className="table">
          {caption && <caption className="sr-only">{caption}</caption>}
          <thead><tr>{columns.map((c) => <th key={c.key} style={{ width: c.width }} scope="col">{c.header}</th>)}</tr></thead>
          <tbody>
            {rows.map((r, i) => (
              <tr key={rowKey ? rowKey(r, i) : i}>
                {columns.map((c) => <td key={c.key}>{c.render ? c.render(r) : display((r as Record<string, unknown>)[c.key])}</td>)}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {onPage && totalPages !== undefined && totalPages > 1 && (
        <div className="pager">
          <span>Page {(page ?? 0) + 1} of {totalPages}</span>
          <button className="btn btn-sm" disabled={(page ?? 0) <= 0} onClick={() => onPage((page ?? 0) - 1)}>Previous</button>
          <button className="btn btn-sm" disabled={(page ?? 0) + 1 >= totalPages} onClick={() => onPage((page ?? 0) + 1)}>Next</button>
        </div>
      )}
    </>
  );
}
export function display(v: unknown): React.ReactNode {
  if (v === null || v === undefined || v === '') return <span className="muted">—</span>;
  if (typeof v === 'boolean') return <BoolBadge value={v} />;
  if (Array.isArray(v)) return v.join(', ');
  if (typeof v === 'object') return <span className="mono">{JSON.stringify(v)}</span>;
  return String(v);
}

// ---------- chart ----------
export function BarChart({ data, height = 180, format = (n: number) => String(n) }: { data: { label: string; value: number }[]; height?: number; format?: (n: number) => string }) {
  if (!data.length) return <EmptyState title="No data for this period" />;
  const max = Math.max(1, ...data.map((d) => d.value));
  const w = Math.max(320, data.length * 44);
  const bw = Math.min(28, (w - 40) / data.length - 10);
  return (
    <svg role="img" aria-label="Bar chart" viewBox={`0 0 ${w} ${height + 34}`} width="100%" height={height + 34}>
      <line className="chart-axis" x1={30} y1={height} x2={w} y2={height} />
      {data.map((d, i) => {
        const x = 40 + i * ((w - 40) / data.length);
        const h = (d.value / max) * (height - 20);
        return (
          <g key={`${i}-${d.label}`}>
            <rect className="chart-bar" x={x} y={height - h} width={bw} height={h} rx={4}><title>{d.label}: {format(d.value)}</title></rect>
            <text className="chart-label" x={x + bw / 2} y={height + 14} textAnchor="middle">{d.label}</text>
            <text className="chart-label" x={x + bw / 2} y={height - h - 4} textAnchor="middle">{format(d.value)}</text>
          </g>
        );
      })}
    </svg>
  );
}

export function KeyValues({ data }: { data: Record<string, unknown> }) {
  return (
    <dl className="kv">
      {Object.entries(data).map(([k, v]) => <React.Fragment key={k}><dt>{k}</dt><dd>{display(v)}</dd></React.Fragment>)}
    </dl>
  );
}
