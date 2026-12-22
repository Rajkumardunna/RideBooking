import React, { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import type { ApiClient } from '../lib/api';
import type { Services } from '../lib/data';
import { RichText, useSiteContent } from '../lib/siteContent';
import { AdMedia, adVideo } from './AdMedia';
import { AdSoundButton } from './adSound';

/** A banner with a video stays longer before sliding on, so the short video can be seen. */
export const VIDEO_SLIDE_MS = 15000;

/** Banner ad from Admin > Banner Ads (GET /api/public/banners). */
export interface HomeBanner {
  id: number; title: string; subtitle?: string | null; buttonLabel?: string | null; imageUrl: string; linkUrl?: string | null; service: string; cityId?: number | null;
  /** Optional video (see AdMedia): FILE = uploaded MP4, YOUTUBE = youtubeId. */
  videoType?: string | null; videoUrl?: string | null; youtubeId?: string | null;
}

const SERVICE_KEY: Record<string, keyof Services | undefined> = { BUS: 'bus', FRIENDLY_RIDE: 'carpool', LOCAL_RIDE: 'local' };

/** Banners for services that are shown here (a LocalRide ad is hidden where LocalRide is off). */
export function visibleBanners(list: HomeBanner[], services: Services): HomeBanner[] {
  if (!Array.isArray(list)) return [];
  return list.filter((b) => { const k = SERVICE_KEY[b.service]; return !k || services[k]; }).slice(0, 10);
}

/** Only https/http addresses and phone calls (tel:) open outside; a path opens a page of this site. Anything else is not a link. */
export function bannerTarget(link?: string | null): { internal?: string; external?: string } {
  const l = (link ?? '').trim();
  if (/^https?:\/\/\S+$/i.test(l) || /^tel:\+?\d{6,15}$/i.test(l)) return { external: l };
  if (/^\/[^/\s]\S*$|^\/$/.test(l)) return { internal: l };
  return {};
}

/**
 * Sliding picture banners on the home page: left/right arrow buttons, clickable dots, swipe on touch screens,
 * keyboard ← →. Pauses on hover. Taps are counted for the advertiser.
 */
export function BannerAds({ api, banners, every = 5000 }: { api: ApiClient; banners: HomeBanner[]; every?: number }) {
  const track = useRef<HTMLDivElement>(null);
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const go = (i: number) => {
    const n = (i + banners.length) % banners.length;
    setIndex(n);
    const el = track.current?.children[n] as HTMLElement | undefined;
    if (track.current && el) track.current.scrollTo?.({ left: el.offsetLeft - track.current.offsetLeft, behavior: 'smooth' });
  };
  // A swipe (or scroll) moves the track: keep the dots in step with the slide that is showing
  const onScroll = () => {
    const t = track.current;
    if (!t || !t.clientWidth) return;
    const n = Math.round(t.scrollLeft / t.clientWidth);
    if (n !== index && n >= 0 && n < banners.length) setIndex(n);
  };
  useEffect(() => {
    if (paused || banners.length < 2) return;
    const wait = banners[index] && adVideo(banners[index]) ? Math.max(every, VIDEO_SLIDE_MS) : every;
    const t = setInterval(() => go(index + 1), wait);
    return () => clearInterval(t);
  }, [index, paused, banners.length, every]);
  if (banners.length === 0) return null;
  return (
    <section className="banner-ads" aria-roledescription="carousel" aria-label="Featured" onMouseEnter={() => setPaused(true)} onMouseLeave={() => setPaused(false)}
      onKeyDown={(e) => { if (e.key === 'ArrowLeft') go(index - 1); if (e.key === 'ArrowRight') go(index + 1); }}>
      <div className={"banner-stage" + (banners.length > 1 ? " has-arrows" : "")}>
      <div className="banner-track" ref={track} onScroll={onScroll} onTouchStart={() => setPaused(true)}>
        {banners.map((b, i) => (
          <div key={b.id} className="banner-slide" aria-roledescription="slide" aria-label={`${i + 1} of ${banners.length}: ${b.title}`}>
            <AdLink api={api} b={b}>
              <AdMedia ad={b} abs={(u) => api.abs(u)} alt={b.title} eager={i === 0} spot={{ place: 'banner', id: b.id }} />
              <span className="banner-text">
                <span className="banner-title">{b.title}</span>
                {b.subtitle && <span className="banner-sub">{b.subtitle}</span>}
                {bannerTarget(b.linkUrl).internal || bannerTarget(b.linkUrl).external ? <span className="banner-cta">{b.buttonLabel || 'View'}</span> : null}
              </span>
            </AdLink>
            <span className="banner-ad-label">Ad</span>
            {adVideo(b) && <AdSoundButton spot={{ place: 'banner', id: b.id }} title={b.title} />}
          </div>
        ))}
      </div>
      {banners.length > 1 && (
        <>
          <button type="button" className="banner-arrow prev" aria-label="Previous banner" onClick={() => go(index - 1)}>‹</button>
          <button type="button" className="banner-arrow next" aria-label="Next banner" onClick={() => go(index + 1)}>›</button>
        </>
      )}
      </div>
      {banners.length > 1 && (
        <div className="offer-nav banner-dots">
          {banners.map((b, i) => (
            <button key={b.id} type="button" className={'dot' + (i === index ? ' on' : '')} aria-label={`Show banner ${i + 1}`} aria-current={i === index} onClick={() => go(i)} />
          ))}
        </div>
      )}
    </section>
  );
}

/** Counts the tap for the advertiser (no sign-in needed). */
function countTap(api: ApiClient, b: HomeBanner) { void api.pub('POST', `/api/public/banners/${b.id}/click`).catch(() => undefined); }

/** The ad's link: a page of this site, an outside website / WhatsApp / phone call, or nothing. */
function AdLink({ api, b, className, children }: { api: ApiClient; b: HomeBanner; className?: string; children: React.ReactNode }) {
  const t = bannerTarget(b.linkUrl);
  if (t.internal) return <Link className={className} to={t.internal} onClick={() => countTap(api, b)}>{children}</Link>;
  if (t.external) return <a className={className} href={t.external} target={t.external.startsWith('tel:') ? undefined : '_blank'} rel="noopener noreferrer sponsored" onClick={() => countTap(api, b)}>{children}</a>;
  return <div className={className}>{children}</div>;
}

/** "Offers near you": every live ad as a card (photo, Ad tag, title, one line, button) in a row that scrolls with arrows. */
export function OffersRow({ api, banners }: { api: ApiClient; banners: HomeBanner[] }) {
  const track = useRef<HTMLDivElement>(null);
  // Texts: Admin > Website content > Home page.
  const [title, subtitle] = useSiteContent().lines('home.ads.titles');
  if (banners.length === 0) return null;
  const scroll = (dir: number) => {
    const el = track.current;
    if (el) el.scrollBy?.({ left: dir * Math.max(240, el.clientWidth * 0.8), behavior: 'smooth' });
  };
  return (
    <section className="ad-offers" aria-label={title}>
      <div className="ad-offers-head">
        <div><h2 className="section-title">{title}</h2>{subtitle && <p className="muted small">{subtitle}</p>}</div>
        {banners.length > 1 && (
          <div className="ad-arrows">
            <button type="button" className="ad-arrow" aria-label="Previous offers" onClick={() => scroll(-1)}>‹</button>
            <button type="button" className="ad-arrow" aria-label="More offers" onClick={() => scroll(1)}>›</button>
          </div>
        )}
      </div>
      <div className="ad-track" ref={track}>
        {banners.map((b) => {
          const t = bannerTarget(b.linkUrl);
          return (
            <div key={b.id} className="ad-card-wrap">
            <AdLink api={api} b={b} className="ad-card">
              <span className="ad-card-img"><AdMedia ad={b} abs={(u) => api.abs(u)} spot={{ place: 'offers', id: b.id }} /><span className="banner-ad-label left">Ad</span></span>
              <span className="ad-card-body">
                <span className="ad-card-title">{b.title}</span>
                <span className="ad-card-sub muted small">{b.subtitle || '\u00a0'}</span>
                <span className="ad-card-foot">{t.internal || t.external ? <span className="btn btn-primary btn-sm">{b.buttonLabel || 'View'}</span> : <span />}<span className="muted small">Sponsored</span></span>
              </span>
            </AdLink>
            {adVideo(b) && <AdSoundButton spot={{ place: 'offers', id: b.id }} title={b.title} />}
            </div>
          );
        })}
      </div>
    </section>
  );
}

/** Invitation for businesses to advertise (opens Promote my business). */
export function PromoteCard() {
  // Texts: Admin > Website content > Home page.
  const content = useSiteContent();
  const card = content.items('home.promote.card')[0];
  return (
    <Link to="/promote" className="promote-card">
      <span className="promote-icon" aria-hidden="true">📣</span>
      <span><b>{card.title}</b><span className="muted small" style={{ display: 'block' }}><RichText text={card.text} /></span></span>
      <span className="btn btn-primary">{content.text('home.promote.button')}</span>
    </Link>
  );
}
