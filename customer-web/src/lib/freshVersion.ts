import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';

const TRIED_KEY = 'rb.freshVersion.tried';
const CHECK_EVERY_MS = 60_000;

/** The main script of a page: Vite puts a content hash in its name, so a new release has a new name. */
export function mainScript(html: string): string | null {
  return /<script[^>]+src="([^"]*\/assets\/[^"]+\.js)"/.exec(html)?.[1] ?? null;
}

/**
 * A tab left open during a release keeps running the old website. When the tab is used again this asks the server
 * for the current page, and if a new version is out, loads it when the customer next opens another page
 * (never in the middle of a form). In development there is no hashed script, so nothing happens.
 */
export function useFreshVersion(fetchFn: typeof fetch = (...a) => fetch(...a), reload: () => void = () => window.location.reload()) {
  const { pathname } = useLocation();
  const newer = useRef<string | null>(null);
  const lastPath = useRef(pathname);
  const lastCheck = useRef(Date.now());

  useEffect(() => {
    const running = mainScript(document.documentElement.outerHTML);
    if (!running) return;
    const check = async () => {
      if (document.visibilityState === 'hidden' || Date.now() - lastCheck.current < CHECK_EVERY_MS) return;
      lastCheck.current = Date.now();
      try {
        const r = await fetchFn('/', { cache: 'no-store' });
        const latest = r.ok ? mainScript(await r.text()) : null;
        newer.current = latest && latest !== running ? latest : null;
      } catch { /* offline: try again next time */ }
    };
    window.addEventListener('focus', check);
    document.addEventListener('visibilitychange', check);
    const timer = window.setInterval(check, 5 * CHECK_EVERY_MS);
    return () => { window.removeEventListener('focus', check); document.removeEventListener('visibilitychange', check); window.clearInterval(timer); };
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (lastPath.current === pathname) return;
    lastPath.current = pathname;
    if (!newer.current) return;
    // One reload per release, so a slow CDN copy can never cause a reload loop. No storage = no reload.
    try {
      if (sessionStorage.getItem(TRIED_KEY) === newer.current) return;
      sessionStorage.setItem(TRIED_KEY, newer.current);
    } catch { return; }
    reload();
  }, [pathname]); // eslint-disable-line react-hooks/exhaustive-deps
}
