import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { customerBookingOn } from '../lib/launch';
import { PAGE_META } from '../seo';
import { Icon } from '../ui/Icon';

/** Newest app release from app-config (Super Admin > System Configuration > APP: app.latest_version, app.apk_url ...). */
export interface LatestRelease { version?: string; build?: number; releaseNotes?: string; apkUrl?: string; sha256?: string }

/**
 * Public "Download the app" page (/download), so people who search "RideBooking" on Google can get the Android app
 * for free. The button uses the download link Super Admin sets in app.apk_url; without it the page says the link is
 * coming soon. The app is installed by Android itself after the person confirms it, never silently.
 */
export function DownloadPage() {
  const { config } = useAuth();
  const release = (config as { latestRelease?: LatestRelease }).latestRelease;
  const booking = customerBookingOn(config);
  const loaded = Object.keys(config).some((k) => k !== 'customerBooking' && k !== 'launch');
  useEffect(() => {
    const before = document.title;
    document.title = PAGE_META.download.title;
    return () => { document.title = before; };
  }, []);
  const notes = (release?.releaseNotes ?? '').split('\n').map((l) => l.replace(/^[-*•]\s*/, '').trim()).filter(Boolean);

  return (
    <div className="container page narrow download-page">
      <div className="page-head">
        <div>
                    <h1>Download the RideBooking app</h1>
          <p className="muted">{booking ? 'Book buses, share car rides between cities and get a Bike, Auto or Cab in town. Drivers use the same app to go online and take rides.' : 'Install the app, open it and press Driver sign-up.'}</p>
        </div>
      </div>

      <section className="card card-pad download-card" aria-label="Download">
        {release?.apkUrl ? (
          <>
            <a className="btn btn-primary btn-lg" href={release.apkUrl} rel="noopener" download>
              <Icon name="download" />Download for Android (APK)
            </a>
            <p className="small muted">
              Version {release.version}{release.build ? ` (build ${release.build})` : ''} · Free · Android 7 or newer
            </p>
          </>
        ) : (
          <div className="alert alert-info" role="status">
            {loaded ? 'The download link is coming soon. Please check this page again in a little while.' : 'Loading the latest version…'}
          </div>
        )}
        <p className="small muted">iPhone app: coming later.{booking && ' Until then you can book on this website from any phone.'}</p>
      </section>

      {notes.length > 0 && (
        <section>
          <h2 className="section-title">What's new in version {release?.version}</h2>
          <ul className="download-notes">{notes.map((n) => <li key={n}>{n}</li>)}</ul>
        </section>
      )}

      <section>
        <h2 className="section-title">How to install</h2>
        <ol className="download-steps">
          <li>Tap <b>Download for Android (APK)</b> above. If the browser asks, tap <b>Download anyway</b>.</li>
          <li>Open the downloaded RideBooking <b>.apk</b> file from the notification or the <b>Downloads</b> folder.</li>
          <li>If Android says <i>"For your security, your phone is not allowed to install unknown apps from this source"</i>, tap <b>Settings</b>, turn on <b>Allow from this source</b>, then go back.</li>
          <li>Tap <b>Install</b>. When it finishes, tap <b>Open</b> and sign in with your mobile number.</li>
        </ol>
        <p className="small muted download-after">
          The app tells you when a newer version is ready; tap Update and install it the same way. Your account and trips stay as they are.
          {release?.sha256 && <> SHA-256 of this file: <code className="sha">{release.sha256}</code></>}
        </p>
      </section>

      {booking && <section className="help-row" aria-label="More">
        <Link className="help-card" to="/bus/search">
          <Icon name="bus" size={22} />
          <div><b>Book on the website</b><div className="muted small">No app needed: search buses and rides right here.</div></div>
        </Link>
        <Link className="help-card" to="/register">
          <Icon name="user" size={22} />
          <div><b>Create a free account</b><div className="muted small">The same account works on the website and in the app.</div></div>
        </Link>
      </section>}
    </div>
  );
}
