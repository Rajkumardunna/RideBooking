import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth, staffPortal } from '../lib/auth';
import { recentSearches } from '../lib/data';
import { date as fmtDate, money, today } from '../lib/format';
import { useAsync } from '../ui/components';
import { Icon } from '../ui/Icon';
import { BusSearchForm, CarpoolSearchForm } from './SearchForms';

interface RouteOption { fromCityId: number; fromCity: string; toCityId: number; toCity: string }
interface Offer { code: string; title: string; description?: string; discountType: string; discountValue: number; maxDiscount?: number; minAmount?: number }

type Tab = 'bus' | 'carpool' | 'local';

export function HomePage() {
  const { api, user } = useAuth();
  const nav = useNavigate();
  const [tab, setTab] = useState<Tab>('bus');
  const routes = useAsync(() => api.pub<RouteOption[]>('GET', '/api/public/bus/popular-routes'), [api]);
  const offers = useAsync(() => api.pub<Offer[]>('GET', '/api/public/bus/offers'), [api]);
  const recent = recentSearches();
  const portal = user ? staffPortal(user.roles) : null;
  const hour = new Date().getHours();
  const greet = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';

  return (
    <>
      <section className="hero">
        <div className="container">
          <div className="hero-copy">
            <p className="eyebrow">{user ? `${greet}, ${user.fullName.split(' ')[0]}` : 'Bus · Carpool · Local rides'}</p>
            <h1>Where are you going today?</h1>
            <p className="lead">Book intercity buses, share a car ride between cities, or get a Bike, Auto or Cab across town.
              {!user && ' Look around freely — sign in only when you book.'}</p>
          </div>
          <div className="search-card">
            <div className="seg" role="tablist" aria-label="Choose a service">
              {([['bus', 'BookTheBus', 'bus'], ['carpool', 'FriendlyRide', 'car'], ['local', 'LocalRide', 'bike']] as const).map(([k, l, i]) => (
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

      <div className="container page">
        {portal && (
          <div className="alert alert-info">You also have access to the <b>{portal}</b>. That is a separate website for staff; this site is for booking trips.</div>
        )}
        {user?.roles.includes('DRIVER') && (
          <div className="alert alert-info">Driver tools (going online, ride requests, earnings) are in the RideBooking mobile app.</div>
        )}

        <section className="services" aria-label="Services">
          <ServiceCard to="/bus/search" icon="bus" tone="bus" title="BookTheBus" text="Compare operators, pick seats, choose boarding points and get an e-ticket." />
          <ServiceCard to="/carpool" icon="car" tone="carpool" title="FriendlyRide" text="Share a car between cities with verified drivers. Offer your price per seat." />
          <ServiceCard to="/ride" icon="bike" tone="local" title="LocalRide" text="Bike, Auto or Cab inside the city. See the fare before you book." />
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
            <div className="offer-grid">
              {offers.data!.slice(0, 6).map((o) => (
                <div key={o.code} className="offer">
                  <div className="offer-val">{o.discountType === 'PERCENT' ? `${Number(o.discountValue)}% off` : `${money(o.discountValue)} off`}</div>
                  <div className="offer-title">{o.title}</div>
                  {o.description && <div className="small">{o.description}</div>}
                  <div className="offer-code">Code <b>{o.code}</b>{o.minAmount ? ` · min ${money(o.minAmount)}` : ''}</div>
                </div>
              ))}
            </div>
          </section>
        )}

        <section className="help-row" aria-label="Help">
          <div className="help-card">
            <Icon name="shield" size={22} />
            <div><b>Travel safely</b><div className="muted small">Share your trip and use SOS in the mobile app. In an emergency call 112.</div></div>
          </div>
          <Link className="help-card" to={user ? '/support' : '/login?next=%2Fsupport'}>
            <Icon name="chat" size={22} />
            <div><b>Help & support</b><div className="muted small">Raise a ticket about a booking, payment or refund.</div></div>
          </Link>
          {!user && (
            <Link className="help-card accent" to="/register">
              <Icon name="user" size={22} />
              <div><b>Create a free account</b><div className="muted small">Book, pay and see all your trips on web and mobile.</div></div>
            </Link>
          )}
        </section>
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
