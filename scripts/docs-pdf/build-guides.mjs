// Builds the RideBooking user guides as PDF files.
// Input:  docs/guides/NN_*.md (front matter: title, subtitle, guide) and docs/guides/images/*.jpg
// Output: docs/pdf/NN_*.pdf (one per guide) and docs/pdf/RideBokking_Complete_Project_Documentation.pdf
// Uses the installed Google Chrome or Microsoft Edge through playwright-core (no browser download).
// Usage: cd scripts/docs-pdf && npm install && node build-guides.mjs
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { marked } from 'marked';
import { chromium } from 'playwright-core';

const ROOT = path.resolve(import.meta.dirname, '../..');
const GUIDES = path.join(ROOT, 'docs/guides');
const OUT = path.join(ROOT, 'docs/pdf');
const COMBINED = 'RideBokking_Complete_Project_Documentation.pdf';
const VERSION = 'Testing build · APK 0.2.2 (build 5)';
const DATE = new Date().toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata' }).replace(/ /g, '-');

const CHROME = [process.env.CHROME_PATH,
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].find((p) => p && fs.existsSync(p));
if (!CHROME) { console.error('Chrome or Edge not found. Set CHROME_PATH.'); process.exit(2); }

const esc = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const slug = (s) => s.toLowerCase().replace(/<[^>]+>/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

function readGuide(file) {
  const raw = fs.readFileSync(path.join(GUIDES, file), 'utf8').replace(/\r\n/g, '\n');
  const m = /^---\n([\s\S]*?)\n---\n/.exec(raw);
  if (!m) throw new Error(file + ': front matter missing');
  const meta = Object.fromEntries(m[1].split('\n').map((l) => { const i = l.indexOf(':'); return [l.slice(0, i).trim(), l.slice(i + 1).trim()]; }));
  return { file, name: path.basename(file, '.md'), ...meta, md: raw.slice(m[0].length) };
}

/** Markdown to HTML with heading ids (prefixed per guide), figures with captions and screenshot sizing. */
function render(g, prefix) {
  const toc = [];
  const renderer = new marked.Renderer();
  renderer.heading = function ({ tokens, depth }) {
    const text = this.parser.parseInline(tokens);
    const id = prefix + slug(text);
    if (depth <= 2) toc.push({ depth, text, id });
    return `<h${depth} id="${id}">${text}</h${depth}>\n`;
  };
  renderer.image = ({ href, text }) => {
    const src = pathToFileURL(path.join(GUIDES, href)).href;
    const phone = /\/app-[^/]+$/.test(href) ? ' class="phone"' : '';
    return `<figure${phone}><img src="${src}" alt="${esc(text)}"><figcaption>${esc(text)}</figcaption></figure>`;
  };
  // A paragraph that only holds a figure must not wrap it in <p>.
  renderer.paragraph = function ({ tokens }) {
    const html = this.parser.parseInline(tokens);
    return html.startsWith('<figure') ? html + '\n' : `<p>${html}</p>\n`;
  };
  const body = marked.parse(g.md, { renderer, gfm: true });
  return { body, toc };
}

const CSS = `
  @page { size: A4; margin: 20mm 15mm 18mm 15mm; }
  * { box-sizing: border-box; }
  body { font-family: "Segoe UI", "Nirmala UI", Arial, sans-serif; font-size: 10.5pt; line-height: 1.5; color: #1d2433; margin: 0; }
  h1 { color: #0b6e6e; font-size: 17pt; border-bottom: 2px solid #0b6e6e; padding-bottom: 4px; margin: 22px 0 10px; break-after: avoid; }
  h2 { color: #0b6e6e; font-size: 13pt; margin: 18px 0 8px; break-after: avoid; }
  h3 { color: #234; font-size: 11pt; margin: 14px 0 6px; break-after: avoid; }
  p, li { orphans: 3; widows: 3; }
  table { border-collapse: collapse; width: 100%; margin: 8px 0 12px; font-size: 9pt; }
  thead { display: table-header-group; }
  th { background: #e6f4f4; text-align: left; }
  th, td { border: 1px solid #c8d3d8; padding: 4px 6px; vertical-align: top; overflow-wrap: anywhere; }
  tr { break-inside: avoid; }
  code { background: #f2f4f7; padding: 0 3px; border-radius: 3px; font-family: Consolas, monospace; font-size: 8.8pt; overflow-wrap: anywhere; }
  pre { background: #f2f4f7; padding: 8px 10px; border-radius: 6px; white-space: pre-wrap; font-size: 8.3pt; line-height: 1.35; break-inside: avoid; }
  pre code { background: none; padding: 0; }
  figure { margin: 10px 0 14px; text-align: center; break-inside: avoid; }
  figure img { max-width: 100%; max-height: 150mm; border: 1px solid #c8d3d8; border-radius: 4px; }
  figure.phone img { max-width: 62mm; max-height: 135mm; }
  figcaption { font-size: 8.5pt; color: #5a6475; margin-top: 3px; }
  blockquote { border-left: 3px solid #0b6e6e; margin: 8px 0; padding: 2px 12px; color: #3a4456; }
  .cover { height: 250mm; display: flex; flex-direction: column; justify-content: center; text-align: center; break-after: page; }
  .cover .brand { font-size: 13pt; letter-spacing: 3px; color: #0b6e6e; font-weight: 600; }
  .cover h1.title { border: none; font-size: 28pt; color: #12313a; margin: 18px 0 8px; }
  .cover .sub { font-size: 12.5pt; color: #3a4456; margin: 0 30mm; }
  .cover .meta { margin-top: 40mm; font-size: 10.5pt; color: #5a6475; line-height: 1.8; }
  .cover .no { display: inline-block; background: #0b6e6e; color: #fff; padding: 3px 12px; border-radius: 12px; font-size: 10pt; }
  .toc { break-after: page; }
  .toc h1 { margin-top: 0; }
  .toc ol { list-style: none; padding-left: 0; } .toc li { margin: 3px 0; } .toc li.d1 { font-weight: 600; margin-top: 6px; } .toc li.d2 { margin-left: 18px; font-size: 9.5pt; color: #3a4456; font-weight: 400; margin-top: 1px; }
  .toc a { color: inherit; text-decoration: none; }
  .guide { break-before: page; }
`;

const page = (title, body) => `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>${esc(title)}</title><style>${CSS}</style></head><body>${body}</body></html>`;

const cover = (g, extra = '') => `<section class="cover">
  <div class="brand">RIDEBOKKING</div>
  ${g.guide ? `<div><span class="no">Guide ${esc(g.guide)}</span></div>` : ''}
  <h1 class="title">${esc(g.title)}</h1>
  <p class="sub">${esc(g.subtitle || '')}</p>
  <div class="meta">${extra}BookTheBus · FriendlyRide · LocalRide<br>${esc(VERSION)} · ${esc(DATE)}<br>Testing environment: sandbox payments, test accounts, nothing deployed<br>Developed by @rajkumardunna</div>
</section>`;

const tocHtml = (title, items) => `<section class="toc"><h1>${esc(title)}</h1><ol>${items.map((t) =>
  `<li class="d${t.depth}"><a href="#${t.id}">${t.text}</a></li>`).join('')}</ol></section>`;

const footer = (title) => `<div style="font-family:Segoe UI,Arial;font-size:7.5pt;color:#6b7585;width:100%;padding:0 15mm;display:flex;justify-content:space-between">
  <span>RideBooking · ${esc(title)}</span><span>Page <span class="pageNumber"></span> of <span class="totalPages"></span></span></div>`;
const header = `<div style="font-family:Segoe UI,Arial;font-size:7.5pt;color:#9aa3b0;width:100%;padding:0 15mm;text-align:right">${esc(VERSION)} · ${esc(DATE)}</div>`;

async function toPdf(browser, html, pdfFile, title) {
  const tmp = path.join(os.tmpdir(), 'rb-guide-' + process.pid + '-' + path.basename(pdfFile, '.pdf') + '.html');
  fs.writeFileSync(tmp, html);
  const p = await browser.newPage();
  try {
    await p.goto(pathToFileURL(tmp).href, { waitUntil: 'load', timeout: 120000 });
    const broken = await p.evaluate(() => [...document.images].filter((i) => !i.complete || i.naturalWidth === 0).map((i) => i.src));
    if (broken.length) throw new Error('Images did not load: ' + broken.join(', '));
    await p.pdf({ path: pdfFile, format: 'A4', printBackground: true, displayHeaderFooter: true,
      headerTemplate: header, footerTemplate: footer(title), margin: { top: '20mm', bottom: '18mm', left: '15mm', right: '15mm' },
      tagged: true, outline: true });
  } finally {
    await p.close();
    fs.rmSync(tmp, { force: true });
  }
}

const files = fs.readdirSync(GUIDES).filter((f) => /^\d\d_.*\.md$/.test(f)).sort();
if (!files.length) { console.error('No guides found in ' + GUIDES); process.exit(1); }
fs.mkdirSync(OUT, { recursive: true });
const browser = await chromium.launch({ executablePath: CHROME, headless: true });
try {
  const all = [];
  for (const f of files) {
    const g = readGuide(f);
    const { body, toc } = render(g, '');
    await toPdf(browser, page(g.title, cover(g) + tocHtml('Contents', toc.filter((t) => t.depth === 1).map((t) => ({ ...t, depth: 0 }))) + body), path.join(OUT, g.name + '.pdf'), g.title);
    console.log('PDF', g.name + '.pdf');
    all.push(g);
  }
  // Combined book: one cover, one contents list, then every guide with its own title page.
  const parts = all.map((g) => ({ g, ...render(g, 'g' + g.guide + '-') }));
  const bookToc = parts.flatMap(({ g, toc }) => [{ depth: 1, id: 'guide-' + g.guide, text: `${esc(g.guide)}. ${esc(g.title)}` },
    ...toc.filter((t) => t.depth === 1).map((t) => ({ ...t, depth: 2 }))]);
  const book = cover({ title: 'Complete Project Documentation', subtitle: 'User guides for every role and module, configuration, architecture, testing and deployment' },
    `${all.length} documents (inventory and 14 guides)<br>`) + tocHtml('Contents', bookToc) +
    parts.map(({ g, body }) => `<section class="guide"><div id="guide-${esc(g.guide)}">${cover(g)}</div>${body}</section>`).join('\n');
  await toPdf(browser, page('RideBooking Complete Project Documentation', book), path.join(OUT, COMBINED), 'Complete Project Documentation');
  console.log('PDF', COMBINED);
} finally {
  await browser.close();
}
