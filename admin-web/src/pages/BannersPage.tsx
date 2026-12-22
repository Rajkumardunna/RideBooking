import { useAuth } from '../lib/auth';
import { BoolBadge, DataTable, ErrorState, LoadingState, PageHeader, dateTime, useAsync } from '../ui/components';
import { ActionButton, FormButton, FormField, toValues } from '../ui/resource';

/** Banner ad shown on the customer app home and the customer website home (Super Admin only). */
export interface Banner {
  id: number; title: string; subtitle?: string | null; buttonLabel?: string | null; imageUrl: string; videoUrl?: string | null; viewCount?: number; advertiserAdId?: number | null; linkUrl?: string | null; advertiser?: string | null; cityId?: number | null;
  service: string; sortOrder: number; validFrom: string; validTo: string; active: boolean; clickCount: number;
}

/** https://… or a photo uploaded with the Upload photo button. */
export const BANNER_IMAGE = /^(https?:\/\/\S+|\/api\/public\/ad-images\/[a-f0-9]{32}\.(jpg|png))$/i;
/** Empty, an uploaded MP4, or a YouTube link. */
export const BANNER_VIDEO = /^(\/api\/public\/ad-videos\/[a-f0-9]{32}\.mp4|https?:\/\/(www\.|m\.)?(youtube\.com|youtu\.be|youtube-nocookie\.com)\/\S+)$/i;
/** https://…, tel:+91…, or a page of the customer site. */
export const BANNER_LINK = /^(https?:\/\/\S+|tel:\+?\d{6,15}|\/\S*)$/i;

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
    subtitle: p.subtitle ?? '',
    buttonLabel: p.buttonLabel ?? '',
    videoUrl: p.videoUrl ?? '',
    reason,
  };
}

const MASTER_KEY = 'ads.banners_enabled';
type AdSettings = ReturnType<typeof useAsync<{ key: string; value: string }[]>>;

/** One switch for all ads (setting ads.banners_enabled). Each banner keeps its own Active setting. */
function AllAdsSwitch({ settings }: { settings: AdSettings }) {
  const { api } = useAuth();
  const { data, error, loading, reload } = settings;
  if (error) return <div className="card" style={{ marginBottom: 16 }}><ErrorState error={error} onRetry={reload} /></div>;
  const setting = data?.find((s) => s.key === MASTER_KEY);
  if (!setting) return loading ? <div className="card" style={{ marginBottom: 16 }}><LoadingState /></div> : null;
  const on = setting.value === 'true';
  return (
    <section className="card" style={{ marginBottom: 16 }} aria-label="All ads switch">
      <div className="card-head filters">
        <div style={{ flex: 1, minWidth: 220 }}>
          <b>All ads</b> <BoolBadge value={on} yes="ON" no="OFF" />
          <div className="small muted">{on
            ? 'Live banners show on the app home and website home.'
            : 'No ad shows on the app or website now. Banners below keep their own settings and come back when you turn this on.'}</div>
        </div>
        <ActionButton small={false} danger={on} label={on ? 'Turn off all ads' : 'Turn on all ads'}
          description={on
            ? 'Hides every ad at once: the top banner and the Offers row, on the app and website. Banners are not changed. Paid ads are hidden too and their end dates do not move. To stop new ad sales as well, turn off "Promote my business" in Ad plans.'
            : 'Shows the ads again. Only banners that are Active and inside their dates will show.'}
          run={(reason) => api.put(`/api/admin/settings/${MASTER_KEY}`, { value: String(!on), reason })} onDone={reload} />
      </div>
    </section>
  );
}

export function BannersPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<Banner[]>('/api/admin/banners'), []);
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities').catch(() => [] as { id: number; name: string }[]), []);
  const settings: AdSettings = useAsync(() => api.get<{ key: string; value: string }[]>('/api/admin/settings?category=ADS'), []);
  const allOff = settings.data?.find((s) => s.key === MASTER_KEY)?.value === 'false';
  const cityName = (id?: number | null) => (id == null ? 'All cities' : cities?.find((c) => c.id === id)?.name ?? `City #${id}`);
  const fields: FormField[] = [
    { name: 'imageUrl', label: 'Image address (photo)', type: 'image', required: true, pattern: BANNER_IMAGE, patternMessage: 'Upload a photo, or paste a link starting with https://',
      upload: (f) => api.upload<{ url: string }>('/api/ads/images', f).then((r) => r.url), preview: (u) => api.abs(u),
      hint: 'The photo shown in the ad. Press Upload photo, or paste the photo link (must start with https://). Wide photo, 1200 × 500 looks best (JPG/PNG, max 2 MB).' },
    { name: 'videoUrl', label: 'Video (optional)', type: 'video', pattern: BANNER_VIDEO, patternMessage: 'Upload an MP4, or paste a YouTube link (https://youtu.be/…)',
      upload: (f) => api.upload<{ url: string }>('/api/ads/videos', f).then((r) => r.url), preview: (u) => api.abs(u),
      hint: 'Plays without sound on the app and website; the photo shows until it loads. Paste a YouTube link (free for our server), or upload a short MP4 (size and seconds limits are in Ad plans > Video settings). Empty = photo only.' },
    { name: 'title', label: 'Title', required: true,
      hint: 'Big text on the ad. Example: shop name, or "Sankranthi offer 10% off".' },
    { name: 'subtitle', label: 'One-line text (optional)',
      hint: 'Small text under the title. Keep it to one short line.' },
    { name: 'linkUrl', label: 'Opens when tapped (optional)', pattern: BANNER_LINK, patternMessage: 'https://…, tel:+91… or a page like /bus/search',
      hint: 'What opens when a customer taps the ad: a website (https://…), WhatsApp (https://wa.me/919876543210), a phone call (tel:+919876543210), a Google Maps link, or a page like /bus/search. Empty = nothing opens.' },
    { name: 'buttonLabel', label: 'Button word (optional)',
      hint: 'Word on the card button, e.g. Book now, Order now, Call now. Empty = View.' },
    { name: 'validFrom', label: 'Starts', type: 'datetime', required: true,
      hint: 'From this date and time the ad shows.' },
    { name: 'validTo', label: 'Ends', type: 'datetime', required: true,
      hint: 'After this, the ad hides by itself.' },
    { name: 'sortOrder', label: 'Order', type: 'number', min: 0, max: 999,
      hint: 'Position in the list. 1 = first (the top banner). Small number shows first. Paid ads from "Promote my business" use 100.' },
    { name: 'cityId', label: 'City', type: 'select', searchable: true, options: (cities ?? []).map((c) => ({ value: String(c.id), label: c.name })),
      hint: 'Show only in this city (people within 50 km). Empty = all cities.' },
    { name: 'service', label: 'Service', type: 'select', required: true, options: BANNER_SERVICES,
      hint: 'All services, or only where Bus / LocalRide / FriendlyRide is on. Hidden where that service is turned off.' },
    { name: 'active', label: 'Active (ON = ad can show; OFF = hidden, kept for later)', type: 'checkbox' },
    { name: 'advertiser', label: 'Advertiser',
      hint: 'Who gave this ad (name + phone). Only admins see this; it is for your records and billing.' },
  ];
  return (
    <>
      <PageHeader title="Banner Ads" subtitle="Ads on the customer app home and website home: the first one (Order 1) is the big top banner, all of them show in the Offers row. Every box in the form says in simple words what to type."
        actions={<FormButton label="Add banner" primary title="Add banner" fields={fields} reason initial={{ active: true, service: 'ALL', sortOrder: '1' }}
          onSubmit={(p, r) => api.post('/api/admin/banners', bannerPayload(p, r))} onDone={reload} />} />
      <AllAdsSwitch settings={settings} />
      <div className="card">
        <DataTable<Banner> rows={data} loading={loading} error={error} onRetry={reload} rowKey={(b) => b.id} caption="Banner ads" emptyText="No banners yet"
          columns={[
            { key: 'img', header: 'Banner', render: (b) => (
              <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                <img src={api.abs(b.imageUrl)} alt="" loading="lazy" style={{ width: 96, height: 40, objectFit: 'cover', borderRadius: 6, background: 'var(--surface-2, #eee)' }} />
                <div><b>{b.title}</b>{b.subtitle && <div className="small">{b.subtitle}</div>}{b.advertiser && <div className="small muted">{b.advertiser}</div>}
                  {b.advertiserAdId != null && <span className="badge">Paid ad</span>}
                  {b.videoUrl && <span className="badge">▶ Video</span>}</div>
              </div>) },
            { key: 'where', header: 'Shown to', render: (b) => `${cityName(b.cityId)} · ${BANNER_SERVICES.find((s) => s.value === b.service)?.label ?? b.service}` },
            { key: 'dates', header: 'Dates', render: (b) => `${dateTime(b.validFrom)} – ${dateTime(b.validTo)}` },
            { key: 'state', header: 'Status', render: (b) => { const s = bannerState(b); return s === 'Live' ? (allOff ? <span className="badge badge-warn">Hidden (all ads off)</span> : <BoolBadge value />) : <span className="badge">{s}</span>; } },
            { key: 'clicks', header: 'Views / taps', render: (b) => `${b.viewCount ?? 0} / ${b.clickCount}` },
            { key: 'act', header: '', render: (b) => <FormButton label="Edit" small title={'Edit ' + b.title} fields={fields} reason
              initial={toValues(b as unknown as Record<string, unknown>, fields)} onSubmit={(p, r) => api.put(`/api/admin/banners/${b.id}`, bannerPayload(p, r))} onDone={reload} /> },
          ]} />
      </div>
    </>
  );
}
