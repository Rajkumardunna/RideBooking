// Takes the screenshots used by docs/guides from the RUNNING testing platform (START-RIDEBOKKING.ps1).
// Uses the installed Google Chrome. Test password is read from TestAccounts.java and never printed.
// Read-only: it only signs in and opens pages; it never submits a form that changes data.
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';

const ROOT = path.resolve(import.meta.dirname, '../..');
const OUT = path.join(ROOT, 'docs/guides/images');
const PASSWORD = /PASSWORD\s*=\s*"([^"]+)"/.exec(fs.readFileSync(path.join(ROOT, 'backend/src/main/java/com/ridebokking/testdata/TestAccounts.java'), 'utf8'))[1];
const CHROME = process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const ADMIN = 'http://localhost:5173', OPER = 'http://localhost:5174', WEB = 'http://localhost:5175';
const only = process.argv[2]; // optional: admin | operator | web
const tomorrow = new Date(Date.now() + 86400000 + 5.5 * 3600000).toISOString().slice(0, 10);

// Names of accounts that are not test accounts (kept in memory only, never printed or saved).
async function privateNames() {
  const B = 'http://localhost:8080';
  const l = await (await fetch(B + '/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ phone: '9000000001', password: PASSWORD, device: { deviceId: 'docs-shots', deviceName: 'Docs screenshots', platform: 'WEB' } }) })).json();
  const names = new Set();
  for (let page = 0; page < 20; page++) {
    const r = await (await fetch(B + '/api/admin/users?size=100&page=' + page, { headers: { Authorization: 'Bearer ' + l.accessToken } })).json();
    for (const row of r.content || []) { const u = row.user || row; if (!/^900000/.test(u.phone || '') && u.fullName && u.fullName.length > 2) names.add(u.fullName); }
    if (r.last !== false) break;
  }
  await fetch(B + '/api/auth/logout', { method: 'POST', headers: { Authorization: 'Bearer ' + l.accessToken } });
  return [...names];
}
const NAMES = await privateNames();
const browser = await chromium.launch({ executablePath: CHROME, headless: true });
const done = [];
const leaks = [];
async function shot(page, name, opts = {}) {
  await page.waitForTimeout(opts.wait ?? 1200);
  // Privacy check: nothing but test numbers and example emails may be visible.
  const text = await page.evaluate(() => document.body.innerText + ' ' + [...document.querySelectorAll('input')].map((i) => i.value).join(' '));
  const bad = (text.match(/\b(?!900000)[6-9]\d{9}\b/g) || []).concat((text.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g) || []).filter((m) => !/example\.(com|org)$/i.test(m)));
  for (const n of NAMES) if (text.includes(n)) bad.push('name');
  if (bad.length) leaks.push(name + ': ' + bad.length + ' unmasked value(s)');
  await page.screenshot({ path: path.join(OUT, name + '.jpg'), type: 'jpeg', quality: 72, fullPage: !!opts.full });
  done.push(name);
}
// Privacy: the development database can hold real people's accounts. Screenshots show only test accounts
// (mobile numbers 90000000xx). Any other mobile number, any email address and the names of non-test accounts are masked.
const MASK = (names) => {
  const phone = /(\+91[\s-]?)?\b(?!900000)[6-9]\d{9}\b/g;
  const email = /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g;
  const fix = (t) => names.reduce((a, n) => a.split(n).join('Hidden user'), t).replace(email, (m) => (/example\.(com|org)$/i.test(m) ? m : 'hidden@example.com')).replace(phone, 'XXXXXXXXXX');
  const walk = (root) => {
    const w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    let n; while ((n = w.nextNode())) { const v = fix(n.nodeValue); if (v !== n.nodeValue) n.nodeValue = v; }
    root.querySelectorAll?.('input').forEach((i) => { if (i.type !== 'password') { const v = fix(i.value); if (v !== i.value) i.value = v; } });
    // a table row or dialog with a masked number belongs to a non-test person: hide the name next to it
    root.querySelectorAll?.('tr, .modal-title, h2, h3').forEach((el) => {
      if (el.textContent.includes('XXXXXXXXXX')) el.querySelectorAll('td:first-child, strong, b').forEach((c) => { if (c.textContent !== 'Hidden user' && !/XXXXXXXXXX|test|e2e/i.test(c.textContent)) c.textContent = 'Hidden user'; });
      if (/XXXXXXXXXX/.test(el.textContent) && /^(H2|H3)$|modal-title/.test(el.tagName + ' ' + el.className) && el.textContent !== 'Hidden user · XXXXXXXXXX' && !/test|e2e/i.test(el.textContent)) el.textContent = 'Hidden user · XXXXXXXXXX';
    });
  };
  let queued = false;
  new MutationObserver(() => { if (queued) return; queued = true; requestAnimationFrame(() => { queued = false; walk(document.body); }); }).observe(document.documentElement, { subtree: true, childList: true, characterData: true });
};
async function newPage() {
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 }, deviceScaleFactor: 1, locale: 'en-IN', timezoneId: 'Asia/Kolkata' });
  await ctx.addInitScript(`document.addEventListener('DOMContentLoaded', () => (${MASK.toString()})(${JSON.stringify(NAMES)}))`);
  return ctx.newPage();
}
async function portalLogin(page, url, phone) {
  await page.goto(url);
  await page.getByLabel('Mobile number').fill(phone);
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.waitForSelector('nav, aside', { timeout: 15000 });
  await page.waitForTimeout(1500);
}

if (!only || only === 'admin') {
  const p = await newPage();
  for (const [slug] of [['super-admin'], ['city-admin'], ['support-admin']]) { await p.goto(`${ADMIN}/${slug}`); await shot(p, `admin-login-${slug}`); }
  await p.goto(ADMIN); await shot(p, 'admin-login-all-roles');
  // OTP and forgot-password views
  await p.goto(`${ADMIN}/super-admin`); await p.getByRole('button', { name: 'Sign in with OTP' }).click(); await shot(p, 'admin-login-otp');
  await p.getByRole('button', { name: 'Back to password sign-in' }).click(); await p.getByRole('button', { name: 'Forgot password?' }).click(); await shot(p, 'admin-login-forgot');

  await portalLogin(p, `${ADMIN}/super-admin`, '9000000001');
  const pages = ['/', '/reports', '/customers', '/drivers', '/vehicles', '/operators', '/cities', '/service-areas', '/routes', '/pricing',
    '/bookings', '/sos', '/support', '/chatbot', '/payments', '/settlements', '/subscriptions', '/bonuses', '/offers', '/insurance',
    '/languages', '/notifications', '/roles', '/audit', '/settings'];
  for (const r of pages) { await p.goto(ADMIN + r); await shot(p, 'super' + (r === '/' ? '-dashboard' : r.replace('/', '-')), { wait: 2000 }); }
  // dialogs (opened, never submitted)
  await p.goto(ADMIN + '/roles'); await p.waitForTimeout(1500); await p.getByRole('button', { name: 'Create staff account' }).click(); await shot(p, 'super-roles-create-staff');
  await p.goto(ADMIN + '/drivers'); await p.waitForTimeout(2000);
  const open = p.locator('tr', { hasText: '#14' }).getByRole('button', { name: 'Open' }).first(); if (await open.count()) { await open.click(); await shot(p, 'super-drivers-open', { wait: 2500, full: true }); }
  await p.goto(ADMIN + '/settings'); await p.waitForTimeout(2000);
  const change = p.getByRole('button', { name: 'Change' }).first(); if (await change.count()) { await change.click(); await shot(p, 'super-settings-change'); }
  await p.close();

  const c = await newPage();
  await portalLogin(c, `${ADMIN}/city-admin`, '9000000002');
  for (const r of ['/', '/customers', '/drivers', '/pricing', '/service-areas', '/cities', '/bookings', '/settlements']) { await c.goto(ADMIN + r); await shot(c, 'city' + (r === '/' ? '-dashboard' : r.replace('/', '-')), { wait: 2000 }); }
  await c.goto(ADMIN + '/audit'); await shot(c, 'city-audit-no-permission', { wait: 1500 });
  await c.close();

  const s = await newPage();
  await portalLogin(s, `${ADMIN}/support-admin`, '9000000003');
  for (const r of ['/', '/support', '/sos', '/chatbot', '/payments', '/customers', '/notifications', '/audit']) { await s.goto(ADMIN + r); await shot(s, 'support' + (r === '/' ? '-dashboard' : r.replace('/', '-')), { wait: 2000 }); }
  await s.goto(ADMIN + '/support'); await s.waitForTimeout(2000);
  const t = s.getByRole('button', { name: 'Open' }).first(); if (await t.count()) { await t.click(); await shot(s, 'support-ticket-open', { wait: 2000, full: true }); }
  await s.goto(ADMIN + '/pricing'); await shot(s, 'support-pricing-no-permission', { wait: 1500 });
  await s.close();
}

if (!only || only === 'operator') {
  const o = await newPage();
  await o.goto(OPER); await shot(o, 'operator-login');
  await portalLogin(o, OPER, '9000000010');
  for (const r of ['/', '/analytics', '/buses', '/layouts', '/routes', '/trips', '/pricing', '/bookings', '/boarding', '/settlements', '/staff']) {
    await o.goto(OPER + r); await shot(o, 'operator' + (r === '/' ? '-account' : r.replace('/', '-')), { wait: 2000 });
  }
  await o.goto(OPER + '/layouts'); await o.waitForTimeout(1500);
  const v = o.getByRole('button', { name: 'View' }).first(); if (await v.count()) { await v.click(); await shot(o, 'operator-layout-view'); }
  await o.goto(OPER + '/routes'); await o.waitForTimeout(1500);
  const st = o.getByRole('button', { name: 'Stops' }).first(); if (await st.count()) { await st.click(); await shot(o, 'operator-route-stops'); }
  await o.goto(OPER + '/trips'); await o.waitForTimeout(2000);
  const pl = o.getByRole('button', { name: 'Passengers' }).first(); if (await pl.count()) { await pl.click(); await shot(o, 'operator-trip-passengers', { wait: 1500 }); }
  await o.close();
  const b = await newPage();
  await portalLogin(b, OPER, '9000000011');
  await shot(b, 'operator-boarding-staff-menu');
  await b.close();
}

if (!only || only === 'web') {
  const w = await newPage();
  await w.goto(WEB); await shot(w, 'web-home', { wait: 2500 });
  await w.goto(`${WEB}/bus/search?from=1&to=2&date=${tomorrow}&pax=1`); await shot(w, 'web-bus-results', { wait: 3000 });
  const sel = w.getByRole('link', { name: /select seats|view seats|select/i }).first();
  const btn = w.getByRole('button', { name: /select seats|view seats|select/i }).first();
  if (await sel.count()) { await sel.click(); } else if (await btn.count()) { await btn.click(); }
  await shot(w, 'web-bus-trip-seats', { wait: 3000 });
  await w.goto(`${WEB}/carpool`); await shot(w, 'web-carpool', { wait: 2500 });
  await w.goto(`${WEB}/ride`); await shot(w, 'web-localride', { wait: 3500 });
  await w.goto(`${WEB}/register`); await shot(w, 'web-register');
  await w.goto(`${WEB}/forgot`); await shot(w, 'web-forgot');
  await w.goto(`${WEB}/login`); await shot(w, 'web-login');
  await w.locator('input[inputmode=numeric]').first().fill('9000000020');
  await w.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await w.getByRole('button', { name: 'Sign in', exact: true }).click();
  await w.waitForTimeout(2500);
  for (const r of ['/trips', '/account', '/support']) { await w.goto(WEB + r); await shot(w, 'web' + r.replace('/', '-'), { wait: 2500 }); }
  const first = w.locator('a[href^="/trips/bus/"]').first();
  await w.goto(WEB + '/trips'); await w.waitForTimeout(2000);
  if (await first.count()) { await first.click(); await shot(w, 'web-trip-bus-ticket', { wait: 2500 }); }
  await w.close();
}

await browser.close();
console.log(done.length, 'screenshots:', done.join(', '));
console.log(leaks.length ? 'PRIVACY CHECK FAILED: ' + leaks.join('; ') : 'Privacy check passed: no unmasked mobile numbers or emails');
if (leaks.length) process.exitCode = 1;
