import React, { useState } from 'react';
import { normalizePage } from '../lib/api';
import { useAuth } from '../lib/auth';
import { Check, Column, DataTable, Modal, ReasonDialog, SearchSelect, SelectField, TextArea, TextField, errorText, useAsync, useToast } from './components';

/** A table that loads a (paged) list from the API. `path(page)` builds the URL. */
export function ApiTable<T>({ path, columns, emptyText, refreshKey, caption, transform }: {
  path: (page: number) => string; columns: Column<T>[]; emptyText?: string; refreshKey?: unknown; caption?: string;
  transform?: (raw: unknown) => T[];
}) {
  const { api } = useAuth();
  const [page, setPage] = useState(0);
  const url = path(page);
  const { data, error, loading, reload } = useAsync(async () => {
    const raw = await api.get<unknown>(url);
    if (transform) { const items = transform(raw); return { items, page: 0, totalPages: 1, totalElements: items.length }; }
    return normalizePage<T>(raw);
  }, [url, refreshKey]);
  return (
    <DataTable columns={columns} rows={data?.items} loading={loading} error={error} onRetry={reload} emptyText={emptyText}
      page={data?.page ?? page} totalPages={data?.totalPages} onPage={setPage} caption={caption} />
  );
}

/** A button that asks for a reason, then runs a change. */
export function ActionButton({ label, title, description, confirmLabel, danger, small = true, run, onDone, children, disabled }: {
  label: string; title?: string; description?: React.ReactNode; confirmLabel?: string; danger?: boolean; small?: boolean;
  run: (reason: string) => Promise<unknown>; onDone?: () => void; children?: React.ReactNode; disabled?: boolean;
}) {
  const [open, setOpen] = useState(false);
  const toast = useToast();
  return (
    <>
      <button className={'btn' + (small ? ' btn-sm' : '') + (danger ? ' btn-danger' : '')} disabled={disabled} onClick={() => setOpen(true)}>{label}</button>
      {open && (
        <ReasonDialog title={title ?? label} description={description} confirmLabel={confirmLabel ?? label} danger={danger}
          onCancel={() => setOpen(false)}
          onConfirm={async (reason) => { await run(reason); setOpen(false); toast('Saved'); onDone?.(); }}>
          {children}
        </ReasonDialog>
      )}
    </>
  );
}

/** A button without a reason prompt (for harmless actions). */
export function RunButton({ label, run, onDone, danger, primary, disabled }: { label: string; run: () => Promise<unknown>; onDone?: () => void; danger?: boolean; primary?: boolean; disabled?: boolean }) {
  const [busy, setBusy] = useState(false);
  const toast = useToast();
  return (
    <button className={'btn btn-sm' + (danger ? ' btn-danger' : '') + (primary ? ' btn-primary' : '')} disabled={busy || disabled}
      onClick={async () => { setBusy(true); try { await run(); toast('Done'); onDone?.(); } catch (e) { toast(errorText(e), true); } finally { setBusy(false); } }}>
      {busy ? '…' : label}
    </button>
  );
}

// ---------- schema-driven form ----------
export type FieldType = 'text' | 'number' | 'select' | 'checkbox' | 'textarea' | 'date' | 'datetime' | 'time' | 'image' | 'video';
export interface FormField {
  name: string; label: string; type?: FieldType; required?: boolean; hint?: string;
  options?: { value: string; label: string }[]; searchable?: boolean; min?: number; max?: number; step?: string; pattern?: RegExp; patternMessage?: string;
  /** type 'image': sends the chosen photo and returns its address (shown in the box and as a preview). */
  upload?: (file: File) => Promise<string>;
  /** type 'image': turns a saved address into one the browser can open (server paths get the API address). */
  preview?: (url: string) => string;
}

/** YouTube video id from a youtube.com / youtu.be link, or null (same rule as the server). */
export function youtubeId(url?: string | null): string | null {
  const m = /^https?:\/\/(?:www\.|m\.|music\.)?(?:youtube\.com\/(?:watch\?(?:[^\s#]*&)?v=|shorts\/|embed\/|live\/)|youtube-nocookie\.com\/embed\/|youtu\.be\/)([A-Za-z0-9_-]{11})(?:[?&#/]\S*)?$/i.exec((url ?? '').trim());
  return m ? m[1] : null;
}
export type FormValues = Record<string, string | boolean>;

export function validate(fields: FormField[], values: FormValues): Record<string, string> {
  const errs: Record<string, string> = {};
  for (const f of fields) {
    const v = values[f.name];
    if (f.type === 'checkbox') continue;
    const s = v === undefined || v === null ? '' : String(v).trim();
    if (f.required && !s) { errs[f.name] = f.label + ' is required'; continue; }
    if (!s) continue;
    if (f.type === 'number') {
      const n = Number(s);
      if (isNaN(n)) errs[f.name] = 'Enter a number';
      else if (f.min !== undefined && n < f.min) errs[f.name] = 'Must be at least ' + f.min;
      else if (f.max !== undefined && n > f.max) errs[f.name] = 'Must be at most ' + f.max;
    }
    if (f.pattern && !f.pattern.test(s)) errs[f.name] = f.patternMessage ?? 'Invalid value';
  }
  return errs;
}

/** Converts form strings to JSON values (numbers, booleans, empty → null). */
export function toPayload(fields: FormField[], values: FormValues): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const f of fields) {
    const v = values[f.name];
    if (f.type === 'checkbox') { out[f.name] = !!v; continue; }
    const s = v === undefined ? '' : String(v).trim();
    if (!s) { out[f.name] = null; continue; }
    if (f.type === 'number') out[f.name] = Number(s);
    else if (f.type === 'datetime') out[f.name] = new Date(s).toISOString();
    else out[f.name] = s;
  }
  return out;
}

export function FormFields({ fields, values, setValues, errors }: { fields: FormField[]; values: FormValues; setValues: (v: FormValues) => void; errors: Record<string, string> }) {
  const set = (k: string, v: string | boolean) => setValues({ ...values, [k]: v });
  return (
    <div className="form-grid">
      {fields.map((f) => {
        const v = values[f.name];
        const label = f.label + (f.required ? ' *' : '');
        if (f.type === 'checkbox') return <div key={f.name} className="field" style={{ justifyContent: 'flex-end' }}><Check label={f.label} checked={!!v} onChange={(c) => set(f.name, c)} /></div>;
        if (f.type === 'select' && f.searchable) return <SearchSelect key={f.name} label={label} value={String(v ?? '')} onChange={(x) => set(f.name, x)} options={f.options ?? []} placeholder="Type to search…" error={errors[f.name]} hint={f.hint} />;
        if (f.type === 'select') return <SelectField key={f.name} label={label} value={String(v ?? '')} onChange={(x) => set(f.name, x)} options={[{ value: '', label: '— choose —' }, ...(f.options ?? [])]} error={errors[f.name]} hint={f.hint} />;
        if (f.type === 'textarea') return <div key={f.name} style={{ gridColumn: '1 / -1' }}><TextArea label={label} value={String(v ?? '')} onChange={(x) => set(f.name, x)} error={errors[f.name]} hint={f.hint} /></div>;
        if (f.type === 'image') return <ImageField key={f.name} field={f} label={label} value={String(v ?? '')} onChange={(x) => set(f.name, x)} error={errors[f.name]} />;
        if (f.type === 'video') return <ImageField key={f.name} video field={f} label={label} value={String(v ?? '')} onChange={(x) => set(f.name, x)} error={errors[f.name]} />;
        const t = f.type === 'datetime' ? 'datetime-local' : f.type ?? 'text';
        return <TextField key={f.name} label={label} type={t} value={String(v ?? '')} onChange={(x) => set(f.name, x)} error={errors[f.name]} hint={f.hint} min={f.min} max={f.max} step={f.step} />;
      })}
    </div>
  );
}

/** Photo (or video) address box with an "Upload photo" / "Upload video" button and a small preview. */
function ImageField({ field, label, value, onChange, error, video }: { field: FormField; label: string; value: string; onChange: (v: string) => void; error?: string; video?: boolean }) {
  const [busy, setBusy] = useState(false);
  const [upErr, setUpErr] = useState('');
  const pick = async (file?: File) => {
    if (!file || !field.upload) return;
    setBusy(true);
    setUpErr('');
    try { onChange(await field.upload(file)); } catch (e) { setUpErr(errorText(e)); } finally { setBusy(false); }
  };
  const src = value ? (field.preview ? field.preview(value) : value) : '';
  const yt = video ? youtubeId(value) : null;
  const previewStyle = { width: 160, height: 66, objectFit: 'cover' as const, borderRadius: 8, border: '1px solid var(--border, #ddd)' };
  return (
    <div style={{ gridColumn: '1 / -1' }} className="stack">
      <TextField label={label} value={value} onChange={onChange} error={error || upErr} hint={field.hint} />
      <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
        {field.upload && (
          <label className="btn btn-sm" aria-busy={busy}>
            {busy ? 'Uploading…' : video ? 'Upload video (MP4)' : 'Upload photo'}
            <input type="file" accept={video ? 'video/mp4' : 'image/jpeg,image/png'} style={{ display: 'none' }} aria-label={video ? 'Upload video' : 'Upload photo'} disabled={busy}
              onChange={(e) => { void pick(e.target.files?.[0]); e.target.value = ''; }} />
          </label>
        )}
        {video && value && <button type="button" className="btn btn-sm" onClick={() => onChange('')}>Remove video</button>}
        {src && !video && <img src={src} alt="Preview" style={previewStyle} />}
        {video && yt && <img src={`https://i.ytimg.com/vi/${yt}/hqdefault.jpg`} alt="YouTube video" style={previewStyle} />}
        {video && !yt && /\.mp4$/i.test(value) && <video src={src} muted loop autoPlay playsInline preload="metadata" aria-label="Video preview" style={previewStyle} />}
      </div>
    </div>
  );
}

/** Modal form. If `reason` is true, a reason is required and passed to submit. */
export function FormModal({ title, fields, initial, submitLabel = 'Save', reason, onClose, onSubmit }: {
  title: string; fields: FormField[]; initial?: FormValues; submitLabel?: string; reason?: boolean;
  onClose: () => void; onSubmit: (payload: Record<string, unknown>, reason: string) => Promise<unknown>;
}) {
  const [values, setValues] = useState<FormValues>(initial ?? {});
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [why, setWhy] = useState('');
  const [busy, setBusy] = useState(false);
  const [formErr, setFormErr] = useState('');
  const toast = useToast();
  const submit = async () => {
    const errs = validate(fields, values);
    if (reason && why.trim().length < 3) errs.__reason = 'Please write a reason (at least 3 characters)';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setBusy(true);
    setFormErr('');
    try { await onSubmit(toPayload(fields, values), why.trim()); toast('Saved'); onClose(); }
    catch (e) { setFormErr(errorText(e)); }
    finally { setBusy(false); }
  };
  return (
    <Modal title={title} onClose={onClose} footer={<>
      <button className="btn" onClick={onClose} disabled={busy}>Cancel</button>
      <button className="btn btn-primary" onClick={submit} disabled={busy}>{busy ? 'Saving…' : submitLabel}</button>
    </>}>
      <div className="stack">
        {formErr && <div className="alert alert-bad" role="alert">{formErr}</div>}
        <FormFields fields={fields} values={values} setValues={setValues} errors={errors} />
        {reason && <TextArea label="Reason (required)" value={why} onChange={setWhy} error={errors.__reason} hint="Saved in the audit log." />}
      </div>
    </Modal>
  );
}

/** Button that opens a FormModal. */
export function FormButton(props: Omit<Parameters<typeof FormModal>[0], 'onClose'> & { label: string; primary?: boolean; small?: boolean; onDone?: () => void }) {
  const [open, setOpen] = useState(false);
  const { label, primary, small, onDone, onSubmit, ...rest } = props;
  return (
    <>
      <button className={'btn' + (primary ? ' btn-primary' : '') + (small ? ' btn-sm' : '')} onClick={() => setOpen(true)}>{label}</button>
      {open && <FormModal {...rest} onClose={() => setOpen(false)} onSubmit={async (p, r) => { await onSubmit(p, r); onDone?.(); }} />}
    </>
  );
}

/**
 * A date-time from the API as the value of a datetime-local input, in the browser's local time.
 * The API sends instants in UTC ("2026-12-20T04:30:00Z"); cutting that string would show 04:30 as local
 * time, and every save would move the date back by the time-zone offset (5h30m in India).
 * A value without a zone is already local and is only shortened.
 */
export function toLocalInput(v: string): string {
  if (!/(Z|[+-]\d{2}:?\d{2})$/i.test(v.trim())) return v.slice(0, 16);
  const d = new Date(v);
  if (Number.isNaN(d.getTime())) return v.slice(0, 16);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

/** Turns an object into form values (for edit forms). */
export function toValues(obj: Record<string, unknown> | undefined, fields: FormField[]): FormValues {
  const out: FormValues = {};
  if (!obj) return out;
  for (const f of fields) {
    const v = obj[f.name];
    if (v === null || v === undefined) continue;
    if (f.type === 'checkbox') out[f.name] = !!v;
    else if (f.type === 'datetime' && typeof v === 'string') out[f.name] = toLocalInput(v);
    else out[f.name] = String(v);
  }
  return out;
}
