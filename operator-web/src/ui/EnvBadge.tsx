import { useEffect, useState } from 'react';
import { ApiClient } from '../lib/api';

export interface PublicAppConfig { environment?: string; customerWebsite?: string; developerCredit?: string; amenityLabels?: Record<string, string>;
  /** Launch offer for buses (Admin > Launch offer). */
  launch?: { bus?: { open?: boolean; offer?: { en?: string }; spotsLeft?: { en?: string }; price?: { en?: string }; counts?: { en?: string } } } }

let cachedConfig: Promise<PublicAppConfig | null> | null = null;

/** Public app configuration from the server, cached for the page's lifetime; null when the server cannot be reached. */
export function fetchAppConfig(api: ApiClient): Promise<PublicAppConfig | null> {
  if (!cachedConfig) {
    cachedConfig = api.request<PublicAppConfig>('GET', '/api/public/app-config', undefined, { auth: false })
      .catch(() => { cachedConfig = null; return null; });
  }
  return cachedConfig;
}

/** Environment name from the server (TESTING, DEV, PRODUCTION); cached for the page's lifetime. */
export function fetchEnvironment(api: ApiClient): Promise<string> {
  return fetchAppConfig(api).then((c) => (c ? (c.environment ?? 'UNKNOWN').toUpperCase() : 'OFFLINE'));
}

/** Names of bus facilities set by Super Admin; the code in plain words until the server answers. */
export function useAmenityName(api: ApiClient): (code: string) => string {
  const [names, setNames] = useState<Record<string, string>>({});
  useEffect(() => { let alive = true; fetchAppConfig(api).then((c) => alive && setNames(c?.amenityLabels ?? {})); return () => { alive = false; }; }, [api]);
  return (code) => names[code] ?? code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, ' ');
}

/** "First 25 bus companies: 3 months free" with the spots left while the offer is open, the monthly price and the sign-up counts. */
export function LaunchOfferNote({ api }: { api: ApiClient }) {
  const [bus, setBus] = useState<NonNullable<PublicAppConfig['launch']>['bus']>();
  useEffect(() => { let alive = true; fetchAppConfig(api).then((c) => alive && setBus(c?.launch?.bus)); return () => { alive = false; }; }, [api]);
  const offer = bus?.open ? bus.offer?.en : undefined;
  if (!bus || (!offer && !bus.price?.en && !bus.counts?.en)) return null;
  return (
    <div className="alert alert-info">
      {offer && <div><b>{offer}</b>{bus.spotsLeft?.en && <> · {bus.spotsLeft.en}</>}</div>}
      {bus.price?.en && <div>{bus.price.en}</div>}
      {bus.counts?.en && <div className="small">{bus.counts.en}</div>}
    </div>
  );
}

/** For tests. */
export function resetEnvironmentCache() { cachedConfig = null; }

/**
 * Connection notice: shows "Server unreachable" when the backend cannot be reached, otherwise nothing.
 * The environment name (DEV, TESTING) is never shown to users; it stays available to code via fetchEnvironment.
 */
export function EnvBadge({ api }: { api: ApiClient }) {
  const [env, setEnv] = useState<string | null>(null);
  useEffect(() => { let alive = true; fetchEnvironment(api).then((e) => alive && setEnv(e)); return () => { alive = false; }; }, [api]);
  if (env !== 'OFFLINE') return null;
  return <span className="env-badge env-offline" role="status" title="The RideBooking server cannot be reached">Server unreachable</span>;
}

/** The "Developed by" line Super Admin sets in Admin > Website content > Footer. Nothing while loading or when it is off. */
export function DeveloperCredit({ api }: { api: ApiClient }) {
  const [text, setText] = useState('');
  useEffect(() => { let alive = true; fetchAppConfig(api).then((c) => alive && setText(c?.developerCredit ?? '')); return () => { alive = false; }; }, [api]);
  return text ? <div>{text}</div> : null;
}
