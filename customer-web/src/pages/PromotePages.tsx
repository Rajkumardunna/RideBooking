import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiClient } from '../lib/api';
import { AdMedia, youtubeId } from '../ui/AdMedia';
import { useAuth } from '../lib/auth';
import { loadCities } from '../lib/data';
import { addDays, date as fmtDate, money, today } from '../lib/format';
import { Async, Field, errorText, toast, useAsync } from '../ui/components';
import { PAGE_META } from '../seo';

/** Plans from Admin > Ad plans and the price rules (GET /api/public/ad-plans). */
export interface AdPlanInfo { id: number; name: string; days: number; price: number; gstAmount: number; total: number; videoAllowed?: boolean }
/** Video rules from Admin > Ad plans settings (switches, largest MB, longest seconds). */
export interface VideoRules { enabled: boolean; upload: boolean; youtube: boolean; maxMb: number; maxSeconds: number }
export interface AdPlansResponse { enabled: boolean; payReady: boolean; gstEnabled: boolean; gstPercent: number; plans: AdPlanInfo[]; example?: AdExample | null; video?: VideoRules | null }
/** Example ad words and photo from Admin > Ad plans (imageUrl null = built-in picture). */
export interface AdExample { title?: string | null; line?: string | null; tap?: string | null; imageUrl?: string | null }

/** One of my ads (GET /api/ads/mine). */
export interface MyAd {
  id: number; ref: string; status: string; businessName: string; contactPhone: string; title: string; subtitle?: string | null; imageUrl: string;
  videoUrl?: string | null; videoType?: string | null;
  linkType: string; linkValue?: string | null; cityId?: number | null; cityName?: string | null; planId?: number | null; planName: string; days: number;
  startDate: string; endDate: string; price: number; gstAmount: number; total: number; paymentStatus: string; paymentUtr?: string | null;
  paymentNote?: string | null; rejectReason?: string | null; views: number; taps: number;
  /** Edit rules from the server. Before approval and the 1st change after approval go live at once; later changes wait for our team. */
  canEdit?: boolean; canChangeDate?: boolean; canChangeCity?: boolean; editCount?: number; nextEditNeedsApproval?: boolean;
  editStatus?: string | null; editRejectReason?: string | null; pendingEdit?: PendingAdEdit | null;
}

/** A change waiting for our team's OK (the old ad keeps showing until then). */
export interface PendingAdEdit {
  title: string; subtitle?: string | null; imageUrl: string; videoUrl?: string | null; linkType: string; linkValue?: string | null; cityId?: number | null;
  startDate?: string | null; endDate?: string | null;
}

/** Sample ad shown on the form so a new advertiser knows what to put where. Picture drawn here (no download needed). */
export const EXAMPLE_AD = {
  title: 'Sri Sai Sweets, Kakinada',
  subtitle: 'Kaja & pootharekulu, 10% off on 1 kg',
  tap: 'WhatsApp',
  image: 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 300">'
    + '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFD978"/><stop offset="1" stop-color="#F4B63F"/></linearGradient></defs>'
    + '<rect width="600" height="300" fill="url(#g)"/>'
    + '<rect x="70" y="60" width="460" height="200" rx="10" fill="#fff7e6"/>'
    + '<path d="M60 60h480l-20 50H80z" fill="#D48A12"/>'
    + '<path d="M60 60h80l-10 50H80zM220 60h80l-5 50h-80zM380 60h80l5 50h-80z" fill="#fff" opacity=".55"/>'
    + '<rect x="110" y="140" width="380" height="80" rx="8" fill="#f3e0bd"/>'
    + '<g fill="#C8810E"><circle cx="160" cy="180" r="22"/><circle cx="225" cy="180" r="22"/><circle cx="290" cy="180" r="22"/></g>'
    + '<g fill="#E9A23B"><rect x="335" y="160" width="40" height="40" rx="6"/><rect x="385" y="160" width="40" height="40" rx="6"/><rect x="435" y="160" width="40" height="40" rx="6"/></g>'
    + '</svg>'),
} as const;

export const AD_STATUS: Record<string, { label: string; tone: string; help: string }> = {
  AWAITING_PAYMENT: { label: 'Not paid yet', tone: 'warn', help: 'Pay by UPI to send the ad for approval.' },
  PAYMENT_CHECK: { label: 'Waiting for payment check', tone: 'warn', help: 'We are checking that your money reached us. Usually within a few hours.' },
  PAYMENT_NOT_FOUND: { label: 'Payment not found', tone: 'bad', help: 'We could not find your payment. Check the UTR number and send it again.' },
  WAITING_APPROVAL: { label: 'Waiting for approval', tone: 'warn', help: 'Payment received. Our team is checking the ad (usually the same day).' },
  SCHEDULED: { label: 'Approved, starts soon', tone: 'info', help: 'Your ad shows from the start date.' },
  LIVE: { label: 'Live', tone: 'ok', help: 'Your ad is showing on the RideBooking app and website.' },
  ENDED: { label: 'Ended', tone: '', help: 'The plan is over. Press Run again to show it again.' },
  STOPPED: { label: 'Stopped', tone: '', help: 'The ad was stopped. Contact support for help.' },
  REJECTED: { label: 'Rejected', tone: 'bad', help: 'If you paid, the full money is returned to you.' },
};

export const TAP_TYPES = [
  { id: 'WHATSAPP', label: 'WhatsApp', placeholder: '10-digit WhatsApp number', hint: 'Customer taps the ad → WhatsApp chat with your shop opens.' },
  { id: 'CALL', label: 'Call', placeholder: '10-digit phone number', hint: 'Customer taps the ad → a phone call to you starts.' },
  { id: 'WEBSITE', label: 'Website link', placeholder: 'https://…', hint: 'Customer taps the ad → your website opens.' },
  { id: 'MAPS', label: 'Google Maps', placeholder: 'https://maps.app.goo.gl/…', hint: 'Customer taps the ad → directions to your shop open.' },
  { id: 'NONE', label: 'Nothing', placeholder: '', hint: 'The ad is only a picture.' },
] as const;

export const PAID_FROM = ['PhonePe', 'Google Pay', 'Paytm', 'BHIM', 'Other UPI app'];

/** Phone or tablet: a upi:// link opens the UPI app there. On a computer the QR is scanned with the phone instead. */
export function isPhone(ua = typeof navigator === 'undefined' ? '' : navigator.userAgent): boolean {
  return /Android|iPhone|iPad|iPod|Mobile/i.test(ua);
}

interface AdForm {
  businessName: string; contactPhone: string; title: string; subtitle: string; imageUrl: string; videoUrl: string;
  linkType: string; linkValue: string; cityId: string; planId: string; startDate: string;
}

export function emptyAdForm(phone = ''): AdForm {
  return { businessName: '', contactPhone: phone, title: '', subtitle: '', imageUrl: '', videoUrl: '', linkType: 'WHATSAPP', linkValue: phone, cityId: '', planId: '', startDate: addDays(today(), 1) };
}

/** Form values for "Run again" from an old ad (new start date). */
export function formFromAd(a: MyAd): AdForm {
  return {
    businessName: a.businessName, contactPhone: a.contactPhone, title: a.title, subtitle: a.subtitle ?? '', imageUrl: a.imageUrl, videoUrl: a.videoUrl ?? '',
    linkType: a.linkType, linkValue: a.linkValue ?? '', cityId: a.cityId == null ? '' : String(a.cityId), planId: a.planId == null ? '' : String(a.planId),
    startDate: addDays(today(), 1),
  };
}

/** Admin's example ad, with the built-in Sri Sai Sweets text and picture for anything not set. */
export function exampleAd(e?: AdExample | null) {
  const t = (v?: string | null) => (v && v.trim() && v.trim() !== '-' ? v.trim() : null);
  return {
    title: t(e?.title) ?? EXAMPLE_AD.title,
    subtitle: t(e?.line) ?? EXAMPLE_AD.subtitle,
    tap: t(e?.tap) ?? EXAMPLE_AD.tap,
    image: t(e?.imageUrl),
  };
}

/** Form values to edit an ad: a waiting change (if any) is shown, else the ad as it is now. Dates stay as they are. */
export function editFormFromAd(a: MyAd): AdForm {
  const p = a.pendingEdit;
  const src = p ?? a;
  return {
    businessName: a.businessName, contactPhone: a.contactPhone, title: src.title, subtitle: src.subtitle ?? '', imageUrl: src.imageUrl, videoUrl: src.videoUrl ?? '',
    linkType: src.linkType, linkValue: src.linkValue ?? '', cityId: src.cityId == null ? '' : String(src.cityId),
    planId: a.planId == null ? '' : String(a.planId), startDate: (p?.startDate ?? a.startDate) || a.startDate,
  };
}

/** What happens when the advertiser saves a change, in simple words. */
export function editNotice(a: MyAd): string {
  const approved = a.status === 'SCHEDULED' || a.status === 'LIVE';
  const paid = a.paymentStatus !== 'UNPAID';
  const fixed = paid ? ' Paid dates, plan and city stay the same; you can change the photo, title, one line and tap.' : '';
  if (!approved) return (paid ? 'You can change your ad until our team approves it.' : 'You can change anything until you pay.') + fixed;
  if (a.nextEditNeedsApproval) return 'This change needs our team\'s OK (usually the same day). Your current ad keeps showing until then.' + fixed;
  return 'Your first change after approval goes live at once. Changes after this one need our team\'s OK.' + fixed;
}

/** Checks in the browser before sending (the server checks again). */
export function checkAdForm(f: AdForm): Record<string, string> {
  const e: Record<string, string> = {};
  if (!f.imageUrl.trim()) e.imageUrl = 'Upload a photo or paste a photo link';
  else if (!/^(https?:\/\/\S+|\/api\/public\/ad-images\/\S+)$/i.test(f.imageUrl.trim())) e.imageUrl = 'Photo link must start with https://';
  const v = f.videoUrl.trim();
  if (v && !/^\/api\/public\/ad-videos\/[a-f0-9]{32}\.mp4$/i.test(v) && !youtubeId(v)) e.videoUrl = 'Upload an MP4, or paste a YouTube link (https://youtu.be/…)';
  if (f.businessName.trim().length < 2) e.businessName = 'Business name is required';
  if (!/^\+?[0-9 ]{10,15}$/.test(f.contactPhone.trim())) e.contactPhone = 'Enter a 10-digit mobile number';
  if (f.title.trim().length < 2) e.title = 'Title is required';
  if (f.title.trim().length > 60) e.title = 'Max 60 letters';
  if (f.subtitle.trim().length > 100) e.subtitle = 'Max 100 letters';
  if ((f.linkType === 'WHATSAPP' || f.linkType === 'CALL') && f.linkValue.replace(/\D/g, '').length < 10) e.linkValue = 'Enter a 10-digit number';
  if ((f.linkType === 'WEBSITE' || f.linkType === 'MAPS') && !/^https?:\/\/\S+$/i.test(f.linkValue.trim())) e.linkValue = 'Link must start with https://';
  if (!f.planId) e.planId = 'Choose a plan';
  if (!f.startDate || f.startDate < today()) e.startDate = 'Choose today or a later date';
  return e;
}

/**
 * Why this video cannot be used now (switches off, or the plan is photo only), or null when it is fine.
 * {@code current} = the video the ad already has (it may stay even if the rules changed later).
 */
export function videoProblem(videoUrl: string, rules?: VideoRules | null, plan?: { name: string; videoAllowed?: boolean } | null, current?: string | null): string | null {
  const v = videoUrl.trim();
  if (!v || v === (current ?? '')) return null;
  if (!rules?.enabled) return 'Video ads are turned off right now. Your photo ad works without a video.';
  if (plan && plan.videoAllowed === false) return `The ${plan.name} plan is photo only. Choose a plan with video, or remove the video.`;
  if (youtubeId(v)) return rules.youtube ? null : 'YouTube videos are turned off right now. Remove the video or upload a short MP4.';
  return rules.upload ? null : 'Video upload is turned off right now. Paste a YouTube link or remove the video.';
}

/** Length of a chosen video file in seconds (read by the browser), or null when it cannot be read. */
export function videoSeconds(file: File): Promise<number | null> {
  return new Promise((resolve) => {
    if (typeof document === 'undefined' || typeof URL.createObjectURL !== 'function') { resolve(null); return; }
    const url = URL.createObjectURL(file);
    const v = document.createElement('video');
    const done = (n: number | null) => { URL.revokeObjectURL(url); resolve(n); };
    const timer = setTimeout(() => done(null), 8000);
    v.preload = 'metadata';
    v.onloadedmetadata = () => { clearTimeout(timer); done(Number.isFinite(v.duration) ? v.duration : null); };
    v.onerror = () => { clearTimeout(timer); done(null); };
    v.src = url;
  });
}

/** For an edit: the same checks, but a live ad keeps its (already passed) start date. */
export function checkEditForm(f: AdForm, canChangeDate: boolean): Record<string, string> {
  const e = checkAdForm(f);
  if (!canChangeDate) delete e.startDate;
  return e;
}

function StatusPill({ status }: { status: string }) {
  const s = AD_STATUS[status] ?? { label: status, tone: '' };
  return <span className={'badge' + (s.tone ? ' badge-' + s.tone : '')}>{s.label}</span>;
}

/** /promote: "Promote my business" — choose photo, words, tap action, city and plan, then pay by UPI. My ads below. */
export function PromotePage() {
  const { api, user } = useAuth();
  const nav = useNavigate();
  const info = useAsync(() => api.pub<AdPlansResponse>('GET', '/api/public/ad-plans'), [api]);
  const cities = useAsync(() => loadCities(api).catch(() => []), [api]);
  const mine = useAsync(() => (user ? api.get<MyAd[]>('/api/ads/mine') : Promise.resolve([] as MyAd[])), [api, user?.id]);
  const [f, setF] = useState<AdForm>(() => emptyAdForm(user?.phone ?? ''));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [videoBusy, setVideoBusy] = useState(false);
  const [formErr, setFormErr] = useState('');
  const [editing, setEditing] = useState<MyAd | null>(null);
  const set = (k: keyof AdForm, v: string) => setF((x) => ({ ...x, [k]: v }));
  // An older server (or a wrong answer) may send no plan list
  const data = info.data && Array.isArray(info.data.plans) ? info.data : info.data ? { ...info.data, plans: [] as AdPlanInfo[] } : null;
  useEffect(() => { document.title = PAGE_META.promote.title; }, []);
  useEffect(() => {
    // Monthly (or the first plan) is chosen at the start
    if (data?.plans.length && !f.planId) set('planId', String((data.plans.find((p) => p.days >= 28) ?? data.plans[0]).id));
  }, [data]);
  // While editing, the plan cannot change (it is paid); its days come from the ad itself
  const ex = exampleAd(data?.example);
  const plan = editing ? { id: editing.planId ?? 0, name: editing.planName, days: editing.days, price: editing.price, gstAmount: editing.gstAmount, total: editing.total }
    : data?.plans.find((p) => String(p.id) === f.planId);
  const rules = data?.video ?? null;
  const videoPlan = editing ? data?.plans.find((p) => p.id === editing.planId) ?? { name: editing.planName } : plan;
  const vProblem = videoProblem(f.videoUrl, rules, videoPlan, editing?.videoUrl);
  const canChangeDate = !editing || editing.canChangeDate === true;
  const canChangeCity = !editing || editing.canChangeCity === true;
  const startEdit = (a: MyAd) => {
    setEditing(a);
    setF(editFormFromAd(a));
    setErrors({});
    setFormErr('');
    window.scrollTo?.({ top: 0, behavior: 'smooth' });
  };
  const stopEdit = () => { setEditing(null); setF(emptyAdForm(user?.phone ?? '')); setErrors({}); setFormErr(''); };

  const saveEdit = async () => {
    if (!editing) return;
    const e = checkEditForm(f, canChangeDate);
    if (vProblem) e.videoUrl = vProblem;
    setErrors(e);
    if (Object.keys(e).length) { setFormErr('Please fix the boxes marked in red.'); return; }
    setBusy(true);
    setFormErr('');
    try {
      const ad = await api.put<MyAd>(`/api/ads/${editing.id}`, {
        title: f.title, subtitle: f.subtitle, imageUrl: f.imageUrl.trim(), videoUrl: f.videoUrl.trim(), linkType: f.linkType, linkValue: f.linkType === 'NONE' ? '' : f.linkValue,
        cityId: canChangeCity ? (f.cityId ? Number(f.cityId) : null) : editing.cityId ?? null, startDate: canChangeDate ? f.startDate : editing.startDate,
      });
      toast(ad.editStatus === 'PENDING' ? 'Change sent. Our team will check it; your current ad keeps showing.' : 'Saved. Your ad is updated.');
      stopEdit();
      mine.reload();
    } catch (err) { setFormErr(errorText(err)); } finally { setBusy(false); }
  };
  const tap = TAP_TYPES.find((t) => t.id === f.linkType) ?? TAP_TYPES[0];

  const upload = async (file?: File) => {
    if (!file) return;
    setUploading(true);
    try { set('imageUrl', (await api.upload<{ url: string }>('/api/ads/images', file)).url); setErrors((e) => ({ ...e, imageUrl: '' })); }
    catch (e) { setErrors((x) => ({ ...x, imageUrl: errorText(e) })); }
    finally { setUploading(false); }
  };

  /** Checks size and seconds in the browser first (saves a slow upload), then the server checks again. */
  const uploadVideo = async (file?: File) => {
    if (!file || !rules) return;
    if (file.size > rules.maxMb * 1024 * 1024) { setErrors((x) => ({ ...x, videoUrl: `Video is too large (max ${rules.maxMb} MB). Make it shorter or smaller.` })); return; }
    const secs = await videoSeconds(file);
    if (secs != null && secs > rules.maxSeconds + 0.5) { setErrors((x) => ({ ...x, videoUrl: `Video is ${Math.round(secs)} seconds. Max ${rules.maxSeconds} seconds: please cut it shorter.` })); return; }
    setVideoBusy(true);
    try { set('videoUrl', (await api.upload<{ url: string }>('/api/ads/videos', file)).url); setErrors((e) => ({ ...e, videoUrl: '' })); }
    catch (e) { setErrors((x) => ({ ...x, videoUrl: errorText(e) })); }
    finally { setVideoBusy(false); }
  };

  const submit = async () => {
    const e = checkAdForm(f);
    if (vProblem) e.videoUrl = vProblem;
    setErrors(e);
    if (Object.keys(e).length) { setFormErr('Please fix the boxes marked in red.'); return; }
    setBusy(true);
    setFormErr('');
    try {
      const ad = await api.post<MyAd>('/api/ads', {
        businessName: f.businessName, contactPhone: f.contactPhone, title: f.title, subtitle: f.subtitle, imageUrl: f.imageUrl.trim(), videoUrl: f.videoUrl.trim(),
        linkType: f.linkType, linkValue: f.linkType === 'NONE' ? '' : f.linkValue, cityId: f.cityId ? Number(f.cityId) : null,
        planId: Number(f.planId), startDate: f.startDate,
      });
      nav(`/promote/pay/${ad.id}`);
    } catch (err) { setFormErr(errorText(err)); } finally { setBusy(false); }
  };

  return (
    <div className="container page promote">
      <div className="page-head"><div><h1>Promote my business</h1>
        <p className="muted">Show your shop to people booking buses and rides near you. Fill this, pay by UPI, and your ad shows on the RideBooking app and website after a quick check.</p></div></div>
      <Async state={info}>
        {() => !data ? null : !data.enabled ? (
          <div className="alert alert-info">Advertising is closed right now. Please check again later.</div>
        ) : (
          <>
            {!data.payReady && <div className="alert alert-warn">Ad payments are not set up yet. You can look around; paying opens soon.</div>}
            <div className="promote-grid">
              <div className="card card-pad stack">
                {!user ? (
                  <div className="stack">
                    <p>Sign in with your mobile number to create an ad. It takes a minute.</p>
                    <div><Link className="btn btn-primary" to="/login?next=%2Fpromote">Sign in to continue</Link></div>
                  </div>
                ) : (
                  <>
                    {editing && (
                      <div className="alert alert-info" role="status">
                        <b>Editing {editing.ref}: {editing.title}</b>
                        <div className="small">{editNotice(editing)}</div>
                      </div>
                    )}
                    <Field id="ad-photo" label="1. Ad photo" error={errors.imageUrl} hint="Wide photo of your shop or offer. 1200 × 600 looks best (JPG/PNG, max 2 MB).">
                      <div className="photo-pick">
                        <label className="photo-drop">
                          <input id="ad-photo" type="file" accept="image/jpeg,image/png" aria-label="Upload photo" disabled={uploading}
                            onChange={(e) => { void upload(e.target.files?.[0]); e.target.value = ''; }} />
                          <b>{uploading ? 'Uploading…' : 'Upload photo'}</b>
                        </label>
                        {f.imageUrl && <img className="photo-preview" src={api.abs(f.imageUrl)} alt="Your ad photo" />}
                      </div>
                    </Field>
                    <Field id="ad-photo-link" label="…or paste a photo link" hint="Only if the photo is already online (starts with https://).">
                      <input id="ad-photo-link" className="input" value={f.imageUrl.startsWith('/api/') ? '' : f.imageUrl} placeholder="https://…/my-shop-photo.jpg" onChange={(e) => set('imageUrl', e.target.value)} />
                    </Field>
                    {rules?.enabled && (rules.upload || rules.youtube || f.videoUrl) && (
                      <Field id="ad-video-link" label="Video (optional)" error={errors.videoUrl || vProblem || undefined}
                        hint={`Plays without sound on the app and website; your photo shows until it loads.${rules.upload ? ` Upload an MP4 of max ${rules.maxSeconds} seconds and ${rules.maxMb} MB` : ''}${rules.upload && rules.youtube ? ', or' : ''}${rules.youtube ? ' paste a YouTube link' : ''}.`}>
                        <div className="photo-pick">
                          {rules.upload && (
                            <label className="photo-drop">
                              <input type="file" accept="video/mp4" aria-label="Upload video" disabled={videoBusy}
                                onChange={(e) => { void uploadVideo(e.target.files?.[0]); e.target.value = ''; }} />
                              <b>{videoBusy ? 'Uploading video…' : 'Upload video (MP4)'}</b>
                            </label>
                          )}
                          {f.videoUrl && (
                            <span className="photo-preview video ad-card-img" style={{ position: 'relative' }}>
                              <AdMedia ad={{ imageUrl: f.imageUrl || EXAMPLE_AD.image, videoUrl: f.videoUrl }} abs={(u) => (u.startsWith('data:') ? u : api.abs(u))} alt="Your ad video" />
                            </span>
                          )}
                          {f.videoUrl && <button type="button" className="btn btn-sm" onClick={() => { set('videoUrl', ''); setErrors((e) => ({ ...e, videoUrl: '' })); }}>Remove video</button>}
                        </div>
                        {rules.youtube && (
                          <input id="ad-video-link" className="input" value={f.videoUrl.startsWith('/api/') ? '' : f.videoUrl} placeholder="https://youtu.be/…"
                            aria-label="YouTube link" onChange={(e) => set('videoUrl', e.target.value)} />
                        )}
                      </Field>
                    )}
                    <div className="grid-2">
                      <Field id="ad-biz" label="Business name" error={errors.businessName} hint="Only our team sees this.">
                        <input id="ad-biz" className="input" disabled={!!editing} value={f.businessName} onChange={(e) => set('businessName', e.target.value)} />
                      </Field>
                      <Field id="ad-phone" label="Contact phone" error={errors.contactPhone} hint="We call this number if there is a problem.">
                        <input id="ad-phone" className="input" inputMode="tel" disabled={!!editing} value={f.contactPhone} onChange={(e) => set('contactPhone', e.target.value)} />
                      </Field>
                    </div>
                    <Field id="ad-title" label="2. Title" error={errors.title} hint="Big text on the ad. Shop name works best (max 60 letters).">
                      <input id="ad-title" className="input" maxLength={60} value={f.title} placeholder="Sri Sai Sweets, Kakinada" onChange={(e) => set('title', e.target.value)} />
                    </Field>
                    <Field id="ad-sub" label="3. One line about your offer" error={errors.subtitle} hint="Small text under the title (optional).">
                      <input id="ad-sub" className="input" maxLength={100} value={f.subtitle} placeholder="Kaja & pootharekulu, 10% off on 1 kg" onChange={(e) => set('subtitle', e.target.value)} />
                    </Field>
                    <div className="field">
                      <label>4. When someone taps the ad, open</label>
                      <div className="chips" role="radiogroup" aria-label="When someone taps the ad">
                        {TAP_TYPES.map((t) => (
                          <button key={t.id} type="button" role="radio" aria-checked={f.linkType === t.id} className={'chip' + (f.linkType === t.id ? ' on' : '')}
                            onClick={() => setF((x) => ({ ...x, linkType: t.id, linkValue: t.id === 'WHATSAPP' || t.id === 'CALL' ? (x.linkValue.startsWith('http') ? x.contactPhone : x.linkValue) : (x.linkValue.startsWith('http') ? x.linkValue : '') }))}>{t.label}</button>
                        ))}
                      </div>
                    </div>
                    {f.linkType !== 'NONE' && (
                      <Field id="ad-link" label={tap.label} error={errors.linkValue} hint={tap.hint}>
                        <input id="ad-link" className="input" value={f.linkValue} placeholder={tap.placeholder} inputMode={f.linkType === 'WHATSAPP' || f.linkType === 'CALL' ? 'tel' : 'url'}
                          onChange={(e) => set('linkValue', e.target.value)} />
                      </Field>
                    )}
                    <Field id="ad-city" label="5. Where to show" hint={canChangeCity ? 'Only people near this city (50 km around) see your ad. All cities = everywhere.' : 'The city cannot change after payment.'}>
                      <select id="ad-city" className="input" disabled={!canChangeCity} value={f.cityId} onChange={(e) => set('cityId', e.target.value)}>
                        <option value="">All cities</option>
                        {(cities.data ?? []).map((c) => <option key={c.id} value={String(c.id)}>{c.name}</option>)}
                      </select>
                    </Field>
                  </>
                )}
              </div>

              <div className="stack">
                <div className="card card-pad stack">
                  {editing ? (
                    <div className="field">
                      <label>6. Plan</label>
                      <div><b>{editing.planName}</b> · {editing.days} days · paid {money(editing.total)}</div>
                      <div className="muted small">{canChangeDate ? 'The plan stays the same. If you move the start date, the end date moves with it.' : 'Paid plan: days, dates and city are fixed.'}</div>
                    </div>
                  ) : (
                  <div className="field">
                    <label>6. Choose plan</label>
                    <div className="plan-grid" role="radiogroup" aria-label="Plan">
                      {data.plans.map((p) => (
                        <button key={p.id} type="button" role="radio" aria-checked={f.planId === String(p.id)} className={'plan' + (f.planId === String(p.id) ? ' on' : '')}
                          onClick={() => set('planId', String(p.id))}>
                          <b>{p.name}</b><span className="plan-price">{money(p.price)}</span><span className="muted small">{p.days} days</span>
                          {rules?.enabled && <span className="muted small">{p.videoAllowed === false ? 'Photo only' : 'Photo or video'}</span>}
                        </button>
                      ))}
                    </div>
                    {errors.planId && <div className="err">{errors.planId}</div>}
                  </div>
                  )}
                  <div className="grid-2">
                    <Field id="ad-start" label="Start date" error={errors.startDate} hint={canChangeDate ? undefined : 'Paid days are fixed. Dates cannot change after payment.'}>
                      <input id="ad-start" type="date" className="input" disabled={!canChangeDate} min={today()} max={addDays(today(), 60)} value={f.startDate} onChange={(e) => set('startDate', e.target.value)} />
                    </Field>
                    <Field id="ad-end" label="Ends on" hint={plan ? `Fixed by the plan: ${plan.days} days` : undefined}>
                      <input id="ad-end" className="input" readOnly value={plan && f.startDate ? fmtDate(addDays(f.startDate, plan.days - 1)) : '—'} />
                    </Field>
                  </div>
                  {plan && !editing && (
                    <div className="bill">
                      <div><span>{plan.name} plan</span><span>{money(plan.price)}</span></div>
                      {data.gstEnabled && <div className="muted"><span>GST {data.gstPercent}%</span><span>{money(plan.gstAmount)}</span></div>}
                      <div className="bill-total"><span>Total</span><span>{money(plan.total)}</span></div>
                    </div>
                  )}
                  {formErr && <div className="alert alert-bad" role="alert">{formErr}</div>}
                  {user && editing && (
                    <div className="chips">
                      <button className="btn btn-primary btn-lg" disabled={busy} onClick={() => void saveEdit()}>{busy ? 'Saving…' : editing.nextEditNeedsApproval ? 'Send change for OK' : 'Save changes'}</button>
                      <button className="btn btn-lg" disabled={busy} onClick={stopEdit}>Cancel</button>
                    </div>
                  )}
                  {user && !editing && <button className="btn btn-primary btn-lg" disabled={busy || !data.payReady} onClick={() => void submit()}>{busy ? 'Saving…' : plan ? `Continue to pay ${money(plan.total)}` : 'Continue to payment'}</button>}
                  {!editing && <p className="muted small center">Pay by UPI (PhonePe, Google Pay, Paytm…). If we reject the ad, the full money is returned.</p>}
                </div>
                {!editing && (
                  <div className="card card-pad ad-example" aria-label="Example ad">
                    <b>Example: how a good ad looks</b>
                    <div className="ad-card preview">
                      <span className="ad-card-img"><img src={ex.image ? api.abs(ex.image) : EXAMPLE_AD.image} alt="Example ad photo" /><span className="banner-ad-label left">Ad</span></span>
                      <span className="ad-card-body"><span className="ad-card-title">{ex.title}</span><span className="ad-card-sub muted small">{ex.subtitle}</span></span>
                    </div>
                    <ul className="small muted ad-example-tips">
                      <li><b>Photo:</b> a clear, wide photo of your shop or product (no small text on it).</li>
                      <li><b>Title:</b> your shop name and place, like “{ex.title}”.</li>
                      <li><b>One line:</b> your offer, like “{ex.subtitle}”.</li>
                      <li><b>Tap:</b> {ex.tap}, so customers can message you in one tap.</li>
                    </ul>
                  </div>
                )}
                {user && (f.title || f.imageUrl) && (
                  <div className="card card-pad">
                    <b>Preview</b>
                    <div className="ad-card preview">
                      <span className="ad-card-img">{f.imageUrl ? <AdMedia ad={{ imageUrl: f.imageUrl, videoUrl: vProblem ? null : f.videoUrl }} abs={(u) => api.abs(u)} /> : null}<span className="banner-ad-label left">Ad</span></span>
                      <span className="ad-card-body"><span className="ad-card-title">{f.title || 'Your title'}</span><span className="ad-card-sub muted small">{f.subtitle || '\u00a0'}</span></span>
                    </div>
                  </div>
                )}
              </div>
            </div>
          </>
        )}
      </Async>

      {user && (mine.data?.length ?? 0) > 0 && (
        <section>
          <h2 className="section-title">My ads</h2>
          <div className="card-list">
            {mine.data!.map((a) => (
              <div key={a.id} className="card card-pad my-ad">
                <img src={api.abs(a.imageUrl)} alt="" />
                <div className="my-ad-body">
                  <b>{a.title}</b>{a.videoUrl && <span className="badge" style={{ marginLeft: 6 }}>▶ Video</span>}
                  <div className="muted small">{a.ref} · {a.planName} · {fmtDate(a.startDate)} to {fmtDate(a.endDate)} · {money(a.total)}</div>
                  {(a.status === 'LIVE' || a.status === 'ENDED') && <div className="small">👁 {a.views} views · 👆 {a.taps} taps</div>}
                  <div className="small muted">{AD_STATUS[a.status]?.help}</div>
                  {a.rejectReason && <div className="small">Reason: {a.rejectReason}</div>}
                  {a.status === 'PAYMENT_NOT_FOUND' && a.paymentNote && <div className="small">Reason: {a.paymentNote}</div>}
                  {a.editStatus === 'PENDING' && <div className="small"><span className="badge badge-warn">Change waiting for our OK</span> Your current ad keeps showing until then.</div>}
                  {a.editStatus === 'REJECTED' && a.editRejectReason && <div className="small">Your last change was not accepted: {a.editRejectReason}</div>}
                </div>
                <div className="my-ad-side">
                  <StatusPill status={a.status} />
                  {(a.status === 'AWAITING_PAYMENT' || a.status === 'PAYMENT_NOT_FOUND') && <Link className="btn btn-primary btn-sm" to={`/promote/pay/${a.id}`}>Pay now</Link>}
                  {a.canEdit && <button className="btn btn-sm" onClick={() => startEdit(a)}>Edit</button>}
                  {(a.status === 'ENDED' || a.status === 'REJECTED') && (
                    <button className="btn btn-sm" onClick={() => { setEditing(null); setF(formFromAd(a)); window.scrollTo?.({ top: 0, behavior: 'smooth' }); toast('Form filled from your old ad. Choose a new start date.'); }}>Run again</button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}

interface PaymentInfo { ref: string; total: number; payReady: boolean; upiId?: string | null; upiName: string; upiLink?: string | null; paymentStatus: string }

/** QR picture of the UPI payment (needs the sign-in token, so it is loaded as a blob). */
function UpiQr({ api, id }: { api: ApiClient; id: number }) {
  const [src, setSrc] = useState('');
  useEffect(() => {
    let url = '';
    api.blob(`/api/ads/${id}/payment-qr.png`).then((b) => { url = URL.createObjectURL(b); setSrc(url); }).catch(() => setSrc(''));
    return () => { if (url) URL.revokeObjectURL(url); };
  }, [api, id]);
  return src ? <img className="upi-qr" src={src} alt="UPI QR code to scan and pay" /> : <div className="upi-qr muted small">QR loading…</div>;
}

/** /promote/pay/:id — pay by UPI (app link on phone, QR on computer), then "I have paid" with UTR / screenshot. */
export function PromotePayPage() {
  const { id } = useParams();
  const adId = Number(id);
  const { api } = useAuth();
  const ad = useAsync(() => api.get<MyAd>(`/api/ads/${adId}`), [api, adId]);
  const pay = useAsync(() => api.get<PaymentInfo>(`/api/ads/${adId}/payment`), [api, adId]);
  const [utr, setUtr] = useState('');
  const [from, setFrom] = useState('');
  const [shot, setShot] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState('');
  const phone = useMemo(() => isPhone(), []);

  const sent = async () => {
    if (utr.trim() && !/^[A-Za-z0-9 ]{6,34}$/.test(utr.trim())) { setErr('UTR has 6 to 30 letters and numbers (usually 12 numbers).'); return; }
    setBusy(true);
    setErr('');
    try {
      await api.post(`/api/ads/${adId}/paid`, { utr: utr.trim(), paidFrom: from });
      if (shot) await api.upload(`/api/ads/${adId}/payment-proof`, shot).catch((e) => toast('Screenshot not sent: ' + errorText(e), true));
      ad.reload();
      pay.reload();
    } catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };

  return (
    <div className="container page promote">
      <Link to="/promote" className="small">← My ads</Link>
      <Async state={ad}>
        {(a) => {
          const waiting = a.status === 'AWAITING_PAYMENT' || a.status === 'PAYMENT_NOT_FOUND';
          if (!waiting) return <Receipt a={a} />;
          const p = pay.data;
          return (
            <div className="promote-grid">
              <div className="card card-pad stack center">
                <h1>Pay by UPI</h1>
                <div className="muted">Scan and pay exactly</div>
                <div className="pay-amount">{money(a.total)}</div>
                {a.status === 'PAYMENT_NOT_FOUND' && <div className="alert alert-bad">We could not find your last payment{a.paymentNote ? `: ${a.paymentNote}` : ''}. Check and send the details again.</div>}
                {!p ? <div className="muted">Loading…</div> : !p.payReady ? <div className="alert alert-warn">Payments are not set up yet. Please try later.</div> : (
                  <>
                    {phone && p.upiLink && <a className="btn btn-primary btn-lg" href={p.upiLink}>Pay {money(a.total)} with UPI app</a>}
                    <UpiQr api={api} id={a.id} />
                    <div>UPI ID: <b>{p.upiId}</b> <button type="button" className="btn btn-ghost btn-sm" onClick={() => { void navigator.clipboard?.writeText(p.upiId ?? '').then(() => toast('UPI ID copied')).catch(() => undefined); }}>Copy</button></div>
                    <div className="muted small">Name shown: {p.upiName} · Note: RideBooking {a.ref}</div>
                    <div className="muted small">{phone ? 'The button opens PhonePe / Google Pay / Paytm with the amount filled.' : 'On a computer: open any UPI app on your phone and scan this QR.'}</div>
                  </>
                )}
              </div>
              <div className="card card-pad stack">
                <h2>After you pay</h2>
                <p className="muted small">Tell us about your payment so we can find your money quickly.</p>
                <Field id="pay-utr" label="UTR / Transaction ID (optional)" hint="12-digit number in your UPI app, under the payment details.">
                  <input id="pay-utr" className="input" inputMode="numeric" value={utr} onChange={(e) => setUtr(e.target.value)} placeholder="434512987654" />
                </Field>
                <Field id="pay-from" label="Paid from (optional)">
                  <select id="pay-from" className="input" value={from} onChange={(e) => setFrom(e.target.value)}>
                    <option value="">— choose —</option>
                    {PAID_FROM.map((x) => <option key={x}>{x}</option>)}
                  </select>
                </Field>
                <Field id="pay-shot" label="Payment screenshot (optional)" hint="JPG/PNG, max 2 MB.">
                  <input id="pay-shot" type="file" accept="image/jpeg,image/png" onChange={(e) => setShot(e.target.files?.[0] ?? null)} />
                </Field>
                {err && <div className="alert alert-bad" role="alert">{err}</div>}
                <button className="btn btn-primary btn-lg" disabled={busy || !p?.payReady} onClick={() => void sent()}>{busy ? 'Sending…' : 'I have paid'}</button>
                <p className="muted small">Our team checks the payment, usually within a few hours. If the ad is rejected, the full money is returned.</p>
              </div>
            </div>
          );
        }}
      </Async>
    </div>
  );
}

function Receipt({ a }: { a: MyAd }) {
  const rows: [string, string][] = [
    ['Receipt no.', a.ref], ['Ad', a.title], ['Plan', `${a.planName} · ${fmtDate(a.startDate)} to ${fmtDate(a.endDate)}`],
    ['Plan price', money(a.price)], ...(a.gstAmount > 0 ? [['GST', money(a.gstAmount)] as [string, string]] : []), ['Total', money(a.total)],
    ...(a.paymentUtr ? [['UTR', a.paymentUtr] as [string, string]] : []),
  ];
  const s = AD_STATUS[a.status];
  return (
    <div className="card receipt">
      <div className={'receipt-head' + (a.status === 'PAYMENT_CHECK' ? ' wait' : '')}>
        <div className="receipt-icon" aria-hidden="true">{a.status === 'PAYMENT_CHECK' ? '⏳' : a.status === 'REJECTED' ? '✖' : '✅'}</div>
        <h1>{a.status === 'PAYMENT_CHECK' ? 'Payment sent for checking' : s?.label ?? a.status}</h1>
      </div>
      <div className="card-pad stack">
        <div className="receipt-row"><b>Receipt</b><StatusPill status={a.status} /></div>
        {rows.map(([k, v]) => <div key={k} className="receipt-row"><span className="muted">{k}</span><b>{v}</b></div>)}
        <div className="alert alert-info"><b>What next?</b> {s?.help}</div>
        <div className="chips"><button className="btn" onClick={() => window.print()}>Print / save receipt</button><Link className="btn btn-primary" to="/promote">Go to My ads</Link></div>
      </div>
    </div>
  );
}
