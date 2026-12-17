import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import type { ApiClient } from '../lib/api';
import type { Services } from '../lib/data';

/** Banner ad from Admin > Banner Ads (GET /api/public/banners). */
export interface HomeBanner { id: number; title: string; imageUrl: string; linkUrl?: string | null; service: string; cityId?: number | null }

const SERVICE_KEY: Record<string, keyof Services | undefined> = { BUS: 'bus', FRIENDLY_RIDE: 'carpool', LOCAL_RIDE: 'local' };

/** Banners for services that are shown here (a LocalRide ad is hidden where LocalRide is off). */
export function visibleBanners(list: HomeBanner[], services: Services): HomeBanner[] {
  if (!Array.isArray(list)) return [];
  return list.filter((b) => { const k = SERVICE_KEY[b.service]; return !k || services[k]; }).slice(0, 10);
}

/** Only https/http addresses open outside; a path opens a page of this site. Anything else is not a link. */
export function bannerTarget(link?: string | null): { internal?: string; external?: string } {
  const l = (link ?? '').trim();
  if (/^https?:\/\/\S+$/i.test(l)) return { external: l };
  if (/^\/[^/\s]\S*$|^\/$/.test(l)) return { internal: l };
  return {};
}

/** Sliding picture banners on the home page (pauses on hover; dots to jump). Taps are counted for the advertiser. */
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
  useEffect(() => {
    if (paused || banners.length < 2) return;
    const t = setInterval(() => go(index + 1), every);
    return () => clearInterval(t);
  }, [index, paused, banners.length, every]);
  if (banners.length === 0) return null;
  const count = (b: HomeBanner) => { void api.pub('POST', `/api/public/banners/${b.id}/click`).catch(() => undefined); };
  return (
    <section className="banner-ads" aria-roledescription="carousel" aria-label="Featured" onMouseEnter={() => setPaused(true)} onMouseLeave={() => setPaused(false)}>
      <div className="banner-track" ref={track}>
        {banners.map((b, i) => {
          const img = <img src={b.imageUrl} alt={b.title} loading={i === 0 ? 'eager' : 'lazy'} />;
          const t = bannerTarget(b.linkUrl);
          return (
            <div key={b.id} className="banner-slide" aria-roledescription="slide" aria-label={`${i + 1} of ${banners.length}: ${b.title}`}>
              {t.internal ? <Link to={t.internal} onClick={() => count(b)}>{img}</Link>
                : t.external ? <a href={t.external} target="_blank" rel="noopener noreferrer sponsored" onClick={() => count(b)}>{img}</a>
                : img}
              <span className="banner-ad-label">Ad</span>
            </div>
          );
        })}
      </div>
      {banners.length > 1 && (
        <div className="offer-nav">
          {banners.map((b, i) => (
            <button key={b.id} type="button" className={'dot' + (i === index ? ' on' : '')} aria-label={`Show banner ${i + 1}`} aria-current={i === index} onClick={() => go(i)} />
          ))}
        </div>
      )}
    </section>
  );
}
