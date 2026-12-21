import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth, staffPortal } from '../lib/auth';
import type { LatestRelease } from './DownloadPage';
import { recentSearches, useServices } from '../lib/data';
import { date as fmtDate, money, today } from '../lib/format';
import { useAsync } from '../ui/components';
import { BannerAds, HomeBanner, OffersRow, PromoteCard, visibleBanners } from '../ui/BannerAds';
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
  const tabs = ([['bus', 'BookTheBus', 'bus'], ['carpool', 'FriendlyRide', 'car'], ['local', 'LocalRide', 'bike']] as const)
    .filter(([k]) => services[k]);
  // A service turned off in Admin > Cities has no tab; fall back to the first one shown.
  const tab: Tab | undefined = tabs.some(([k]) => k === picked) ? picked : tabs[0]?.[0];
  const routes = useAsync(() => api.pub<RouteOption[]>('GET', '/api/public/bus/popular-routes'), [api]);
  const offers = useAsync(() => api.pub<Offer[]>('GET', '/api/public/bus/offers'), [api]);
  const banners = useAsync(() => api.pub<HomeBanner[]>('GET', '/api/public/banners').catch(() => [] as HomeBanner[]), [api]);
  const ads = visibleBanners(banners.data ?? [], services);
  const recent = recentSearches();
  const portal = user ? staffPortal(user.roles) : null;
  const hour = new Date().getHours();
  const greet = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';

  return (
    <>
      {ads.length > 0 && <div className="container top-banner"><BannerAds api={api} banners={ads} /></div>}
      <section className="hero">
        <div className="container">
          <div className="hero-copy">
            <p className="eyebrow">{user ? `${greet}, ${user.fullName.split(' ')[0]}` : tabs.map(([k]) => ({ bus: 'Bus', carpool: 'Carpool', local: 'Local rides' })[k]).join(' · ')}</p>
            <h1>Where are you going today?</h1>
            <p className="lead">{[services.bus && 'Book intercity buses', services.carpool && 'share a car ride between cities', services.local && 'get a Bike, Auto or Cab across town']
              .filter(Boolean).join(', ').replace(/^./, (c) => c.toUpperCase())}.
              {!user && ' Look around freely — sign in only when you book.'}</p>
            {apkUrl && (
              <div className="hero-app">
                <a className="btn btn-lg hero-app-btn" href={apkUrl} rel="noopener" download><Icon name="download" />Download the Android app</a>
                <Link className="hero-app-help" to="/download">Free · How to install</Link>
              </div>
            )}
          </div>
          <div className="search-card">
            <div className="seg" role="tablist" aria-label="Choose a service">
              {tabs.map(([k, l, i]) => (
                <button key={k} role="tab" aria-selected={tab === k} className={'seg-btn' + (tab === k ? ' on' : '')} onClick={() => setTab(k)}>
                  <Icon name={i} size={18} /><span>{l}</span>
                </button>
              ))}
            </div>
            <div role="tabpanel">
              {tab === 'bus' && <BusSearchForm />}
              {tab === 'carpool' && <CarpoolSearchForm />}
              {tab === 'local' && (
                <div className="local-cta">
                  <div>
                    <h2>Bike · Auto · Cab in your city</h2>
                    <p className="muted">Pick your pickup and drop on the map, compare fares for all three, then book.</p>
                  </div>
                  <button className="btn btn-primary btn-lg" onClick={() => nav('/ride')}><Icon name="pin" />Choose pickup and drop</button>
                </div>
              )}
            </div>
          </div>
        </div>
      </section>

      <div className="container page home-page">
        <TrustStrip />
        {portal && (
          <div className="alert alert-info">You also have access to the <b>{portal}</b>. That is a separate website for staff; this site is for booking trips.</div>
        )}
        {user?.roles.includes('DRIVER') && (
          <div className="alert alert-info">Driver tools (going online, ride requests, earnings) are in the RideBooking mobile app.</div>
        )}

        <OffersRow api={api} banners={ads} />

        <section className="services" aria-label="Services">
          {services.bus && <ServiceCard to="/bus/search" icon="bus" tone="bus" title="BookTheBus" text="Compare operators, pick seats, choose boarding points and get an e-ticket." />}
          {services.carpool && <ServiceCard to="/carpool" icon="car" tone="carpool" title="FriendlyRide" text="Share a car between cities with verified drivers. Offer your price per seat." />}
          {services.local && <ServiceCard to="/ride" icon="bike" tone="local" title="LocalRide" text="Bike, Auto or Cab inside the city. See the fare before you book." />}
        </section>

        {recent.length > 0 && (
          <section>
            <h2 className="section-title">Recent searches</h2>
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

        {(routes.data?.length ?? 0) > 0 && (
          <section>
            <h2 className="section-title">Popular bus routes</h2>
            <div className="route-grid">
              {routes.data!.slice(0, 8).map((r) => (
                <Link key={r.fromCityId + '-' + r.toCityId} className="route-card" to={`/bus/search?from=${r.fromCityId}&to=${r.toCityId}&date=${today()}&pax=1`}>
                  <span>{r.fromCity}</span><Icon name="arrow" size={16} /><span>{r.toCity}</span>
                </Link>
              ))}
            </div>
          </section>
        )}

        {(offers.data?.length ?? 0) > 0 && (
          <section>
            <h2 className="section-title">Offers on BookTheBus</h2>
            <OffersCarousel offers={offers.data!} />
          </section>
        )}

        <PromoteCard />

        <section className="help-row" aria-label="Help">
          <div className="help-card">
            <Icon name="shield" size={22} />
            <div><b>Travel safely</b><div className="muted small">Share your trip and use SOS in the mobile app. In an emergency call 112.</div></div>
          </div>
          <Link className="help-card" to={user ? '/support' : '/login?next=%2Fsupport'}>
            <Icon name="chat" size={22} />
            <div><b>Help & support</b><div className="muted small">Raise a ticket about a booking, payment or refund.</div></div>
          </Link>
          <Link className="help-card" to="/download">
            <Icon name="download" size={22} />
            <div><b>Get the Android app</b><div className="muted small">Free download. Book and track rides on your phone.</div></div>
          </Link>
          {!user && (
            <Link className="help-card accent" to="/register">
              <Icon name="user" size={22} />
              <div><b>Create a free account</b><div className="muted small">Book, pay and see all your trips on web and mobile.</div></div>
            </Link>
          )}
        </section>

        <WhyUs operatorSignup={config.portals?.operator} />
        {services.bus && <RefundPromise />}
        {services.bus && <LiveTracking />}
        <DownloadBlock apkUrl={apkUrl} />
        <HomeFaq services={services} />
        <CityLinks routes={routes.data ?? []} />
      </div>
    </>
  );
}

function ServiceCard({ to, icon, tone, title, text }: { to: string; icon: string; tone: string; title: string; text: string }) {
  return (
    <Link to={to} className={'service svc-' + tone}>
      <span className="service-icon"><Icon name={icon} size={24} /></span>
      <span className="service-title">{title}</span>
      <span className="muted small">{text}</span>
      <span className="service-go">Open <Icon name="arrow" size={15} /></span>
    </Link>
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
