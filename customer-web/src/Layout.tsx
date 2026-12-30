import { EnvBadge } from './ui/EnvBadge';
import { useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth, useTheme } from './lib/auth';
import { useServices } from './lib/data';
import { customerBookingOn } from './lib/launch';
import { Toaster } from './ui/components';
import { BrandMark, Icon } from './ui/Icon';
import { companyFrom } from './lib/company';
import { RichText, useSiteContent } from './lib/siteContent';

const MAIN = [
  { key: 'bus', to: '/bus/search', match: '/bus', label: 'BookTheBus', icon: 'bus' },
  { key: 'carpool', to: '/carpool', match: '/carpool', label: 'FriendlyRide', icon: 'car' },
  { key: 'local', to: '/ride', match: '/ride', label: 'LocalRide', icon: 'bike' },
] as const;

export function Layout() {
  const { api, user, config } = useAuth();
  const { mode, setMode } = useTheme();
  const loc = useLocation();
  const [menu, setMenu] = useState(false);
  useEffect(() => { setMenu(false); window.scrollTo?.(0, 0); }, [loc.pathname]);
  const dark = mode === 'DARK' || (mode === 'SYSTEM' && !!window.matchMedia?.('(prefers-color-scheme: dark)').matches);
  const first = user?.fullName?.split(' ')[0];
  const services = useServices(api);
  // Customer booking off (Admin > Launch offer): no booking links and no customer sign-up anywhere.
  const booking = customerBookingOn(config);
  const main = booking ? MAIN.filter((m) => services[m.key]) : [];
  const content = useSiteContent();

  return (
    <div className="site">
      <a className="skip" href="#main">Skip to content</a>
      <header className="site-head">
        <div className="container head-row">
          <Link to="/" className="logo" aria-label="RideBooking home"><BrandMark size={34} /><span>RideBooking</span></Link>
          <nav className="main-nav" aria-label="Services">
            {main.map((m) => (
              <NavLink key={m.to} to={m.to} className={() => 'nav-pill' + (loc.pathname.startsWith(m.match) ? ' active' : '')}>
                <Icon name={m.icon} size={17} />{m.label}
              </NavLink>
            ))}
          </nav>
          <div className="head-actions">
            <EnvBadge api={api} />
            <NavLink to="/download" className="btn btn-ghost app-btn" aria-label="Download App"><Icon name="download" /><span className="hide-sm">Download App</span></NavLink>
            <button className="btn btn-ghost icon-btn" aria-label={dark ? 'Use light theme' : 'Use dark theme'}
              onClick={() => setMode(dark ? 'LIGHT' : 'DARK')}>
              <Icon name={dark ? 'sun' : 'moon'} />
            </button>
            {user ? (
              <>
                {booking && <NavLink to="/trips" className="btn btn-ghost hide-sm">My trips</NavLink>}
                <NavLink to="/notifications" className="btn btn-ghost" aria-label="Notifications"><Icon name="bell" /></NavLink>
                <NavLink to="/account" className="avatar-btn" aria-label="Account">
                  <span className="avatar">{(first ?? '?').charAt(0).toUpperCase()}</span><span className="hide-sm">{first}</span>
                </NavLink>
              </>
            ) : (
              <>
                <Link to={'/login?next=' + encodeURIComponent(loc.pathname + loc.search)} className="btn btn-ghost">Sign in</Link>
                {booking && <Link to="/register" className="btn btn-primary hide-sm">Create account</Link>}
              </>
            )}
            <button className="btn btn-ghost icon-btn show-sm" aria-label="Open menu" aria-expanded={menu} onClick={() => setMenu(!menu)}><Icon name="menu" /></button>
          </div>
        </div>
        {menu && (
          <nav className="mobile-menu container" aria-label="Menu">
            {main.map((m) => <Link key={m.to} to={m.to}><Icon name={m.icon} />{m.label}</Link>)}
            {user ? <><Link to="/trips"><Icon name="ticket" />My trips</Link><Link to="/support"><Icon name="chat" />Help & support</Link><Link to="/safety"><Icon name="shield" />Safety & SOS</Link></>
              : booking && <Link to="/register"><Icon name="user" />Create account</Link>}
            <Link to="/download"><Icon name="download" />Get the app</Link>
            <Link to="/promote"><Icon name="star" />Promote my business</Link>
          </nav>
        )}
      </header>

      <main id="main" className="site-main"><Outlet /></main>

      <footer className="site-foot">
        <div className="container foot-grid">
          <div className="foot-brand">
            <div className="logo"><BrandMark size={30} /><span>RideBooking</span></div>
            <p><RichText text={content.text('footer.blurb')} /></p>
            <p className="small"><RichText text={content.text('footer.emergency')} /></p>
          </div>
          <div>
            <h2 className="foot-h">{booking ? 'Services' : 'App'}</h2>
            <ul className="foot-list">
              {main.map((m) => <li key={m.to}><Link to={m.to}>{m.label}</Link></li>)}
              <li><Link to="/download">Download the app</Link></li>
            </ul>
          </div>
          <div>
            <h2 className="foot-h">Company</h2>
            <ul className="foot-list">
              <li><Link to="/about">About us</Link></li>
              <li><Link to="/contact">Contact us</Link></li>
              {config.portals?.operator && <li><a href={config.portals.operator} rel="noopener">Bus operator sign-up</a></li>}
              <li><Link to="/download">Become a driver</Link></li>
              <li><Link to="/promote">Promote my business</Link></li>
            </ul>
          </div>
          <div>
            <h2 className="foot-h">Help</h2>
            <ul className="foot-list">
              <li><Link to="/faq">FAQ</Link></li>
              <li><Link to={user ? '/support' : '/login?next=%2Fsupport'}>Help & support</Link></li>
              <li><Link to={user ? '/safety' : '/login?next=%2Fsafety'}>Safety & SOS</Link></li>
              {(booking || user) && <li><Link to={user ? '/trips' : '/login?next=%2Ftrips'}>My trips</Link></li>}
            </ul>
          </div>
          <div>
            <h2 className="foot-h">Policies</h2>
            <ul className="foot-list">
              <li><Link to="/terms">Terms & Conditions</Link></li>
              <li><Link to="/privacy">Privacy Policy</Link></li>
              <li><Link to="/refund-policy">Cancellation & Refund Policy</Link></li>
              <li><Link to="/delivery-policy">Service Delivery Policy</Link></li>
            </ul>
          </div>
        </div>
        <div className="container foot-bottom">
          <span>© {new Date().getFullYear()} {companyFrom(config).legalName.missing ? 'RideBooking' : companyFrom(config).legalName.value}. All rights reserved.</span>
          {config.developerCredit && <span>{config.developerCredit}</span>}
        </div>
      </footer>

      <nav className="tabbar" aria-label="Quick menu">
        <NavLink to="/" end><Icon name="home" /><span>Home</span></NavLink>
        {booking ? <>
          <NavLink to="/bus/search"><Icon name="bus" /><span>Bus</span></NavLink>
          <NavLink to="/ride"><Icon name="bike" /><span>Ride</span></NavLink>
          <NavLink to="/trips"><Icon name="ticket" /><span>Trips</span></NavLink>
        </> : <NavLink to="/download"><Icon name="download" /><span>App</span></NavLink>}
        <NavLink to={user ? '/account' : '/login'}><Icon name="user" /><span>{user ? 'Account' : 'Sign in'}</span></NavLink>
      </nav>
      <Toaster />
    </div>
  );
}
