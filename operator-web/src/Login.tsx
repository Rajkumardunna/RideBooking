import { useEffect, useState } from 'react';
import { useAuth } from './lib/auth';
import { fetchAppConfig } from './ui/EnvBadge';
import { SignInForm } from './SignInForm';
import { BrandMark } from './ui/Icon';

/** Customer website address built into this portal (VITE_CUSTOMER_WEB_URL), if any. */
const BUILT_IN_CUSTOMER_SITE = cleanSite(import.meta.env?.VITE_CUSTOMER_WEB_URL as string | undefined);

function cleanSite(url: string | null | undefined): string {
  const u = (url ?? '').trim().replace(/\/+$/, '');
  return /^https?:\/\/[^\s/]+/i.test(u) ? u : '';
}

/** A computer on the local network (the laptop, or its Wi-Fi address on a phone), where the customer website runs on port 5175. */
export function isLocalNetworkHost(host: string): boolean {
  return host === 'localhost' || host === '::1' || host === '[::1]' || /^127\./.test(host) || /^10\./.test(host)
    || /^192\.168\./.test(host) || /^172\.(1[6-9]|2\d|3[01])\./.test(host);
}

/**
 * Where a new bus operator creates their RideBooking account (customer website /register): the configured customer
 * website address; on a local computer, the customer website on port 5175; otherwise null (no address known).
 */
export function customerSiteUrl(path = '/register', configured: string | null | undefined = BUILT_IN_CUSTOMER_SITE): string | null {
  const site = cleanSite(configured);
  if (site) return site + path;
  const { protocol, hostname } = window.location;
  if (isLocalNetworkHost(hostname)) return `${protocol}//${hostname.includes(':') && !hostname.startsWith('[') ? `[${hostname}]` : hostname}:5175${path}`;
  return null;
}

/** Operator portal sign-in. `allowed` = roles that may use this dashboard (any signed-in person may register a travels). */
export function Login({ title, subtitle, allowed }: { title: string; subtitle: string; allowed?: string[] }) {
  const { api, logout } = useAuth();
  const [registerUrl, setRegisterUrl] = useState<string | null>(() => customerSiteUrl());
  useEffect(() => {
    if (BUILT_IN_CUSTOMER_SITE) return;
    let alive = true;
    // Hosted portal: the server tells where the customer website is (RB_PUBLIC_CUSTOMER_WEB_URL).
    fetchAppConfig(api).then((c) => { if (alive && c?.customerWebsite) setRegisterUrl(customerSiteUrl('/register', c.customerWebsite)); });
    return () => { alive = false; };
  }, [api]);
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
        <div className="small" style={{ color: '#7c8aa5' }}>@rajkumardunna</div>
      </section>
      <section className="login-pane">
        <SignInForm heading="Bus Operator sign in" onSignedIn={async (u) => {
          if (allowed && !allowed.some((r) => u.roles.includes(r))) {
            await logout();
            throw new Error('This account cannot use this dashboard.');
          }
        }}>
          <p className="small muted" style={{ margin: 0 }}>
            New bus operator? {registerUrl
              ? <a href={registerUrl}>Create a RideBooking account</a>
              : <>Create a RideBooking account in the RideBooking app</>}, then sign in here and choose
            <b> Register my travels</b>. RideBooking Admin approves new operators. Staff: ask your owner to add your mobile number.
          </p>
        </SignInForm>
      </section>
    </div>
  );
}
