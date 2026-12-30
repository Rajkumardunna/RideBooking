import type { ReactNode } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { LaunchCard, customerBookingOn, launchLang, launchText } from '../lib/launch';
import type { LatestRelease } from './DownloadPage';
import { HomePage } from './HomePage';
import { Icon } from '../ui/Icon';

/** Home: the booking site, or only the two sign-ups while Super Admin keeps "Customer booking" off. */
export function StartPage() {
  return customerBookingOn(useAuth().config) ? <HomePage /> : <LaunchPage />;
}

/** Customer search, booking and sign-up pages: sent home while customer booking is off. */
export function CustomerOnly({ children }: { children: JSX.Element }) {
  return customerBookingOn(useAuth().config) ? children : <Navigate to="/" replace />;
}

function SignUpCard({ id, icon, title, card, children }: { id: string; icon: string; title: string; card?: LaunchCard; children: ReactNode }) {
  const { api, user } = useAuth();
  const lang = launchLang(user?.preferredLanguage);
  return (
    <section className="launch-card" aria-labelledby={id}>
      {card?.image ? <img className="launch-photo" src={api.abs(card.image)} alt="" /> : <span className="launch-icon"><Icon name={icon} size={34} /></span>}
      <h2 id={id}>{title}</h2>
      {card?.open && (
        <div className="launch-offer">
          <b>{launchText(card.offer, lang)}</b>
          <span className="launch-left">{launchText(card.spotsLeft, lang)}</span>
        </div>
      )}
      {card?.price && <p><b>{launchText(card.price, lang)}</b></p>}
      <p className="muted">{launchText(card?.text, lang)}</p>
      {card?.counts && <p className="small launch-counts"><Icon name="users" size={16} />{launchText(card.counts, lang)}</p>}
      <div className="launch-actions">{children}</div>
    </section>
  );
}

/** Texts, photos and numbers: Admin > Launch offer. */
export function LaunchPage() {
  const { user, config } = useAuth();
  const lang = launchLang(user?.preferredLanguage);
  const launch = config.launch;
  const apkUrl = (config as { latestRelease?: LatestRelease }).latestRelease?.apkUrl;
  const operator = config.portals?.operator;
  return (
    <div className="container page launch-page">
      <div className="launch-head">
        <h1>{launchText(launch?.title, lang)}</h1>
        <p className="muted">{launchText(launch?.text, lang)}</p>
      </div>
      <div className="launch-grid">
        <SignUpCard id="launch-driver" icon="driver" title="Driver sign-up" card={launch?.driver}>
          {apkUrl
            ? <a className="btn btn-primary btn-lg" href={apkUrl} rel="noopener" download><Icon name="download" />Download the app to sign up</a>
            : <Link className="btn btn-primary btn-lg" to="/download"><Icon name="download" />Get the app to sign up</Link>}
          <span className="small muted">Install the app, open it and press <b>Driver sign-up</b>. <Link to="/download">How to install</Link></span>
        </SignUpCard>
        <SignUpCard id="launch-bus" icon="bus" title="Bus operator sign-up" card={launch?.bus}>
          {operator
            ? <a className="btn btn-primary btn-lg" href={operator + '/?signup=1'} rel="noopener"><Icon name="building" />Sign up as bus operator</a>
            : <Link className="btn btn-primary btn-lg" to="/contact"><Icon name="mail" />Contact us to sign up</Link>}
        </SignUpCard>
      </div>
    </div>
  );
}
