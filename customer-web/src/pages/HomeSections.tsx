import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { DEFAULT_REFUND_TIERS, RefundTier, tierRows } from '../lib/company';
import { RichText, useSiteContent } from '../lib/siteContent';
import type { FaqTopic } from '../content/siteContent';
import { useAsync } from '../ui/components';
import { Icon } from '../ui/Icon';
import { QrCode } from '../ui/QrCode';

/** Platform cancellation tiers from the server (Admin > cancellation rules), with the defaults until they load. */
export function useRefundTiers(): RefundTier[] {
  const { api } = useAuth();
  const r = useAsync(() => api.pub<RefundTier[]>('GET', '/api/public/bus/cancellation-rules').catch(() => [] as RefundTier[]), [api]);
  return Array.isArray(r.data) && r.data.length > 0 ? r.data : DEFAULT_REFUND_TIERS;
}

const TRUST_ICONS = ['check', 'pin', 'rupee', 'chat'];
const WHY_ICONS = ['route', 'ticket', 'shield', 'bike'];

/** Texts: Admin > Website content > Home page (icons stay in their places). */
export function TrustStrip() {
  const items = useSiteContent().items('home.trust.items');
  return (
    <section className="trust-strip" aria-label="Why people trust RideBooking">
      {items.map(({ title, text }, i) => (
        <div key={i} className="trust-item">
          <span className="trust-icon"><Icon name={TRUST_ICONS[i % TRUST_ICONS.length]} size={20} /></span>
          <span><b>{title}</b><span className="muted small"><RichText text={text} /></span></span>
        </div>
      ))}
    </section>
  );
}

export function WhyUs({ operatorSignup }: { operatorSignup?: string }) {
  const content = useSiteContent();
  const items = content.items('home.why.items');
  const op = content.items('home.why.operator')[0];
  return (
    <section aria-labelledby="why-title">
      <div className="home-head"><div><h2 id="why-title" className="home-title">{content.text('home.why.title')}</h2>
        <p className="muted">{content.text('home.why.subtitle')}</p></div></div>
      <div className="why-grid">
        {items.map(({ title, text }, i) => (
          <div key={i} className="why-card"><Icon name={WHY_ICONS[i % WHY_ICONS.length]} size={24} /><b>{title}</b><p className="muted small"><RichText text={text} /></p></div>
        ))}
        {operatorSignup && (
          <a className="why-card why-op" href={operatorSignup} rel="noopener"><Icon name="bus" size={24} /><b>{op.title}</b>
            <p className="small">{op.text} <Icon name="arrow" size={14} /></p></a>
        )}
      </div>
    </section>
  );
}

export function RefundPromise() {
  const rows = tierRows(useRefundTiers());
  const content = useSiteContent();
  return (
    <section className="refund-promise" aria-labelledby="refund-title">
      <span className="refund-shield"><Icon name="shield" size={34} /></span>
      <div>
        <h2 id="refund-title">{content.text('home.refund.title')}</h2>
        <p className="muted"><RichText text={content.text('home.refund.text')} /></p>
        <div className="tier-chips">
          {rows.map((r) => <span key={r.short}>{r.short}: <b>{r.refundPercent > 0 ? `${r.refundPercent}%` : 'no refund'}</b></span>)}
        </div>
      </div>
      <Link className="btn" to="/refund-policy">Read refund policy</Link>
    </section>
  );
}

export function LiveTracking() {
  const { user } = useAuth();
  const content = useSiteContent();
  return (
    <section className="track-band" aria-labelledby="track-title">
      <div>
        <h2 id="track-title">{content.text('home.tracking.title')}</h2>
        <p><RichText text={content.text('home.tracking.text')} /></p>
        <ul>
          {content.lines('home.tracking.points').map((l, i) => <li key={i}><RichText text={l} /></li>)}
        </ul>
        <Link className="btn btn-gold" to={user ? '/trips' : '/login?next=%2Ftrips'}><Icon name="pin" size={18} />Track my bus</Link>
      </div>
      <svg className="track-map" viewBox="0 0 420 250" role="img" aria-label="Map showing a bus on its route">
        <rect width="420" height="250" rx="14" fill="#13213d" />
        <path d="M0 60H420M0 140H420M0 210H420M90 0V250M210 0V250M330 0V250" stroke="#1c2d4d" strokeWidth="2" />
        <path d="M30 215 C 110 200, 120 120, 200 120" stroke="#2EC4B6" strokeWidth="6" fill="none" strokeLinecap="round" />
        <path d="M200 120 S 320 60, 390 40" stroke="#4a5970" strokeWidth="6" fill="none" strokeDasharray="2 12" strokeLinecap="round" />
        <circle cx="30" cy="215" r="8" fill="#fff" /><circle cx="390" cy="40" r="9" fill="#F4B63F" />
        <circle cx="200" cy="120" r="22" fill="#2EC4B6" opacity=".25" /><circle cx="200" cy="120" r="12" fill="#2EC4B6" />
        <rect x="206" y="138" width="208" height="54" rx="10" fill="#fff" />
        <text x="218" y="160" fontSize="13" fontWeight="700" fill="#0b1324">Bus is on the way</text>
        <text x="218" y="180" fontSize="12" fill="#4a5970">Live location on the map</text>
      </svg>
    </section>
  );
}

export function DownloadBlock({ apkUrl }: { apkUrl?: string }) {
  const link = (typeof window !== 'undefined' ? window.location.origin : '') + '/download';
  const wa = `https://wa.me/?text=${encodeURIComponent('Download the RideBooking app: ' + link)}`;
  const content = useSiteContent();
  return (
    <section className="download-band" aria-labelledby="dl-title">
      <div>
        <h2 id="dl-title">{content.text('home.download.title')}</h2>
        <p className="muted"><RichText text={content.text('home.download.text')} /></p>
        <div className="row mt">
          {apkUrl ? <a className="btn btn-primary" href={apkUrl} rel="noopener" download><Icon name="download" size={18} />Download for Android</a>
            : <Link className="btn btn-primary" to="/download"><Icon name="download" size={18} />Download for Android</Link>}
          <a className="btn" href={wa} target="_blank" rel="noopener noreferrer">Send link on WhatsApp</a>
        </div>
      </div>
      <figure className="dl-qr">
        <QrCode text={link} label="QR code to download the RideBooking app" />
        <figcaption>Scan to download</figcaption>
      </figure>
    </section>
  );
}

/** FAQ topics for the services that are on (a service turned off in Admin > Cities has no topic). */
export function faqFor(services: { bus: boolean; carpool: boolean; local: boolean }, topics: FaqTopic[]) {
  return topics.filter((f) => f.items.length > 0).filter((f) => (f.key !== 'friendly' || services.carpool) && (f.key !== 'local' || services.local) && (f.key !== 'bus' || services.bus));
}

export function HomeFaq({ services }: { services: { bus: boolean; carpool: boolean; local: boolean } }) {
  const content = useSiteContent();
  const topics = faqFor(services, content.faq());
  const [topic, setTopic] = useState(topics[0]?.key);
  const [open, setOpen] = useState(0);
  const t = topics.find((x) => x.key === topic) ?? topics[0];
  if (!t) return null;
  return (
    <section aria-labelledby="faq-title">
      <div className="home-head">
        <div><h2 id="faq-title" className="home-title">{content.text('home.faq.title')}</h2><p className="muted">{content.text('home.faq.subtitle')}</p></div>
        <Link to="/faq" className="home-more">All FAQs <Icon name="arrow" size={15} /></Link>
      </div>
      <div className="faq-box">
        <div className="faq-tabs" role="tablist" aria-label="FAQ topics">
          {topics.map((f) => (
            <button key={f.key} role="tab" aria-selected={f.key === topic} className={f.key === topic ? 'on' : ''}
              onClick={() => { setTopic(f.key); setOpen(0); }}>{f.title}</button>
          ))}
        </div>
        <FaqList items={t.items.slice(0, 5)} open={open} onOpen={setOpen} />
      </div>
    </section>
  );
}

export function FaqList({ items, open, onOpen }: { items: { q: string; a: string }[]; open: number; onOpen: (i: number) => void }) {
  return (
    <div className="faq-list">
      {items.map((it, i) => (
        <div key={i} className={'faq-item' + (open === i ? ' open' : '')}>
          <button aria-expanded={open === i} onClick={() => onOpen(open === i ? -1 : i)}>
            <span>{it.q}</span><span aria-hidden="true">{open === i ? '−' : '+'}</span>
          </button>
          {open === i && <p className="muted">{it.a}</p>}
        </div>
      ))}
    </div>
  );
}

/** Small "Bus tickets from <city>" links for search engines, from the popular routes. One city alone is already in Popular routes, so it shows from two. */
export function CityLinks({ routes }: { routes: { fromCityId: number; fromCity: string }[] }) {
  const title = useSiteContent().text('home.cities.title');
  const seen = new Map<string, number>();
  (Array.isArray(routes) ? routes : []).forEach((r) => { if (!seen.has(r.fromCity)) seen.set(r.fromCity, r.fromCityId); });
  if (seen.size < 2) return null;
  return (
    <section className="city-links" aria-labelledby="city-title">
      <h2 id="city-title">{title}</h2>
      <div>{[...seen].slice(0, 12).map(([name, id]) => <Link key={id} to={`/bus/search?from=${id}`}>{name} bus tickets</Link>)}</div>
    </section>
  );
}
