import { FormEvent, useEffect, useState } from 'react';
import { useAuth } from './lib/auth';
import { BrandMark } from './ui/Icon';
import { TextField, errorText } from './ui/components';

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
  const { login, logout } = useAuth();
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  // Read without side effects (React may call this twice in development); cleared after the first paint.
  const [errors, setErrors] = useState<{ phone?: string; password?: string; form?: string }>(() => {
    const notice = sessionStorage.getItem(NOTICE_KEY);
    return notice ? { form: notice } : {};
  });
  useEffect(() => { sessionStorage.removeItem(NOTICE_KEY); }, []);
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!/^[6-9][0-9]{9}$/.test(phone)) errs.phone = 'Enter a valid 10-digit mobile number';
    if (password.length < 8) errs.password = 'Password has at least 8 characters';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setBusy(true);
    try {
      const u = await login(phone, password);
      // On a portal page the app itself checks the role (PortalMismatch); here only the all-roles page.
      if (!portal && !allowed.some((r) => u.roles.includes(r))) {
        await logout();
        const right = PORTALS.find((p) => u.roles.includes(p.role));
        setErrors({ form: right ? `This is a ${right.name} account. Please sign in on the ${right.title} at ${right.path}.` : 'This account cannot use this dashboard.' });
      }
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBokking</div><div className="brand-sub">BookTheBus · FriendlyRide · LocalRide</div></div>
        </div>
        <div>
          <h1>{title}</h1>
          <p>{subtitle}</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}>@rajkumardunna</div>
      </section>
      <section className="login-pane">
        <form className="card card-pad login-card stack" onSubmit={submit} noValidate>
          <div className="row" style={{ justifyContent: 'space-between' }}>
            <h2>{portal ? `${portal.name} sign in` : 'Sign in'}</h2><span className="env-badge">TESTING</span>
          </div>
          {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
          <TextField label="Mobile number" inputMode="numeric" autoComplete="tel-national" value={phone} onChange={(v) => setPhone(v.replace(/\D/g, '').slice(0, 10))} error={errors.phone} placeholder="10-digit number" />
          <TextField label="Password" type="password" autoComplete="current-password" value={password} onChange={setPassword} error={errors.password} />
          <button className="btn btn-primary" type="submit" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
          {showPortals && (
            <nav aria-label="Admin portals" className="small" style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
              {PORTALS.map((p) => <a key={p.path} href={p.path}>{p.title}</a>)}
            </nav>
          )}
          {portal && <a className="small" href="/">All admin roles</a>}
          <p className="small muted" style={{ margin: 0 }}>Testing build. Use the test accounts listed in README.md. Never use real customer data here.</p>
        </form>
      </section>
    </div>
  );
}
