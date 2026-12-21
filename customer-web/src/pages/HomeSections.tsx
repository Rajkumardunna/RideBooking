import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { DEFAULT_REFUND_TIERS, RefundTier, tierRows } from '../lib/company';
import { FAQ } from '../lib/faq';
import { useAsync } from '../ui/components';
import { Icon } from '../ui/Icon';
import { QrCode } from '../ui/QrCode';

/** Platform cancellation tiers from the server (Admin > cancellation rules), with the defaults until they load. */
export function useRefundTiers(): RefundTier[] {
  const { api } = useAuth();
  const r = useAsync(() => api.pub<RefundTier[]>('GET', '/api/public/bus/cancellation-rules').catch(() => [] as RefundTier[]), [api]);
  return Array.isArray(r.data) && r.data.length > 0 ? r.data : DEFAULT_REFUND_TIERS;
}

export function TrustStrip() {
  const items = [
    ['check', 'Verified travels', 'Every bus operator is approved before selling'],
    ['pin', 'Live bus tracking', 'See where your bus is now'],
    ['rupee', 'Easy refunds', 'Cancel online, money back to source'],
    ['chat', 'Help when needed', 'Support tickets and SOS in the app'],
  ] as const;
  return (
    <section className="trust-strip" aria-label="Why people trust RideBooking">
      {items.map(([icon, title, text]) => (
        <div key={title} className="trust-item">
          <span className="trust-icon"><Icon name={icon} size={20} /></span>
          <span><b>{title}</b><span className="muted small">{text}</span></span>
        </div>
      ))}
    </section>
  );
}

export function WhyUs({ operatorSignup }: { operatorSignup?: string }) {
  const items = [
    ['route', 'Any village to any city', 'Boarding points from mandals and villages, not only big bus stands.'],
    ['ticket', 'One ticket for the whole booking', 'One QR for all seats. Share it as a PDF or on WhatsApp.'],
    ['shield', 'Safer travel for women', 'Passenger gender on the seat map, trip sharing and SOS in the app.'],
    ['bike', 'Bus, car and local ride', 'Reach the bus stand with LocalRide, go far by bus or FriendlyRide.'],
  ] as const;
  return (
    <section aria-labelledby="why-title">
      <div className="home-head"><div><h2 id="why-title" className="home-title">Why RideBooking?</h2>
        <p className="muted">Built for people travelling between villages, towns and cities</p></div></div>
      <div className="why-grid">
        {items.map(([icon, title, text]) => (
          <div key={title} className="why-card"><Icon name={icon} size={24} /><b>{title}</b><p className="muted small">{text}</p></div>
        ))}
        {operatorSignup && (
          <a className="why-card why-op" href={operatorSignup} rel="noopener"><Icon name="bus" size={24} /><b>Own a bus?</b>
            <p className="small">Register your travels and sell seats on RideBooking <Icon name="arrow" size={14} /></p></a>
        )}
      </div>
    </section>
  );
}

export function RefundPromise() {
  const rows = tierRows(useRefundTiers());
  return (
    <section className="refund-promise" aria-labelledby="refund-title">
      <span className="refund-shield"><Icon name="shield" size={34} /></span>
      <div>
        <h2 id="refund-title">Our refund promise</h2>
        <p className="muted">Cancel from <b>My trips</b> in two taps. Money goes back to the same UPI, card or bank. If the travels cancel the bus, you get a <b>100% refund</b>.</p>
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
  return (
    <section className="track-band" aria-labelledby="track-title">
      <div>
        <h2 id="track-title">Track your bus live</h2>
        <p>No more calling the driver. Open your ticket and see the bus moving on the map.</p>
        <ul>
          <li>Bus location shared by the bus staff's phone</li>
          <li>Share the live link with family</li>
          <li>Know when the bus is near your boarding point</li>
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
  return (
    <section className="download-band" aria-labelledby="dl-title">
      <div>
        <h2 id="dl-title">Get the RideBooking app</h2>
        <p className="muted">Book faster, get ride alerts, track your bus and keep tickets on your phone. Scan the QR with your phone camera or tap the button.</p>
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
export function faqFor(services: { bus: boolean; carpool: boolean; local: boolean }) {
  return FAQ.filter((f) => (f.key !== 'friendly' || services.carpool) && (f.key !== 'local' || services.local) && (f.key !== 'bus' || services.bus));
}

export function HomeFaq({ services }: { services: { bus: boolean; carpool: boolean; local: boolean } }) {
  const topics = faqFor(services);
  const [topic, setTopic] = useState(topics[0]?.key);
  const [open, setOpen] = useState(0);
  const t = topics.find((x) => x.key === topic) ?? topics[0];
  if (!t) return null;
  return (
    <section aria-labelledby="faq-title">
      <div className="home-head">
        <div><h2 id="faq-title" className="home-title">Questions people ask</h2><p className="muted">Quick answers. Full list on the FAQ page.</p></div>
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
        <div key={it.q} className={'faq-item' + (open === i ? ' open' : '')}>
          <button aria-expanded={open === i} onClick={() => onOpen(open === i ? -1 : i)}>
            <span>{it.q}</span><span aria-hidden="true">{open === i ? '−' : '+'}</span>
          </button>
          {open === i && <p className="muted">{it.a}</p>}
        </div>
      ))}
    </div>
  );
}

/** Small "Bus tickets from <city>" links for search engines, from the popular routes. */
export function CityLinks({ routes }: { routes: { fromCityId: number; fromCity: string }[] }) {
  const seen = new Map<string, number>();
  (Array.isArray(routes) ? routes : []).forEach((r) => { if (!seen.has(r.fromCity)) seen.set(r.fromCity, r.fromCityId); });
  if (seen.size === 0) return null;
  return (
    <section className="city-links" aria-labelledby="city-title">
      <h2 id="city-title">Bus tickets from popular cities</h2>
      <div>{[...seen].slice(0, 12).map(([name, id]) => <Link key={id} to={`/bus/search?from=${id}`}>{name} bus tickets</Link>)}</div>
    </section>
  );
}
