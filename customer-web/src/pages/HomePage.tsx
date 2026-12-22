import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth, staffPortal } from '../lib/auth';
import type { LatestRelease } from './DownloadPage';
import { recentSearches, useServices } from '../lib/data';
import { date as fmtDate, money, today } from '../lib/format';
import { useAsync } from '../ui/components';
import { RichText, useSiteContent } from '../lib/siteContent';
import { BannerAds, HomeBanner, OffersRow, PromoteCard, visibleBanners } from '../ui/BannerAds';
import { BirthdayCard } from '../ui/BirthdayCard';
import { Icon } from '../ui/Icon';
import { BusSearchForm, CarpoolSearchForm } from './SearchForms';
import { CityLinks, DownloadBlock, HomeFaq, LiveTracking, RefundPromise, TrustStrip, WhyUs } from './HomeSections';

interface RouteOption { fromCityId: number; fromCity: string; toCityId: number; toCity: string }
interface Offer { code: string; title: string; description?: string; discountType: string; discountValue: number; maxDiscount?: number; minAmount?: number }

type Tab = 'bus' | 'carpool' | 'local';

export function HomePage() {
  const { api, user, config } = useAuth();
  const nav = useNavigate();
  const apkUrl = (config as { latestRelease?: LatestRelease }).latestRelease?.apkUrl;
  const [picked, setTab] = useState<Tab>('bus');
  const services = useServices(api);
  // Texts: Admin > Website content > Home page.
  const content = useSiteContent();
  const [serviceBus, serviceCarpool, serviceLocal] = content.lines('home.services.text');
  const tabs = ([['bus', 'BookTheBus', 'bus', serviceBus], ['carpool', 'FriendlyRide', 'car', serviceCarpool], ['local', 'LocalRide', 'bike', serviceLocal]] as const)
    .filter(([k]) => services[k]);
  // A service turned off in Admin > Cities has no tab; fall back to the first one shown.
  const tab: Tab | undefined = tabs.some(([k]) => k === picked) ? picked : tabs[0]?.[0];
  const routes = useAsync(() => api.pub<RouteOption[]>('GET', '/api/public/bus/popular-routes'), [api]);
  const offers = useAsync(() => api.pub<Offer[]>('GET', '/api/public/bus/offers'), [api]);
  const banners = useAsync(() => api.pub<HomeBanner[]>('GET', '/api/public/banners').catch(() => [] as HomeBanner[]), [api]);
  const ads = visibleBanners(banners.data ?? [], services);
  const recent = recentSearches();
  const hasRecent = recent.length > 0;
  const hasRoutes = (routes.data?.length ?? 0) > 0;
  const hasOffers = (offers.data?.length ?? 0) > 0;
  // One to three routes fit beside the recent searches, so the row has no empty side; more routes get their own wide grid.
  const quickCols = hasRecent && hasRoutes && hasOffers && routes.data!.length <= 3 ? ' three' : (hasRecent || hasRoutes) && hasOffers ? ' two' : '';
  const portal = user ? staffPortal(user.roles) : null;
  const hour = new Date().getHours();
  const greet = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
  const [leadBus, leadCarpool, leadLocal] = content.lines('home.hero.lead');
  const localCta = content.items('home.local.cta')[0];
  const [titleRecent, titleRoutes, titleOffers] = content.lines('home.sections.titles');
  const [helpSafety, helpSupport, helpApp, helpRegister] = content.items('home.help.items');

  return (
    <>
      <section className="hero">
        <div className="container">
          <div className="hero-copy">
            <p className="eyebrow">{user ? `${greet}, ${user.fullName.split(' ')[0]}` : tabs.map(([k]) => ({ bus: 'Bus', carpool: 'Carpool', local: 'Local rides' })[k]).join(' · ')}</p>
            <h1>{content.text('home.hero.title')}</h1>
            <p className="lead">{[services.bus && leadBus, services.carpool && leadCarpool, services.local && leadLocal]
              .filter(Boolean).join(', ').replace(/^./, (c) => c.toUpperCase())}.
              {!user && ' ' + content.text('home.hero.guest_note')}</p>
            {apkUrl && (
              <div className="hero-app">
                <a className="btn btn-lg hero-app-btn" href={apkUrl} rel="noopener" download><Icon name="download" />Download the Android app</a>
                <Link className="hero-app-help" to="/download">Free · How to install</Link>
              </div>
            )}
          </div>
          <div className="search-card">
            {/* The three services are the main choice of the site: big tiles that also switch the search form. */}
            <div className={'svc-tabs n' + tabs.length} role="tablist" aria-label="Choose a service">
              {tabs.map(([k, l, i, sub]) => (
                <button key={k} role="tab" aria-selected={tab === k} aria-label={l} className={'svc-tab st-' + k + (tab === k ? ' on' : '')} onClick={() => setTab(k)}>
                  <span className="svc-tab-icon"><Icon name={i} size={26} /></span>
                  <span className="svc-tab-text"><span className="svc-tab-title">{l}</span><span className="svc-tab-sub">{sub}</span></span>
                </button>
              ))}
            </div>
            <div role="tabpanel">
              {tab === 'bus' && <BusSearchForm />}
              {tab === 'carpool' && <CarpoolSearchForm />}
              {tab === 'local' && (
                <div className="local-cta">
                  <div>
                    <h2>{localCta.title}</h2>
                    <p className="muted"><RichText text={localCta.text} /></p>
                  </div>
                  <button className="btn btn-primary btn-lg" onClick={() => nav('/ride')}><Icon name="pin" />Choose pickup and drop</button>
                </div>
              )}
            </div>
          </div>
        </div>
      </section>

      {/*
        Order (21-Dec-2026): 1) search + services (hero), 2) quick picks: recent searches, popular routes and bus offers,
        3) ads: banner, "Offers near you", Promote my business, 4) trust: trust strip, Why RideBooking, refund promise,
        5) live tracking and app download side by side, 6) help: FAQ, help cards, city links. Texts: Admin > Website content > Home page.
      */}
      <div className="container page home-page">
        {portal && (
          <div className="alert alert-info">You also have access to the <b>{portal}</b>. That is a separate website for staff; this site is for booking trips.</div>
        )}
        {user?.roles.includes('DRIVER') && (
          <div className="alert alert-info">Driver tools (going online, ride requests, earnings) are in the RideBooking mobile app.</div>
        )}

        {services.bus && <BirthdayCard />}

        {(hasRecent || hasRoutes || hasOffers) && (
          <div className={'home-zone quick-zone' + quickCols}>
            {(hasRecent || hasRoutes) && (
              <div className="quick-col">
                {hasRecent && (
                  <section>
                    <h2 className="section-title">{titleRecent}</h2>
                    <div className="chips">
                      {recent.map((r) => (
                        <Link key={r.kind + r.from + r.to} className="chip"
                          to={r.kind === 'bus' ? `/bus/search?from=${r.from}&to=${r.to}&date=${r.date < today() ? today() : r.date}&pax=1`
                            : `/carpool?from=${r.from}&to=${r.to}&date=${r.date < today() ? today() : r.date}&seats=1`}>
                          <Icon name={r.kind === 'bus' ? 'bus' : 'car'} size={16} />{r.fromName} → {r.toName}<span className="muted">· {fmtDate(r.date)}</span>
                        </Link>
                      ))}
                    </div>
                  </section>
                )}
                {hasRoutes && (
                  <section>
                    <h2 className="section-title">{titleRoutes}</h2>
                    <div className="route-grid">
                      {routes.data!.slice(0, 8).map((r) => (
                        <Link key={r.fromCityId + '-' + r.toCityId} className="route-card" to={`/bus/search?from=${r.fromCityId}&to=${r.toCityId}&date=${today()}&pax=1`}>
                          <span>{r.fromCity}</span><Icon name="arrow" size={16} /><span>{r.toCity}</span>
                        </Link>
                      ))}
                    </div>
                  </section>
                )}
              </div>
            )}
            {hasOffers && (
              <section className="quick-col">
                <h2 className="section-title">{titleOffers}</h2>
                <OffersCarousel offers={offers.data!} />
              </section>
            )}
          </div>
        )}

        <div className="home-zone ads-zone">
          {ads.length > 0 && <div className="top-banner"><BannerAds api={api} banners={ads} /></div>}
          <OffersRow api={api} banners={ads} />
          <PromoteCard />
        </div>

        <div className="home-zone trust-zone">
          <TrustStrip />
          <WhyUs operatorSignup={config.portals?.operator} />
          {services.bus && <RefundPromise />}
        </div>

        <div className={'home-zone app-zone' + (services.bus ? ' two' : '')}>
          {services.bus && <LiveTracking />}
          <DownloadBlock apkUrl={apkUrl} />
        </div>

        <div className="home-zone help-zone">
          <HomeFaq services={services} />
          <section aria-labelledby="help-title">
            <h2 id="help-title" className="home-title">{content.text('home.help.title')}</h2>
            <div className="help-row">
              <div className="help-card">
                <Icon name="shield" size={22} />
                <div><b>{helpSafety.title}</b><div className="muted small"><RichText text={helpSafety.text} /></div></div>
              </div>
              <Link className="help-card" to={user ? '/support' : '/login?next=%2Fsupport'}>
                <Icon name="chat" size={22} />
                <div><b>{helpSupport.title}</b><div className="muted small"><RichText text={helpSupport.text} /></div></div>
              </Link>
              <Link className="help-card" to="/download">
                <Icon name="download" size={22} />
                <div><b>{helpApp.title}</b><div className="muted small"><RichText text={helpApp.text} /></div></div>
              </Link>
              {!user && (
                <Link className="help-card accent" to="/register">
                  <Icon name="user" size={22} />
                  <div><b>{helpRegister.title}</b><div className="muted small"><RichText text={helpRegister.text} /></div></div>
                </Link>
              )}
            </div>
          </section>
          <CityLinks routes={routes.data ?? []} />
        </div>
      </div>
    </>
  );
}

/**
 * Offers that slide by themselves every few seconds (and back to the first after the last). The visitor can also
 * use the arrows or the dots, or scroll sideways; sliding pauses while the pointer is over the offers.
 */
export function OffersCarousel({ offers, every = 4000 }: { offers: Offer[]; every?: number }) {
  const list = offers.slice(0, 10);
  const track = useRef<HTMLDivElement>(null);
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const go = (i: number) => {
    const n = (i + list.length) % list.length;
    setIndex(n);
    const el = track.current?.children[n] as HTMLElement | undefined;
    if (track.current && el) track.current.scrollTo?.({ left: el.offsetLeft - track.current.offsetLeft, behavior: 'smooth' });
  };
  useEffect(() => {
    if (paused || list.length < 2) return;
    const t = setInterval(() => go(index + 1), every);
    return () => clearInterval(t);
  }, [index, paused, list.length, every]);
  return (
    <div className="offer-carousel" onMouseEnter={() => setPaused(true)} onMouseLeave={() => setPaused(false)}
      aria-roledescription="carousel" aria-label="Offers">
      <div className="offer-track" ref={track}>
        {list.map((o, i) => (
          <div key={o.code} className={'offer' + (i === index ? ' current' : '')} aria-roledescription="slide" aria-label={`Offer ${i + 1} of ${list.length}`}>
            <div className="offer-val">{o.discountType === 'PERCENT' ? `${Number(o.discountValue)}% off` : `${money(o.discountValue)} off`}</div>
            <div className="offer-title">{o.title}</div>
            {o.description && <div className="small">{o.description}</div>}
            <div className="offer-code">Code <b>{o.code}</b>{o.minAmount ? ` · min ${money(o.minAmount)}` : ''}<CopyCode code={o.code} /></div>
          </div>
        ))}
      </div>
      {list.length > 1 && (
        <div className="offer-nav">
          <button type="button" className="btn btn-sm" aria-label="Previous offer" onClick={() => go(index - 1)}>‹</button>
          {list.map((o, i) => (
            <button key={o.code} type="button" className={'dot' + (i === index ? ' on' : '')} aria-label={`Show offer ${i + 1}`} aria-current={i === index}
              onClick={() => go(i)} />
          ))}
          <button type="button" className="btn btn-sm" aria-label="Next offer" onClick={() => go(index + 1)}>›</button>
        </div>
      )}
    </div>
  );
}

/** Copies an offer code so the visitor can paste it on the payment screen. */
function CopyCode({ code }: { code: string }) {
  const [done, setDone] = useState(false);
  return (
    <button type="button" className="copy-code" aria-label={`Copy code ${code}`}
      onClick={() => { void navigator.clipboard?.writeText(code).then(() => setDone(true), () => undefined); setTimeout(() => setDone(false), 2000); }}>
      {done ? 'Copied' : 'Copy'}
    </button>
  );
}
