import type { UserView } from './lib/api';
import { sessionEndedText, useAuth } from './lib/auth';
import { ALL_ADMINS } from './nav';
import { DeveloperCredit } from './ui/EnvBadge';
import { BrandMark } from './ui/Icon';
import { SignInForm } from './SignInForm';

/** Title of the one admin portal. */
export const PORTAL_TITLE = 'RideBooking Admin Portal';

/** Role names shown to admins (the role decides the dashboard and menu after sign-in). */
export const ROLE_NAMES: Record<string, string> = { SUPER_ADMIN: 'Super Admin', CITY_ADMIN: 'City Admin', SUPPORT_ADMIN: 'Support Admin' };

/** The admin role an account works in: the widest one it has. */
export function adminRole(roles: string[]): string | undefined {
  return ALL_ADMINS.find((r) => roles.includes(r));
}

/**
 * The one sign-in page of the Main Admin Portal, for Super Admin, City Admin and Support Admin alike.
 * Other accounts are signed out again with a clear message. The server checks every request, whatever the page.
 */
export function Login() {
  const { api, logout, sessionEnded } = useAuth();

  const checkRole = async (u: UserView) => {
    if (!adminRole(u.roles)) {
      await logout();
      throw new Error(u.roles.includes('OPERATOR')
        ? 'This is a bus operator account. Please use the BookTheBus operator console.'
        : 'This account cannot use the admin portal. Customers use the RideBooking website or app.');
    }
  };

  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBooking</div><div className="brand-sub">Admin Portal</div></div>
        </div>
        <div>
          <h1>Run the whole platform from one place.</h1>
          <p>Buses, carpools and city rides: people, money, safety and settings, with a full audit trail.
            Super Admin, City Admin and Support Admin all sign in here; your role decides what you see.</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}><DeveloperCredit api={api} /></div>
      </section>
      <section className="login-pane">
        <SignInForm heading="Admin sign in" notice={sessionEndedText(sessionEnded)} onSignedIn={checkRole}>
          <p className="small muted" style={{ margin: 0 }}>Admin accounts are created by a Super Admin; there is no public sign-up.
            New staff set their password with <b>Forgot password?</b>.</p>
        </SignInForm>
      </section>
    </div>
  );
}
