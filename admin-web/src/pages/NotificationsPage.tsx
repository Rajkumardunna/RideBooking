import { useState } from 'react';
import { useAuth, useCan } from '../lib/auth';
import { SUPER } from '../nav';
import { DataTable, PageHeader, StatusBadge, Tabs, dateTime, useAsync } from '../ui/components';
import { ApiTable, FormButton, FormField, toValues } from '../ui/resource';

interface Template { id: number; code: string; channel: string; languageCode: string; title: string; body: string; active: boolean }
interface Notif { id: number; userId: number; code: string; channel: string; title: string; status: string; provider?: string; failureReason?: string; createdAt: string; sentAt?: string }

const fields: FormField[] = [
  { name: 'code', label: 'Code', required: true, hint: 'e.g. BOOKING_CONFIRMED' },
  { name: 'channel', label: 'Channel', type: 'select', required: true, options: ['IN_APP', 'PUSH', 'SMS', 'EMAIL'].map((c) => ({ value: c, label: c })) },
  { name: 'languageCode', label: 'Language', type: 'select', required: true, options: [{ value: 'en', label: 'English' }, { value: 'te', label: 'Telugu' }, { value: 'hi', label: 'Hindi' }] },
  { name: 'title', label: 'Title', required: true },
  { name: 'body', label: 'Message', type: 'textarea', required: true, hint: 'Placeholders like {bookingRef} are filled in automatically.' },
  { name: 'active', label: 'Active', type: 'checkbox' },
];

export function NotificationsPage() {
  const { api } = useAuth();
  const canEdit = useCan(SUPER);
  const [tab, setTab] = useState<'templates' | 'log'>('templates');
  const { data, error, loading, reload } = useAsync(() => api.get<Template[]>('/api/admin/notification-templates'), []);
  return (
    <>
      <PageHeader title="Notifications" subtitle="Language-wise message templates and delivery tracking. In testing, SMS/push/email are only written to the server log (provider LOG_TEST)."
        actions={canEdit && tab === 'templates' && <FormButton label="Add template" primary title="Add template" fields={fields} initial={{ active: true, channel: 'IN_APP', languageCode: 'en' }} reason
          onSubmit={(p, reason) => api.post('/api/admin/notification-templates', { ...p, reason })} onDone={reload} />} />
      <Tabs value={tab} onChange={setTab} tabs={[{ id: 'templates', label: 'Templates' }, { id: 'log', label: 'Delivery log' }]} />
      <div className="card">
        {tab === 'templates' ? (
          <DataTable<Template> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(t) => t.id}
            columns={[
              { key: 'code', header: 'Code', render: (t) => <span className="mono">{t.code}</span> },
              { key: 'channel', header: 'Channel', render: (t) => <span className="badge">{t.channel}</span> },
              { key: 'languageCode', header: 'Lang' },
              { key: 'title', header: 'Title' },
              { key: 'body', header: 'Message', render: (t) => <span className="small">{t.body}</span> },
              { key: 'active', header: 'Active', render: (t) => <StatusBadge value={t.active ? 'ACTIVE' : 'OFF'} /> },
              { key: 'act', header: '', render: (t) => canEdit && <FormButton label="Edit" small title={'Edit ' + t.code} fields={fields}
                initial={toValues(t as unknown as Record<string, unknown>, fields)} reason
                onSubmit={(p, reason) => api.put('/api/admin/notification-templates/' + t.id, { ...p, reason })} onDone={reload} /> },
            ]} />
        ) : (
          <ApiTable<Notif> path={(page) => '/api/admin/notifications?page=' + page} columns={[
            { key: 'createdAt', header: 'Time', render: (n) => dateTime(n.createdAt) },
            { key: 'userId', header: 'User' },
            { key: 'code', header: 'Code', render: (n) => <span className="mono">{n.code}</span> },
            { key: 'channel', header: 'Channel' },
            { key: 'title', header: 'Title' },
            { key: 'provider', header: 'Provider', render: (n) => n.provider === 'LOG_TEST' ? <span className="badge badge-warn">LOG_TEST (not really sent)</span> : n.provider },
            { key: 'status', header: 'Status', render: (n) => <><StatusBadge value={n.status} />{n.failureReason && <div className="small muted">{n.failureReason}</div>}</> },
          ]} />
        )}
      </div>
    </>
  );
}
