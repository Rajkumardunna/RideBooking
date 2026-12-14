// Health check of the hosted RideBokking DEV environment. Node 20+, no packages needed. Read-only: it never signs in.
//
//   RB_DEV_API_URL=https://api...  RB_DEV_ADMIN_URL=https://admin...  RB_DEV_OPERATOR_URL=https://operator...
//   RB_DEV_CUSTOMER_URL=https://app...  node scripts/dev-health-check.mjs
//
// Checks: every address is https; API /actuator/health is UP; /api/public/app-config says DEV (never TESTING or
// PRODUCTION on the DEV servers); the API refuses plain http or redirects it to https; each portal serves its app on
// a deep link (single-page routing) with the security headers; the API answers CORS for each portal's origin.
// Exit code 0 = all good, 1 = a check failed (the scheduled GitHub workflow then fails and GitHub emails the owner).

const urls = {
  api: process.env.RB_DEV_API_URL,
  admin: process.env.RB_DEV_ADMIN_URL,
  operator: process.env.RB_DEV_OPERATOR_URL,
  customer: process.env.RB_DEV_CUSTOMER_URL,
};
const deepLinks = { admin: '/super-admin', operator: '/bookings', customer: '/ride' };
const TIMEOUT = Number(process.env.RB_CHECK_TIMEOUT_MS || 60000); // free hosting can take ~50 s to wake up

let failed = 0;
const ok = (name, detail = '') => console.log(`  ok   ${name}${detail ? ' – ' + detail : ''}`);
const bad = (name, detail = '') => { failed++; console.log(`  FAIL ${name}${detail ? ' – ' + detail : ''}`); };

async function fetchT(url, init = {}) {
  const c = new AbortController();
  const t = setTimeout(() => c.abort(), TIMEOUT);
  try { return await fetch(url, { ...init, signal: c.signal, redirect: init.redirect ?? 'follow' }); } finally { clearTimeout(t); }
}

async function main() {
  const missing = Object.entries(urls).filter(([, v]) => !v).map(([k]) => k);
  if (missing.length === 4) { console.log('No DEV addresses set (RB_DEV_*_URL). Nothing to check.'); return; }
  for (const k of missing) bad(`${k} address`, 'not set');
  for (const [k, v] of Object.entries(urls)) if (v && !v.startsWith('https://')) bad(`${k} address uses https`, v);
  const base = (u) => u.replace(/\/$/, '');

  if (urls.api) {
    const api = base(urls.api);
    const started = Date.now();
    try {
      const h = await fetchT(api + '/actuator/health');
      const body = await h.json().catch(() => ({}));
      (h.ok && body.status === 'UP') ? ok('API health', `UP in ${Date.now() - started} ms`) : bad('API health', `${h.status} ${JSON.stringify(body)}`);
    } catch (e) { bad('API health', e.message); }
    try {
      const r = await fetchT(api + '/api/public/app-config');
      const cfg = await r.json();
      cfg.environment === 'DEV' ? ok('API environment label', 'DEV') : bad('API environment label', `expected DEV, got ${cfg.environment}`);
    } catch (e) { bad('API app-config', e.message); }
    try {
      const plain = api.replace(/^https:/, 'http:') + '/actuator/health';
      const r = await fetchT(plain, { redirect: 'manual' });
      const loc = r.headers.get('location') || '';
      (r.status >= 300 && r.status < 400 && loc.startsWith('https://')) ? ok('API plain http redirects to https')
        : bad('API plain http', `answered ${r.status} without an https redirect`);
    } catch { ok('API plain http', 'refused'); }
  }

  for (const k of ['admin', 'operator', 'customer']) {
    if (!urls[k]) continue;
    const site = base(urls[k]);
    try {
      const r = await fetchT(site + deepLinks[k]);
      const html = await r.text();
      (r.ok && /<div id="root">/.test(html)) ? ok(`${k} portal deep link ${deepLinks[k]}`) : bad(`${k} portal deep link ${deepLinks[k]}`, `status ${r.status}`);
      const csp = r.headers.get('content-security-policy');
      csp ? ok(`${k} portal security headers`) : bad(`${k} portal security headers`, 'Content-Security-Policy missing (see docs/22 for the host settings)');
      if (csp && urls.api && !csp.includes(new URL(urls.api).origin)) bad(`${k} portal CSP allows the API`, `connect-src lacks ${new URL(urls.api).origin}`);
    } catch (e) { bad(`${k} portal`, e.message); }
    if (urls.api) {
      try {
        const origin = new URL(site).origin;
        const r = await fetchT(base(urls.api) + '/api/auth/login', { method: 'OPTIONS', headers: { Origin: origin, 'Access-Control-Request-Method': 'POST', 'Access-Control-Request-Headers': 'content-type' } });
        r.headers.get('access-control-allow-origin') === origin ? ok(`${k} portal allowed by API CORS`)
          : bad(`${k} portal allowed by API CORS`, `add ${origin} to RB_CORS_ALLOWED_ORIGIN_PATTERNS`);
      } catch (e) { bad(`${k} CORS`, e.message); }
    }
  }
  console.log(failed ? `\n${failed} check(s) failed` : '\nAll checks passed');
  process.exit(failed ? 1 : 0);
}

main().catch((e) => { console.error(e); process.exit(1); });
