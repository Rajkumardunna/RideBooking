// Browser smoke test of the three RideBokking web portals against a running TESTING (or DEV) backend.
//
//   cd tests/e2e && npm install
//   RB_ADMIN_URL=http://localhost:5173 RB_OPERATOR_URL=http://localhost:5174 RB_CUSTOMER_URL=http://localhost:5175 \
//   CHROME_PATH=/path/to/chrome node browser-smoke.mjs
//
// For each role it signs in through the real sign-in form, opens every page in that role's menu and records:
//   - JavaScript errors and console errors,
//   - Content-Security-Policy violations (when the portal is served with the nginx headers),
//   - API calls answered with 5xx, or 403 for a page the role's own menu offers,
//   - error panels shown on the page,
//   - horizontal overflow on a 360 px phone screen.
// Screenshots go to RB_SHOT_DIR (default ./shots). It only reads; it does not create or change records.
// Passwords: RB_TEST_ACCOUNT_PASSWORD (testing database accounts from the README). Never use real accounts.

import { mkdirSync } from 'node:fs';
import { chromium } from 'playwright-core';

const env = (k, d) => (process.env[k] ?? d ?? '').replace(/\/$/, '');
const ADMIN = env('RB_ADMIN_URL', 'http://localhost:5173');
const OPERATOR = env('RB_OPERATOR_URL', 'http://localhost:5174');
const CUSTOMER = env('RB_CUSTOMER_URL', 'http://localhost:5175');
const PASSWORD = process.env.RB_TEST_ACCOUNT_PASSWORD || 'Test@12345';
const SHOTS = process.env.RB_SHOT_DIR || 'shots';
const VIEWPORTS = { phone: { width: 360, height: 780 }, tablet: { width: 768, height: 1024 }, desktop: { width: 1366, height: 850 } };

const ROLES = [
  { name: 'super-admin', portal: ADMIN, entry: '/super-admin', phone: '9000000001', kind: 'staff' },
  { name: 'city-admin', portal: ADMIN, entry: '/city-admin', phone: '9000000002', kind: 'staff' },
  { name: 'support-admin', portal: ADMIN, entry: '/support-admin', phone: '9000000003', kind: 'staff' },
  { name: 'operator-owner', portal: OPERATOR, phone: '9000000010', kind: 'staff' },
  { name: 'operator-boarding', portal: OPERATOR, phone: '9000000011', kind: 'staff' },
  { name: 'customer', portal: CUSTOMER, phone: '9000000020', kind: 'customer',
    pages: ['/', '/bus/search', '/carpool', '/ride', '/trips', '/account', '/support', '/safety', '/notifications'] },
];

const problems = [];
let pagesChecked = 0;
const perRole = {};
const note = (role, vp, path, what) => { problems.push(`${role} [${vp}] ${path}: ${what}`); };

async function signIn(page, role) {
  if (role.kind === 'customer') {
    await page.goto(role.portal + '/login');
    await page.getByLabel('Mobile number').fill(role.phone);
    await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    await page.waitForURL((u) => !u.pathname.startsWith('/login'), { timeout: 15000 });
  } else {
    await page.goto(role.portal + (role.entry ?? '/'));
    await page.getByLabel('Mobile number').fill(role.phone);
    await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    // Signed in once the form is gone (the admin sign-in page has its own small portal menu, so wait for that too).
    await page.getByLabel('Mobile number').waitFor({ state: 'detached', timeout: 15000 });
    await page.locator('nav a.nav-link[href], nav a[href]:not(nav[aria-label="Admin portals"] a)').first().waitFor({ timeout: 15000 });
  }
}

async function menuPaths(page) {
  const hrefs = await page.locator('nav:not([aria-label="Admin portals"]) a[href]').evaluateAll((as) => as.map((a) => new URL(a.href).pathname));
  return [...new Set(hrefs)];
}

async function checkRole(browser, role) {
  for (const [vpName, viewport] of Object.entries(VIEWPORTS)) {
    const ctx = await browser.newContext({ viewport, deviceScaleFactor: 1 });
    const page = await ctx.newPage();
    let current = '(sign-in)';
    page.on('pageerror', (e) => note(role.name, vpName, current, 'JS error: ' + e.message));
    page.on('console', (m) => {
      if (m.type() !== 'error') return;
      const t = m.text();
      if (/Failed to load resource/.test(t)) return; // reported below with the status code
      note(role.name, vpName, current, 'console error: ' + t.slice(0, 200));
    });
    page.on('response', (r) => {
      const u = new URL(r.url());
      if (!u.pathname.startsWith('/api/')) return;
      if (r.status() >= 500 || r.status() === 403) note(role.name, vpName, current, `API ${r.status()} ${r.request().method()} ${u.pathname}`);
    });
    await page.addInitScript(() => {
      document.addEventListener('securitypolicyviolation', (e) => console.error(`CSP violation: ${e.violatedDirective} ${e.blockedURI}`));
    });
    try {
      await signIn(page, role);
    } catch (e) {
      note(role.name, vpName, current, 'sign-in failed: ' + e.message.split('\n')[0]);
      await ctx.close();
      continue;
    }
    const paths = role.pages ?? await menuPaths(page);
    perRole[role.name] = paths.length;
    if (!paths.length) note(role.name, vpName, current, 'no menu pages found after sign-in');
    for (const path of paths) {
      current = path;
      await page.goto(role.portal + path);
      await page.waitForLoadState('networkidle', { timeout: 15000 }).catch(() => note(role.name, vpName, path, 'still loading after 15 s'));
      pagesChecked++;
      const errorPanel = await page.locator('.state[role="alert"], [role="alert"].alert-bad').first().textContent({ timeout: 300 }).catch(() => null);
      if (errorPanel) note(role.name, vpName, path, 'error shown: ' + errorPanel.trim().slice(0, 160));
      if (vpName === 'phone') {
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
        if (overflow > 1) note(role.name, vpName, path, `page is ${overflow}px wider than the phone screen`);
      }
      const safe = path === '/' ? 'home' : path.replace(/^\//, '').replace(/[^a-z0-9]+/gi, '-');
      await page.screenshot({ path: `${SHOTS}/${role.name}-${vpName}-${safe}.png`, fullPage: false });
    }
    await ctx.close();
  }
}

async function main() {
  mkdirSync(SHOTS, { recursive: true });
  const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || undefined, args: ['--no-sandbox'] });
  try {
    for (const role of ROLES) { console.log(`checking ${role.name} on ${role.portal}`); await checkRole(browser, role); }
  } finally {
    await browser.close();
  }
  console.log(`\n${pagesChecked} page views checked, ${problems.length} problems`);
  for (const [r, n] of Object.entries(perRole)) console.log(`  ${r}: ${n} pages per screen size`);
  for (const p of problems) console.log('  ' + p);
  process.exit(problems.length ? 1 : 0);
}

main().catch((e) => { console.error(e); process.exit(2); });
