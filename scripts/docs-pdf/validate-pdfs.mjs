// Opens every PDF in docs/pdf made from docs/guides and checks it:
//  - the file opens and has pages; every page has text
//  - the guide title and every section heading of its Markdown original are in the text
//  - the number of pictures drawn is at least the number of screenshots in the Markdown
//  - no mobile number other than the 900000xxxx test numbers, no email outside example.com/.org,
//    and (when the backend is running) no name of a non-test account appears in the text
// Writes docs/pdf/PDF_Validation_Report.md. Exit code 1 if any check fails.
// Usage: cd scripts/docs-pdf && node validate-pdfs.mjs
import fs from 'node:fs';
import path from 'node:path';
import * as pdfjs from 'pdfjs-dist/legacy/build/pdf.mjs';

const ROOT = path.resolve(import.meta.dirname, '../..');
const GUIDES = path.join(ROOT, 'docs/guides');
const OUT = path.join(ROOT, 'docs/pdf');
const COMBINED = 'RideBokking_Complete_Project_Documentation.pdf';
const API = process.env.RB_API || 'http://localhost:8080';

const norm = (s) => s.replace(/[`*_]/g, '').replace(/\s+/g, ' ').trim().toLowerCase();
// Text from a PDF may break lines anywhere: compare without spaces.
const squash = (s) => norm(s).replace(/ /g, '');

async function privateNames() {
  try {
    const pw = /PASSWORD\s*=\s*"([^"]+)"/.exec(fs.readFileSync(path.join(ROOT, 'backend/src/main/java/com/ridebokking/testdata/TestAccounts.java'), 'utf8'))[1];
    const login = await fetch(API + '/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ phone: '9000000001', password: pw, device: { deviceId: 'docs-validate', deviceName: 'Docs PDF validation', platform: 'WEB' } }) });
    if (!login.ok) return null;
    const { accessToken } = await login.json();
    const names = new Set();
    for (let pageNo = 0; pageNo < 50; pageNo++) {
      const r = await fetch(`${API}/api/admin/users?size=100&page=${pageNo}`, { headers: { Authorization: 'Bearer ' + accessToken } });
      if (!r.ok) break;
      const data = await r.json();
      const list = data.content ?? data.items ?? [];
      for (const row of list) { const u = row.user || row; if (u.phone && !/^(\+91)?900000\d{4}$/.test(u.phone) && u.fullName && u.fullName.trim().length > 2) names.add(u.fullName.trim()); }
      if (data.last !== false || !list.length) break;
    }
    await fetch(API + '/api/auth/logout', { method: 'POST', headers: { Authorization: 'Bearer ' + accessToken } });
    return [...names];
  } catch { return null; }
}

async function inspect(file) {
  const doc = await pdfjs.getDocument({ data: new Uint8Array(fs.readFileSync(file)), verbosity: 0 }).promise;
  let text = '', images = 0, emptyPages = 0;
  for (let i = 1; i <= doc.numPages; i++) {
    const pg = await doc.getPage(i);
    const t = (await pg.getTextContent()).items.map((x) => x.str).join(' ');
    if (!t.trim()) emptyPages++;
    text += t + '\n';
    const ops = await pg.getOperatorList();
    images += ops.fnArray.filter((f) => f === pdfjs.OPS.paintImageXObject || f === pdfjs.OPS.paintInlineImageXObject).length;
  }
  const meta = await doc.getMetadata().catch(() => ({}));
  await doc.destroy();
  return { pages: doc.numPages, text, images, emptyPages, title: meta?.info?.Title ?? '' };
}

function leaks(text, names) {
  const found = [];
  for (const m of text.matchAll(/(?<![\d.,:])(?:\+91[\s-]?)?([6-9]\d{9})(?![\d.,])/g)) if (!m[1].startsWith('900000')) found.push('mobile ' + m[1].slice(0, 2) + 'XXXXXXXX');
  for (const m of text.matchAll(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g)) if (!/@example\.(com|org)$/i.test(m[0])) found.push('email ' + m[0].replace(/^[^@]+/, '***'));
  // The GitHub handle @rajkumardunna appears in the architecture guide; it is not a leak.
  const plain = squash(text.replace(/@?rajkumardunna/gi, ""));
  for (const n of names ?? []) if (plain.includes(squash(n))) found.push('private name of a non-test account');
  return found;
}

const files = fs.readdirSync(GUIDES).filter((f) => /^\d\d_.*\.md$/.test(f)).sort();
const names = await privateNames();
const rows = [], problems = [];
let combinedHeadings = [], combinedImages = 0;

for (const f of files) {
  const md = fs.readFileSync(path.join(GUIDES, f), 'utf8');
  const title = /^title:\s*(.+)$/m.exec(md)[1].trim();
  const headings = [...md.matchAll(/^#{1,2} (.+)$/gm)].map((m) => m[1]);
  const shots = [...md.matchAll(/!\[[^\]]*\]\(([^)]+)\)/g)].length;
  const pdf = path.join(OUT, f.replace(/\.md$/, '.pdf'));
  const issues = [];
  let r = { pages: 0, images: 0 };
  if (!fs.existsSync(pdf)) issues.push('PDF missing');
  else {
    try {
      r = await inspect(pdf);
      const s = squash(r.text);
      if (r.pages < 2) issues.push('fewer than 2 pages');
      if (r.emptyPages) issues.push(r.emptyPages + ' page(s) without text');
      if (!s.includes(squash(title))) issues.push('title not found');
      const missing = headings.filter((h) => !s.includes(squash(h.replace(/`/g, ''))));
      if (missing.length) issues.push('headings not found: ' + missing.join('; '));
      if (r.images < shots) issues.push(`only ${r.images} of ${shots} screenshots drawn`);
      issues.push(...leaks(r.text, names));
    } catch (e) { issues.push('cannot open: ' + e.message); }
  }
  combinedHeadings.push(title, ...headings);
  combinedImages += shots;
  rows.push({ name: path.basename(pdf), pages: r.pages, images: r.images, shots, sections: headings.length, kb: fs.existsSync(pdf) ? Math.round(fs.statSync(pdf).size / 1024) : 0, ok: !issues.length, issues });
  if (issues.length) problems.push(path.basename(pdf) + ': ' + issues.join(' | '));
}

// Combined book
{
  const pdf = path.join(OUT, COMBINED);
  const issues = [];
  let r = { pages: 0, images: 0 };
  if (!fs.existsSync(pdf)) issues.push('PDF missing');
  else {
    r = await inspect(pdf);
    const s = squash(r.text);
    const missing = combinedHeadings.filter((h) => !s.includes(squash(h.replace(/`/g, ''))));
    if (missing.length) issues.push(missing.length + ' headings not found, first: ' + missing[0]);
    if (r.images < combinedImages) issues.push(`only ${r.images} of ${combinedImages} screenshots drawn`);
    if (r.emptyPages) issues.push(r.emptyPages + ' page(s) without text');
    issues.push(...leaks(r.text, names));
  }
  rows.push({ name: COMBINED, pages: r.pages, images: r.images, shots: combinedImages, sections: combinedHeadings.length, kb: fs.existsSync(pdf) ? Math.round(fs.statSync(pdf).size / 1024) : 0, ok: !issues.length, issues });
  if (issues.length) problems.push(COMBINED + ': ' + issues.join(' | '));
}

const when = new Date().toLocaleString('en-GB', { timeZone: 'Asia/Kolkata' });
const report = `# PDF validation report\n\nChecked ${when} (India time) with \`scripts/docs-pdf/validate-pdfs.mjs\`.\n\n` +
  `Checks per PDF: opens, page count, text on every page, guide title and every section heading of the Markdown original present, ` +
  `screenshots drawn ≥ screenshots in the Markdown, no non-test mobile number, no email outside example.com/.org` +
  (names ? `, no name of a non-test account (${names.length} names checked from the live testing database)` : ' (name check skipped: backend not reachable)') + '.\n\n' +
  '| PDF | Pages | Size (KB) | Sections checked | Screenshots in Markdown | Pictures drawn | Result |\n|---|---|---|---|---|---|---|\n' +
  rows.map((r) => `| ${r.name} | ${r.pages} | ${r.kb} | ${r.sections} | ${r.shots} | ${r.images} | ${r.ok ? 'PASS' : 'FAIL: ' + r.issues.join('; ')} |`).join('\n') + '\n';
fs.writeFileSync(path.join(OUT, 'PDF_Validation_Report.md'), report);
console.log(report);
if (problems.length) { console.error('VALIDATION FAILED\n' + problems.join('\n')); process.exitCode = 1; }
else console.log('All ' + rows.length + ' PDFs passed.');
