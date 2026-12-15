import { useEffect, useState } from 'react';
import { ApiClient } from '../lib/api';

let cached: Promise<string> | null = null;

/** Environment name from the server (TESTING, DEV, PRODUCTION); cached for the page's lifetime. */
export function fetchEnvironment(api: ApiClient): Promise<string> {
  if (!cached) {
    cached = api.request<{ environment?: string }>('GET', '/api/public/app-config', undefined, { auth: false })
      .then((c) => (c.environment ?? 'UNKNOWN').toUpperCase())
      .catch(() => { cached = null; return 'OFFLINE'; });
  }
  return cached;
}

/** For tests. */
export function resetEnvironmentCache() { cached = null; }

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
