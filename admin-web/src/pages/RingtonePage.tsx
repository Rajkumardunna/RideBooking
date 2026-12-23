import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { DataTable, PageHeader, ReasonDialog, TextField, errorText, useAsync, useToast } from '../ui/components';
import { Setting, SettingDialog } from './SystemPages';

export interface Ringtone { tone: string; name: string; builtIn: boolean; id?: number; url?: string; sizeBytes?: number; createdAt?: string }
interface RingtoneList { current: string; maxMb: number; items: Ringtone[] }

/** Where to listen: uploaded files come from the server, built-in ones from public/ringtones; the phone's own has none. */
export function ringtoneSound(r: Ringtone, abs: (path: string) => string): string | null {
  if (r.url) return abs(r.url);
  return r.tone === 'PHONE' ? null : `/ringtones/${r.tone.toLowerCase()}.mp3`;
}

const RING_SETTINGS: { key: string; label: string }[] = [
  { key: 'localride.ring.volume', label: 'Volume' },
  { key: 'localride.ring.vibrate', label: 'Vibrate' },
  { key: 'localride.ring.full_screen', label: 'Open on the locked screen' },
  { key: 'localride.ring.upload_max_mb', label: 'Largest upload (MB)' },
];

/** Super Admin: the ringtone every driver hears for a new ride request. */
export function RingtonePage() {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, loading, reload } = useAsync(() => api.get<RingtoneList>('/api/admin/ringtones'), []);
  const settings = useAsync(() => api.get<Setting[]>('/api/admin/settings'), []);
  const [choose, setChoose] = useState<Ringtone | null>(null);
  const [remove, setRemove] = useState<Ringtone | null>(null);
  const [edit, setEdit] = useState<Setting | null>(null);
  const [name, setName] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);

  const upload = async (file?: File) => {
    if (!file) return;
    // No name typed: use the file's name.
    const title = (name.trim() || file.name.replace(/\.[^.]+$/, '')).slice(0, 60);
    if (data && file.size > data.maxMb * 1024 * 1024) { setErr(`Sound file is too large (max ${data.maxMb} MB)`); return; }
    setBusy(true);
    setErr('');
    try {
      await api.upload('/api/admin/ringtones?name=' + encodeURIComponent(title), file);
      setName('');
      toast('Ringtone uploaded. Listen to it, then press Use for drivers.');
      reload();
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };

  return (
    <>
      <PageHeader title="Driver ringtone" subtitle="Rings on the driver phone like a call when a new ride request comes, until the driver accepts or rejects or the time ends. A change works from the next request, without a new app." />
      <div className="card">
        <div className="card-head filters">
          <TextField label="Name for your ringtone" value={name} onChange={setName} placeholder="My ringtone" error={err}
            hint={`MP3, M4A, OGG or WAV, max ${data?.maxMb ?? 2} MB. A loud sound of 5 to 30 seconds works best; it repeats.`} />
          <label className="btn btn-primary" aria-busy={busy}>
            {busy ? 'Uploading…' : 'Upload ringtone'}
            <input type="file" accept=".mp3,.m4a,.ogg,.wav,audio/*" style={{ display: 'none' }} aria-label="Upload ringtone" disabled={busy}
              onChange={(e) => { void upload(e.target.files?.[0]); e.target.value = ''; }} />
          </label>
        </div>
        <DataTable<Ringtone> rows={data?.items ?? []} loading={loading} error={error} onRetry={reload} caption="Ringtones" rowKey={(r) => r.tone}
          columns={[
            { key: 'name', header: 'Ringtone', render: (r) => <><strong>{r.name}</strong><div className="small muted">{r.builtIn ? 'Built in' : 'Uploaded'}</div></> },
            { key: 'listen', header: 'Listen', render: (r) => {
              const src = ringtoneSound(r, (p) => api.abs(p));
              return src ? <audio controls preload="none" src={src} aria-label={'Listen to ' + r.name} /> : <span className="small muted">Different on each phone</span>;
            } },
            { key: 'act', header: '', render: (r) => r.tone === data?.current
              ? <span className="badge badge-ok">Drivers hear this</span>
              : <><button className="btn btn-sm" onClick={() => setChoose(r)}>Use for drivers</button>{' '}
                {!r.builtIn && <button className="btn btn-sm btn-danger" onClick={() => setRemove(r)}>Delete</button>}</> },
          ]} />
      </div>
      <div className="card">
        <div className="card-head"><strong>How it rings</strong></div>
        <DataTable<Setting> caption="Ring settings" loading={settings.loading} error={settings.error} onRetry={settings.reload} rowKey={(s) => s.key}
          rows={RING_SETTINGS.flatMap((r) => (settings.data ?? []).filter((s) => s.key === r.key))}
          columns={[
            { key: 'key', header: 'Setting', render: (s) => <><strong>{RING_SETTINGS.find((r) => r.key === s.key)?.label}</strong><div className="small muted">{s.description}</div></> },
            { key: 'value', header: 'Value', render: (s) => <span className="mono">{s.value}</span> },
            { key: 'act', header: '', render: (s) => <button className="btn btn-sm" onClick={() => setEdit(s)}>Change</button> },
          ]} />
      </div>
      {choose && <ReasonDialog title={'Use "' + choose.name + '" for all drivers?'} confirmLabel="Use for drivers" onCancel={() => setChoose(null)}
        onConfirm={async (reason) => { await api.put('/api/admin/ringtones/current', { tone: choose.tone, reason }); setChoose(null); toast('Driver ringtone changed'); reload(); }} />}
      {remove && <ReasonDialog title={'Delete "' + remove.name + '"?'} danger confirmLabel="Delete" initialReason="Not needed" onCancel={() => setRemove(null)}
        onConfirm={async () => { await api.del('/api/admin/ringtones/' + remove.id); setRemove(null); toast('Ringtone deleted'); reload(); }} />}
      {edit && <SettingDialog setting={edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); settings.reload(); reload(); }} />}
    </>
  );
}
