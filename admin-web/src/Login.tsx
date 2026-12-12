import { useEffect, useState } from 'react';
import type { UserView } from './lib/api';
import { useAuth } from './lib/auth';
import { BrandMark } from './ui/Icon';
import { SignInForm } from './SignInForm';

/** Entry page of each admin portal. All three are the same app; the role decides what the dashboard shows. */
export interface Portal { path: string; role: string; name: string; title: string; subtitle: string }
export const PORTALS: Portal[] = [
  { path: '/super-admin', role: 'SUPER_ADMIN', name: 'Super Admin', title: 'Super Admin Portal', subtitle: 'Full control: cities, operators, drivers, fares, payments, settings, app releases and the audit log.' },
  { path: '/city-admin', role: 'CITY_ADMIN', name: 'City Admin', title: 'City Admin Portal', subtitle: 'Drivers, rides, fares and service hours for the cities assigned to you.' },
  { path: '/support-admin', role: 'SUPPORT_ADMIN', name: 'Support Admin', title: 'Support Portal', subtitle: 'Customer tickets, safety alerts, bookings and ride look-ups. No financial or platform settings.' },
];
export const portalForPath = (path: string) => PORTALS.find((p) => p.path === path.replace(/\/+$/, ''));

const NOTICE_KEY = 'rb.admin.portalNotice';
/** Message for an account that signed in on another role's portal. */
export function portalMismatchText(roles: string[], portal: Portal): string {
  const right = PORTALS.find((p) => roles.includes(p.role));
  return right
    ? `This is a ${right.name} account, not ${portal.name}. Please sign in on the ${right.title} at ${right.path}.`
    : `This account cannot use the ${portal.title}.`;
}

/** Shown for a moment when someone signs in on the wrong portal: signs them out and keeps the reason for the login page. */
export function PortalMismatch({ portal, roles }: { portal: Portal; roles: string[] }) {
  const { logout } = useAuth();
  useEffect(() => {
    sessionStorage.setItem(NOTICE_KEY, portalMismatchText(roles, portal));
    logout().catch(() => undefined);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return null;
}

/** Login for staff dashboards. `allowed` = roles that may use this dashboard. */
export function Login({ title, subtitle, allowed, portal, showPortals }: { title: string; subtitle: string; allowed: string[]; portal?: Portal; showPortals?: boolean }) {
  const { logout } = useAuth();
  // Read without side effects (React may call this twice in development); cleared after the first paint.
  const [notice] = useState(() => sessionStorage.getItem(NOTICE_KEY) ?? '');
  useEffect(() => { sessionStorage.removeItem(NOTICE_KEY); }, []);

  const checkRole = async (u: UserView) => {
    // On a portal page the app itself checks the role (PortalMismatch); here only the all-roles page.
    if (!portal && !allowed.some((r) => u.roles.includes(r))) {
      await logout();
      const right = PORTALS.find((p) => u.roles.includes(p.role));
      throw new Error(right ? `This is a ${right.name} account. Please sign in on the ${right.title} at ${right.path}.`
        : 'This account cannot use the admin portal. Customers use the RideBokking website or app.');
    }
  };

  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBokking</div><div className="brand-sub">{portal ? portal.title : 'Admin portals'}</div></div>
        </div>
        <div>
          <h1>{title}</h1>
          <p>{subtitle}</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}>@rajkumardunna</div>
      </section>
      <section className="login-pane">
        <SignInForm heading={portal ? `${portal.name} sign in` : 'Admin sign in'} notice={notice} onSignedIn={checkRole}>
          {showPortals && (
            <nav aria-label="Admin portals" className="small" style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
              {PORTALS.map((p) => <a key={p.path} href={p.path}>{p.title}</a>)}
            </nav>
          )}
          {portal && <a className="small" href="/">All admin roles</a>}
          <p className="small muted" style={{ margin: 0 }}>Admin accounts are created by a Super Admin; there is no public sign-up.
            New staff set their password with <b>Forgot password?</b>. Testing build: test accounts are in README.md.</p>
        </SignInForm>
      </section>
    </div>
  );
}
