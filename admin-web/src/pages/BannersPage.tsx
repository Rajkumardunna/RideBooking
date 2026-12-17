import { useAuth } from '../lib/auth';
import { BoolBadge, DataTable, PageHeader, dateTime, useAsync } from '../ui/components';
import { FormButton, FormField, toValues } from '../ui/resource';

/** Banner ad shown on the customer app home and the customer website home (Super Admin only). */
export interface Banner {
  id: number; title: string; imageUrl: string; linkUrl?: string | null; advertiser?: string | null; cityId?: number | null;
  service: string; sortOrder: number; validFrom: string; validTo: string; active: boolean; clickCount: number;
}

export const BANNER_SERVICES = [
  { value: 'ALL', label: 'All services' },
  { value: 'BUS', label: 'BookTheBus' },
  { value: 'LOCAL_RIDE', label: 'LocalRide' },
  { value: 'FRIENDLY_RIDE', label: 'FriendlyRide' },
];

/** Live = active and now inside the dates; otherwise why not. */
export function bannerState(b: Banner, now = new Date()): 'Live' | 'Scheduled' | 'Ended' | 'Off' {
  if (!b.active) return 'Off';
  if (now < new Date(b.validFrom)) return 'Scheduled';
  if (now >= new Date(b.validTo)) return 'Ended';
  return 'Live';
}

/** Payload for the API: empty city = all cities; empty link/advertiser clears them. */
export function bannerPayload(p: Record<string, unknown>, reason: string) {
  return {
    ...p,
    cityId: p.cityId == null || p.cityId === '' ? null : Number(p.cityId),
    service: p.service ?? 'ALL',
    sortOrder: p.sortOrder == null ? 0 : Number(p.sortOrder),
    linkUrl: p.linkUrl ?? '',
    advertiser: p.advertiser ?? '',
    reason,
  };
}

export function BannersPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<Banner[]>('/api/admin/banners'), []);
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities').catch(() => [] as { id: number; name: string }[]), []);
  const cityName = (id?: number | null) => (id == null ? 'All cities' : cities?.find((c) => c.id === id)?.name ?? `City #${id}`);
  const fields: FormField[] = [
    { name: 'title', label: 'Title (shown on the banner)', required: true },
    { name: 'imageUrl', label: 'Image address', required: true, pattern: /^https?:\/\/\S+$/i, patternMessage: 'Starts with https://',
      hint: 'Wide picture, about 1200 × 500 px (JPG/PNG/WebP), already uploaded somewhere public.' },
    { name: 'linkUrl', label: 'Opens when tapped (optional)', pattern: /^(https?:\/\/\S+|\/\S*)$/i, patternMessage: 'https://… or a page like /bus/search',
      hint: 'A website (https://…) or a page of the customer site, e.g. /bus/search or /ride.' },
    { name: 'advertiser', label: 'Advertiser (for your records)' },
    { name: 'cityId', label: 'City', type: 'select', searchable: true, options: (cities ?? []).map((c) => ({ value: String(c.id), label: c.name })),
      hint: 'Empty = every city. A city banner shows to people within 50 km of it.' },
    { name: 'service', label: 'Service', type: 'select', required: true, options: BANNER_SERVICES,
      hint: 'Hidden where that service is turned off.' },
    { name: 'sortOrder', label: 'Order (small first)', type: 'number', min: 0, max: 999 },
    { name: 'validFrom', label: 'Show from', type: 'datetime', required: true },
    { name: 'validTo', label: 'Show until', type: 'datetime', required: true },
    { name: 'active', label: 'Active', type: 'checkbox' },
  ];
  return (
    <>
      <PageHeader title="Banner Ads" subtitle="Pictures that slide on the customer app home and the website home. Schedule them with dates; taps are counted for advertisers."
        actions={<FormButton label="Add banner" primary title="Add banner" fields={fields} reason initial={{ active: true, service: 'ALL', sortOrder: '0' }}
          onSubmit={(p, r) => api.post('/api/admin/banners', bannerPayload(p, r))} onDone={reload} />} />
      <div className="card">
        <DataTable<Banner> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(b) => b.id} caption="Banner ads" emptyText="No banners yet"
          columns={[
            { key: 'img', header: 'Banner', render: (b) => (
              <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                <img src={b.imageUrl} alt="" loading="lazy" style={{ width: 96, height: 40, objectFit: 'cover', borderRadius: 6, background: 'var(--surface-2, #eee)' }} />
                <div><b>{b.title}</b>{b.advertiser && <div className="small muted">{b.advertiser}</div>}</div>
              </div>) },
            { key: 'where', header: 'Shown to', render: (b) => `${cityName(b.cityId)} · ${BANNER_SERVICES.find((s) => s.value === b.service)?.label ?? b.service}` },
            { key: 'dates', header: 'Dates', render: (b) => `${dateTime(b.validFrom)} – ${dateTime(b.validTo)}` },
            { key: 'state', header: 'Status', render: (b) => { const s = bannerState(b); return s === 'Live' ? <BoolBadge value /> : <span className="badge">{s}</span>; } },
            { key: 'clicks', header: 'Taps', render: (b) => String(b.clickCount) },
            { key: 'act', header: '', render: (b) => <FormButton label="Edit" small title={'Edit ' + b.title} fields={fields} reason
              initial={toValues(b as unknown as Record<string, unknown>, fields)} onSubmit={(p, r) => api.put(`/api/admin/banners/${b.id}`, bannerPayload(p, r))} onDone={reload} /> },
          ]} />
      </div>
    </>
  );
}
