import { useState } from 'react';
import { sessionEndedText, useAuth } from './lib/auth';
import { SignInForm } from './SignInForm';
import { SignUpForm } from './SignUpForm';
import { DeveloperCredit, LaunchOfferNote } from './ui/EnvBadge';
import { BrandMark } from './ui/Icon';

/**
 * Operator portal sign-in. A new bus operator creates their account right here ("Create operator account"),
 * then registers the travels; an existing RideBooking app account can also sign in and register.
 * `allowed` = roles that may use this dashboard (any signed-in person may register a travels).
 */
export function Login({ title, subtitle, allowed }: { title: string; subtitle: string; allowed?: string[] }) {
  const { api, logout, sessionEnded } = useAuth();
  const [view, setView] = useState<{ mode: 'signin' | 'signup'; phone?: string }>(
    // The website's "Bus operator sign-up" button opens the sign-up form directly.
    { mode: new URLSearchParams(window.location.search).has('signup') ? 'signup' : 'signin' });
  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBooking</div><div className="brand-sub">Bus Operator Portal</div></div>
        </div>
        <div>
          <h1>{title}</h1>
          <p>{subtitle}</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}><DeveloperCredit api={api} /></div>
      </section>
      <section className="login-pane">
        {view.mode === 'signup' ? (
          <SignUpForm onSignIn={(phone) => setView({ mode: 'signin', phone })} />
        ) : (
          <SignInForm key={view.phone ?? ''} heading="Bus Operator sign in" notice={sessionEndedText(sessionEnded)} initialPhone={view.phone} onSignedIn={async (u) => {
            if (allowed && !allowed.some((r) => u.roles.includes(r))) {
              await logout();
              throw new Error('This account cannot use this dashboard.');
            }
          }}>
            <div className="stack" style={{ gap: 8 }}>
              <LaunchOfferNote api={api} />
              <div className="row small" style={{ justifyContent: 'space-between' }}>
                <span><b>New bus operator?</b></span>
                <button type="button" className="btn btn-sm" onClick={() => setView({ mode: 'signup' })}>Create operator account</button>
              </div>
              <p className="small muted" style={{ margin: 0 }}>
                Create your account here with your mobile number, then choose <b>Register my travels</b>.
                Already use the RideBooking app? Sign in with the same number. RideBooking Admin approves new operators.
                Staff: ask your owner to add your mobile number.
              </p>
            </div>
          </SignInForm>
        )}
      </section>
    </div>
  );
}
