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
 * Visible environment badge: DEV / TESTING, or SERVER UNREACHABLE when the backend cannot be reached.
 * Hidden in production.
 */
export function EnvBadge({ api }: { api: ApiClient }) {
  const [env, setEnv] = useState<string | null>(null);
  useEffect(() => { let alive = true; fetchEnvironment(api).then((e) => alive && setEnv(e)); return () => { alive = false; }; }, [api]);
  if (!env || env === 'PRODUCTION') return null;
  if (env === 'OFFLINE') return <span className="env-badge env-offline" role="status" title="The RideBokking server cannot be reached">SERVER UNREACHABLE</span>;
  return <span className="env-badge" title={`RideBokking ${env} environment – test data only`}>{env}</span>;
}
