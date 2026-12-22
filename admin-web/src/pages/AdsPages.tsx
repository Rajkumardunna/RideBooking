import { useState } from 'react';
import { useAuth } from '../lib/auth';
import { BoolBadge, DataTable, PageHeader, ReasonDialog, Tabs, dateOnly, dateTime, errorText, money, useAsync, useToast } from '../ui/components';
import { FormButton, FormField, toValues, youtubeId } from '../ui/resource';

/** Ad plan that businesses buy on the customer website ("Promote my business"). */
export interface AdPlan { id: number; name: string; days: number; price: number; active: boolean; sortOrder: number; videoAllowed?: boolean }

/** A paid ad request from a business (see AdvertiserAdService on the server). */
export interface AdRequest {
  id: number; ref: string; status: string; businessName: string; contactPhone: string; title: string; subtitle?: string | null; imageUrl: string; videoUrl?: string | null;
  linkType: string; linkValue?: string | null; cityName?: string | null; planName: string; days: number; startDate: string; endDate: string;
  price: number; gstAmount: number; total: number; paymentStatus: string; paymentUtr?: string | null; paymentApp?: string | null; hasProof: boolean;
  paymentSubmittedAt?: string | null; paymentNote?: string | null; reviewStatus: string; rejectReason?: string | null; views: number; taps: number;
  createdAt: string; bannerId?: number | null; editCount?: number; editStatus?: string | null; editRejectReason?: string | null;
  pendingEdit?: PendingEdit | null;
}

/** A change the advertiser made to an approved ad (2nd edit or later) that waits for Admin. The old ad keeps showing. */
export interface PendingEdit {
  title: string; subtitle?: string | null; imageUrl: string; videoUrl?: string | null; linkType: string; linkValue?: string | null; cityName?: string | null;
  cityId?: number | null; startDate?: string | null; endDate?: string | null; requestedAt?: string | null;
}

interface Setting { key: string; value: string; valueType: string; description?: string }

/** Simple words for each status the server sends. */
export const AD_STATUS: Record<string, string> = {
  AWAITING_PAYMENT: 'Not paid yet',
  PAYMENT_CHECK: 'Check money',
  PAYMENT_NOT_FOUND: 'Money not found',
  WAITING_APPROVAL: 'Waiting for approval',
  SCHEDULED: 'Approved, starts later',
  LIVE: 'Live',
  ENDED: 'Ended',
  STOPPED: 'Stopped (banner off)',
  REJECTED: 'Rejected',
};

const PAYMENT: Record<string, string> = {
  UNPAID: 'Not paid', SUBMITTED: 'Advertiser says paid', CONFIRMED: 'Money confirmed', PAY_REJECTED: 'Money not found',
  REFUND_DUE: 'Refund due', REFUNDED: 'Refunded',
};

const TAP: Record<string, string> = { NONE: 'Nothing', WHATSAPP: 'WhatsApp', CALL: 'Call', WEBSITE: 'Website', MAPS: 'Google Maps' };

/** Which buttons a request gets. */
export function adActions(a: Pick<AdRequest, 'paymentStatus' | 'reviewStatus'> & { editStatus?: string | null }) {
  const pending = a.reviewStatus === 'PENDING';
  return {
    approveEdit: a.editStatus === 'PENDING',
    rejectEdit: a.editStatus === 'PENDING',
    confirmMoney: pending && ['SUBMITTED', 'UNPAID', 'PAY_REJECTED'].includes(a.paymentStatus),
    moneyNotFound: pending && ['SUBMITTED', 'UNPAID'].includes(a.paymentStatus),
    approve: pending && a.paymentStatus === 'CONFIRMED',
    reject: pending,
    refunded: a.paymentStatus === 'REFUND_DUE',
  };
}

const SETTING_LABELS: Record<string, { label: string; hint: string }> = {
  'ads.banners_enabled': { label: 'All banner ads', hint: 'true = live ads show on the app and website. false = no ad shows anywhere. Same switch as "Turn off all ads" on the Banner Ads page.' },
  'ads.self_serve_enabled': { label: '"Promote my business" is open', hint: 'true = businesses can buy ads on the customer website. false = the page says advertising is closed.' },
  'ads.upi_id': { label: 'UPI ID that receives the money', hint: 'Example yourname@ybl. Advertisers pay straight to this UPI ID (no gateway, no fee). - = not set: nobody can pay yet.' },
  'ads.upi_name': { label: 'Name shown in the UPI app', hint: 'As in your bank account. - = RideBooking.' },
  'ads.gst_enabled': { label: 'Add GST on ads', hint: 'false = no GST line (default). true = GST % below is added to the plan price.' },
  'ads.gst_percent': { label: 'GST %', hint: 'Only used when "Add GST on ads" is true. Usually 18.' },
  'ads.example_title': { label: 'Example ad: title', hint: 'Shown in the example ad and as the grey sample text inside the Title box on "Promote my business". Other words of that page: Website content > Promote my business.' },
  'ads.example_line': { label: 'Example ad: one line', hint: 'Small text under the example title, and the grey sample text inside the One line box.' },
  'ads.example_tap': { label: 'Example ad: tap opens', hint: 'Shown in the tips, like WhatsApp or Call.' },
  'ads.example_image': { label: 'Example ad: photo', hint: 'Press Upload photo to use your own (wide photo, 1200 × 600, JPG/PNG, max 2 MB), or paste a link starting with https://. - = the built-in shop drawing.' },
  'ads.video_enabled': { label: 'Video ads', hint: 'true = ads can have a video (plays without sound). false = every ad shows only its photo; no video plays anywhere.' },
  'ads.video_upload_enabled': { label: 'Video upload (MP4)', hint: 'true = advertisers can upload a short MP4. false = no new uploads and uploaded videos stop playing (saves server data). YouTube links still play.' },
  'ads.video_youtube_enabled': { label: 'YouTube video links', hint: 'true = advertisers can paste a YouTube link (YouTube serves it: no cost for our server). false = YouTube videos are not accepted or played.' },
  'ads.video_max_mb': { label: 'Largest video (MB)', hint: '1 to 20. Every view downloads the video once (the app keeps it on the phone after that). Render free plan has 5 GB data a month for everything, so keep this small (2).' },
  'ads.video_max_seconds': { label: 'Longest video (seconds)', hint: '3 to 120. Short ads (10 to 15 seconds) work best.' },
};

/** "YouTube" or "Video file" for an ad's video link. */
export function videoKind(url?: string | null): string | null {
  if (!url) return null;
  return youtubeId(url) ? 'YouTube' : 'Video file';
}

export function AdPlansPage() {
  const { api } = useAuth();
  const plans = useAsync(() => api.get<AdPlan[]>('/api/admin/ad-plans'), []);
  const settings = useAsync(() => api.get<Setting[]>('/api/admin/settings?category=ADS').catch(() => [] as Setting[]), []);
  const fields: FormField[] = [
    { name: 'name', label: 'Plan name', required: true, hint: 'What advertisers see, e.g. Weekly, Monthly, Festival (3 days).' },
    { name: 'days', label: 'Days', type: 'number', required: true, min: 1, max: 366, hint: 'How many days the ad shows. Weekly = 7, Monthly = 30.' },
    { name: 'price', label: 'Price (₹)', type: 'number', required: true, min: 0, max: 1000000, step: '1', hint: 'Price without GST.' },
    { name: 'sortOrder', label: 'Order', type: 'number', min: 0, max: 999, hint: 'Small number shows first.' },
    { name: 'active', label: 'Active (OFF = advertisers cannot choose it)', type: 'checkbox' },
    { name: 'videoAllowed', label: 'Video allowed (OFF = photo only; make a costlier plan for video)', type: 'checkbox' },
  ];
  const settingFields = (s: Setting): FormField[] => [s.valueType === 'BOOLEAN'
    ? { name: 'value', label: SETTING_LABELS[s.key]?.label ?? s.key, type: 'select', required: true, options: [{ value: 'true', label: 'true (ON)' }, { value: 'false', label: 'false (OFF)' }], hint: SETTING_LABELS[s.key]?.hint }
    : s.key === 'ads.example_image'
    ? { name: 'value', label: SETTING_LABELS[s.key].label, type: 'image', required: true, hint: SETTING_LABELS[s.key].hint,
        upload: (f) => api.upload<{ url: string }>('/api/ads/images', f).then((r) => r.url), preview: (u) => (u === '-' ? '' : api.abs(u)) }
    : { name: 'value', label: SETTING_LABELS[s.key]?.label ?? s.key, required: true, hint: SETTING_LABELS[s.key]?.hint }];
  const ads = (settings.data ?? []).filter((s) => s.key.startsWith('ads.'))
    .sort((a, b) => Object.keys(SETTING_LABELS).indexOf(a.key) - Object.keys(SETTING_LABELS).indexOf(b.key));
  return (
    <>
      <PageHeader title="Ad plans" subtitle={'Prices businesses see on "Promote my business" on the customer website. Change any time; requests already made keep their price.'}
        actions={<FormButton label="Add plan" primary title="Add ad plan" fields={fields} reason initial={{ active: true, sortOrder: '0', videoAllowed: true }}
          onSubmit={(p, r) => api.post('/api/admin/ad-plans', { ...p, reason: r })} onDone={plans.reload} />} />
      <div className="card">
        <DataTable<AdPlan> rows={plans.data} loading={plans.loading} error={plans.error} onRetry={plans.reload} rowKey={(p) => p.id} caption="Ad plans" emptyText="No plans yet"
          columns={[
            { key: 'name', header: 'Plan', render: (p) => <b>{p.name}</b> },
            { key: 'days', header: 'Days', render: (p) => String(p.days) },
            { key: 'price', header: 'Price', render: (p) => money(p.price) },
            { key: 'video', header: 'Video', render: (p) => <BoolBadge value={p.videoAllowed !== false} yes="Allowed" no="Photo only" /> },
            { key: 'active', header: 'On', render: (p) => <BoolBadge value={p.active} yes="On" no="Off" /> },
            { key: 'act', header: '', render: (p) => <FormButton label="Edit" small title={'Edit ' + p.name} fields={fields} reason
              initial={toValues(p as unknown as Record<string, unknown>, fields)} onSubmit={(v, r) => api.put(`/api/admin/ad-plans/${p.id}`, { ...v, reason: r })} onDone={plans.reload} /> },
          ]} />
      </div>
      <h2 className="section-title" style={{ marginTop: 24 }}>Payment, GST and video settings</h2>
      <p className="muted">Advertisers pay by UPI (scan QR or open their UPI app) to the UPI ID below. Then you check the money in your UPI/bank app and press Confirm money in Ad requests.</p>
      <div className="card">
        <DataTable<Setting> rows={ads} loading={settings.loading} error={settings.error} onRetry={settings.reload} rowKey={(s) => s.key} caption="Ad payment settings"
          columns={[
            { key: 'k', header: 'Setting', render: (s) => <div><b>{SETTING_LABELS[s.key]?.label ?? s.key}</b><div className="small muted">{SETTING_LABELS[s.key]?.hint ?? s.description}</div></div> },
            { key: 'v', header: 'Value', render: (s) => s.key === 'ads.example_image' && s.value !== '-' ? <img src={api.abs(s.value)} alt="Example ad photo" style={{ width: 160, height: 80, objectFit: 'cover', borderRadius: 8 }} /> : <code>{s.value}</code> },
            { key: 'act', header: '', render: (s) => <FormButton label="Change" small title={SETTING_LABELS[s.key]?.label ?? s.key} fields={settingFields(s)} reason
              initial={{ value: s.value }} onSubmit={(v, r) => api.put(`/api/admin/settings/${s.key}`, { value: String(v.value), reason: r })} onDone={settings.reload} /> },
          ]} />
      </div>
    </>
  );
}

type Filter = 'CHECK_PAYMENT' | 'APPROVAL' | 'EDITS' | 'LIVE' | 'REFUNDS' | 'REJECTED' | 'UNPAID' | 'ALL';
type Dialog = { kind: 'confirm' | 'notFound' | 'reject' | 'refunded' | 'rejectEdit'; ad: AdRequest } | null;

const DIALOG: Record<NonNullable<Dialog>['kind'], { title: string; text: string; button: string; path: string; picks: string[]; danger?: boolean }> = {
  confirm: { title: 'Confirm money', text: 'Press only after you see this amount in your UPI / bank app (match the UTR number).', button: 'Confirm money', path: 'confirm-payment', picks: ['Seen in UPI app', 'Seen in bank statement'] },
  notFound: { title: 'Money not found', text: 'The advertiser sees this reason and can send the payment details again.', button: 'Money not found', path: 'reject-payment', picks: ['UTR not found', 'Amount is less', 'Screenshot not clear'], danger: true },
  reject: { title: 'Reject ad', text: 'The advertiser sees this reason. If money was sent, the ad moves to Refunds.', button: 'Reject ad', path: 'reject', picks: ['Photo not clear', 'Wrong or unsafe content', 'Phone number not working'], danger: true },
  rejectEdit: { title: 'Reject change', text: 'The advertiser sees this reason. The old ad keeps showing.', button: 'Reject change', path: 'reject-edit', picks: ['Photo not clear', 'Wrong or unsafe content', 'Phone number not working'], danger: true },
  refunded: { title: 'Mark refunded', text: 'Press after you sent the money back to the advertiser.', button: 'Mark refunded', path: 'refunded', picks: ['Sent back by UPI'] },
};

export function AdRequestsPage() {
  const { api } = useAuth();
  const toast = useToast();
  const [filter, setFilter] = useState<Filter>('CHECK_PAYMENT');
  const [dialog, setDialog] = useState<Dialog>(null);
  const [pick, setPick] = useState('');
  const { data, error, loading, reload } = useAsync(() => api.get<{ counts: Record<string, number>; items: AdRequest[] }>(`/api/admin/ad-requests?filter=${filter}`), [filter]);
  const c = data?.counts ?? {};
  const approve = async (a: AdRequest) => {
    try { await api.post(`/api/admin/ad-requests/${a.id}/approve`, {}); toast('Approved. The ad shows on its start date.'); reload(); } catch (e) { toast(errorText(e)); }
  };
  const approveEdit = async (a: AdRequest) => {
    try { await api.post(`/api/admin/ad-requests/${a.id}/approve-edit`, {}); toast('Change approved. The ad now shows the new version.'); reload(); } catch (e) { toast(errorText(e)); }
  };
  const proof = async (a: AdRequest) => {
    try { window.open(URL.createObjectURL(await api.blob(`/api/admin/ad-requests/${a.id}/payment-proof`)), '_blank', 'noopener'); } catch (e) { toast(errorText(e)); }
  };
  const d = dialog ? DIALOG[dialog.kind] : null;
  return (
    <>
      <PageHeader title="Ad requests" subtitle={'Paid ads from "Promote my business". 1) Check the money in your UPI app and press Confirm money. 2) Look at the ad and press Approve (it goes live on its start date) or Reject (money goes to Refunds).'} />
      <Tabs<Filter> value={filter} onChange={setFilter} tabs={[
        { id: 'CHECK_PAYMENT', label: `Check money (${c.checkPayment ?? 0})` },
        { id: 'APPROVAL', label: `Waiting approval (${c.approval ?? 0})` },
        { id: 'EDITS', label: `Changes to check (${c.edits ?? 0})` },
        { id: 'LIVE', label: 'Approved' },
        { id: 'REFUNDS', label: `Refunds (${c.refundDue ?? 0})` },
        { id: 'REJECTED', label: 'Rejected' },
        { id: 'UNPAID', label: 'Not paid yet' },
        { id: 'ALL', label: 'All' },
      ]} />
      <div className="card">
        <DataTable<AdRequest> rows={data?.items} loading={loading} error={error} onRetry={reload} rowKey={(a) => a.id} caption="Ad requests" emptyText="Nothing here"
          columns={[
            { key: 'ad', header: 'Ad', render: (a) => (
              <div>
              <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
                <img src={api.abs(a.imageUrl)} alt="" loading="lazy" style={{ width: 110, height: 46, objectFit: 'cover', borderRadius: 6, background: '#eee' }} />
                <div><b>{a.title}</b>{a.subtitle && <div className="small">{a.subtitle}</div>}<div className="small muted">{a.ref}</div>
                  {a.videoUrl && <a className="small" href={api.abs(a.videoUrl)} target="_blank" rel="noopener noreferrer">▶ {videoKind(a.videoUrl)}: watch</a>}</div>
              </div>
              {a.pendingEdit && <PendingEditBox ad={a} p={a.pendingEdit} abs={(x) => api.abs(x)} />}
              {a.editStatus === 'REJECTED' && a.editRejectReason && <div className="small muted">Last change rejected: {a.editRejectReason}</div>}
              </div>) },
            { key: 'biz', header: 'Business', render: (a) => (
              <div><b>{a.businessName}</b><div className="small">{a.contactPhone}</div>
                <div className="small muted">Tap opens: {TAP[a.linkType] ?? a.linkType}{a.linkValue ? ` ${a.linkValue}` : ''}</div></div>) },
            { key: 'where', header: 'City / dates', render: (a) => <div>{a.cityName ?? 'All cities'}<div className="small muted">{dateOnly(a.startDate)} – {dateOnly(a.endDate)}</div></div> },
            { key: 'plan', header: 'Plan / amount', render: (a) => <div>{a.planName} · <b>{money(a.total)}</b>{a.gstAmount > 0 && <div className="small muted">incl. GST {money(a.gstAmount)}</div>}</div> },
            { key: 'pay', header: 'Payment', render: (a) => (
              <div>{PAYMENT[a.paymentStatus] ?? a.paymentStatus}
                {a.paymentUtr && <div className="small">UTR <code>{a.paymentUtr}</code></div>}
                {a.paymentApp && <div className="small muted">from {a.paymentApp}</div>}
                {a.paymentSubmittedAt && <div className="small muted">{dateTime(a.paymentSubmittedAt)}</div>}
                {a.hasProof && <button className="btn btn-sm" onClick={() => void proof(a)}>View screenshot</button>}
                {a.paymentNote && <div className="small muted">Note: {a.paymentNote}</div>}
              </div>) },
            { key: 'status', header: 'Status', render: (a) => (
              <div><span className="badge">{AD_STATUS[a.status] ?? a.status}</span>
                {a.rejectReason && <div className="small muted">{a.rejectReason}</div>}
                {a.bannerId != null && <div className="small muted">{a.views} views · {a.taps} taps</div>}</div>) },
            { key: 'act', header: 'Action', render: (a) => {
              const can = adActions(a);
              return (
                <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                  {can.approveEdit && <button className="btn btn-primary btn-sm" onClick={() => void approveEdit(a)}>Approve change</button>}
                  {can.rejectEdit && <button className="btn btn-sm" onClick={() => { setPick(''); setDialog({ kind: 'rejectEdit', ad: a }); }}>Reject change</button>}
                  {can.confirmMoney && <button className="btn btn-primary btn-sm" onClick={() => { setPick(''); setDialog({ kind: 'confirm', ad: a }); }}>Confirm money</button>}
                  {can.moneyNotFound && <button className="btn btn-sm" onClick={() => { setPick(''); setDialog({ kind: 'notFound', ad: a }); }}>Money not found</button>}
                  {can.approve && <button className="btn btn-primary btn-sm" onClick={() => void approve(a)}>Approve</button>}
                  {can.reject && <button className="btn btn-danger btn-sm" onClick={() => { setPick(''); setDialog({ kind: 'reject', ad: a }); }}>Reject</button>}
                  {can.refunded && <button className="btn btn-sm" onClick={() => { setPick(''); setDialog({ kind: 'refunded', ad: a }); }}>Mark refunded</button>}
                </div>
              );
            } },
          ]} />
      </div>
      {dialog && d && (
        <ReasonDialog key={pick} initialReason={pick} title={`${d.title}: ${dialog.ad.ref} · ${money(dialog.ad.total)}`} description={d.text} confirmLabel={d.button} danger={d.danger}
          onCancel={() => setDialog(null)}
          onConfirm={async (reason) => { await api.post(`/api/admin/ad-requests/${dialog.ad.id}/${d.path}`, { reason }); setDialog(null); toast('Saved'); reload(); }}>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }} role="group" aria-label="Quick reasons">
            {d.picks.map((p) => <button key={p} type="button" className="btn btn-sm" onClick={() => setPick(p)}>{p}</button>)}
          </div>
        </ReasonDialog>
      )}
    </>
  );
}

/** "New version waiting": only the parts the advertiser changed, next to the ad that is showing now. */
export function PendingEditBox({ ad, p, abs }: { ad: AdRequest; p: PendingEdit; abs: (path: string) => string }) {
  const changed: string[] = [];
  if (p.title !== ad.title) changed.push(`Title: ${p.title}`);
  if ((p.subtitle ?? '') !== (ad.subtitle ?? '')) changed.push(`One line: ${p.subtitle || '(empty)'}`);
  if (p.linkType !== ad.linkType || (p.linkValue ?? '') !== (ad.linkValue ?? '')) changed.push(`Tap opens: ${TAP[p.linkType] ?? p.linkType}${p.linkValue ? ` ${p.linkValue}` : ''}`);
  if ((p.cityName ?? null) !== (ad.cityName ?? null)) changed.push(`City: ${p.cityName ?? 'All cities'}`);
  if (p.startDate && p.startDate !== ad.startDate) changed.push(`Dates: ${dateOnly(p.startDate)} – ${dateOnly(p.endDate ?? p.startDate)}`);
  return (
    <div style={{ marginTop: 8, padding: 8, border: '1px dashed #d48a12', borderRadius: 8, background: '#fff8e8' }} aria-label="New version waiting">
      <div className="small"><b>New version waiting</b> (old ad keeps showing until you approve)</div>
      <div style={{ display: 'flex', gap: 10, alignItems: 'center', marginTop: 4 }}>
        <img src={abs(p.imageUrl)} alt="" loading="lazy" style={{ width: 110, height: 46, objectFit: 'cover', borderRadius: 6, background: '#eee' }} />
        <div className="small">{p.imageUrl !== ad.imageUrl && <div>New photo</div>}
          {(p.videoUrl ?? '') !== (ad.videoUrl ?? '') && <div>{p.videoUrl ? <a href={abs(p.videoUrl)} target="_blank" rel="noopener noreferrer">New video ({videoKind(p.videoUrl)})</a> : 'Video removed'}</div>}{changed.map((x) => <div key={x}>{x}</div>)}</div>
      </div>
    </div>
  );
}
