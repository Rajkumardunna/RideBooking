// Builds PDF versions of the documentation.
// Output: docs/pdf/<name>.pdf for every docs/*.md and docs/modules/*.md,
// plus docs/pdf/RideBokking_Complete_Documentation.pdf (all documents in order).
// Usage: cd scripts/docs-pdf && npm install && node build.js
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');
const { marked } = require('marked');

const root = path.resolve(__dirname, '..', '..');
const docs = path.join(root, 'docs');
const out = path.join(docs, 'pdf');
const tmp = path.join(out, '_html');
fs.mkdirSync(tmp, { recursive: true });

const chrome = [
  process.env.CHROME_PATH,
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
].find((p) => p && fs.existsSync(p));
if (!chrome) { console.error('Chrome/Edge not found. Set CHROME_PATH.'); process.exit(2); }

const css = `
  @page { size: A4; margin: 18mm 16mm; }
  body { font-family: "Segoe UI", Arial, sans-serif; font-size: 11pt; line-height: 1.5; color: #1d2433; }
  h1 { color: #0b6e6e; border-bottom: 3px solid #0b6e6e; padding-bottom: 6px; page-break-before: always; }
  h1:first-of-type { page-break-before: avoid; }
  h2 { color: #0b6e6e; margin-top: 22px; } h3 { color: #234; }
  table { border-collapse: collapse; width: 100%; margin: 10px 0; font-size: 9.5pt; page-break-inside: auto; }
  th { background: #e6f4f4; text-align: left; } th, td { border: 1px solid #c8d3d8; padding: 5px 7px; vertical-align: top; }
  tr { page-break-inside: avoid; }
  code { background: #f2f4f7; padding: 1px 4px; border-radius: 3px; font-size: 9.5pt; }
  pre { background: #f2f4f7; padding: 10px; border-radius: 6px; white-space: pre-wrap; font-size: 9pt; }
  .cover { text-align: center; padding-top: 220px; page-break-after: always; }
  .cover h1 { border: none; font-size: 34pt; page-break-before: avoid; }
  .cover p { font-size: 13pt; color: #556; }
  .toc li { margin: 3px 0; }`;

const page = (title, body) => `<!DOCTYPE html><html><head><meta charset="utf-8"><title>${title}</title><style>${css}</style></head><body>${body}</body></html>`;

function toPdf(htmlFile, pdfFile) {
  execFileSync(chrome, ['--headless=new', '--disable-gpu', '--no-pdf-header-footer',
    `--print-to-pdf=${pdfFile}`, 'file:///' + htmlFile.replace(/\\/g, '/')], { stdio: 'ignore', timeout: 180000 });
}

const main = fs.readdirSync(docs).filter((f) => /^\d\d_.*\.md$/.test(f)).sort();
const extra = fs.readdirSync(docs).filter((f) => f.endsWith('.md') && !/^\d\d_/.test(f)).sort();
const modDir = path.join(docs, 'modules');
const modules = fs.existsSync(modDir) ? fs.readdirSync(modDir).filter((f) => f.endsWith('.md')).sort().map((f) => 'modules/' + f) : [];
const all = [...main, ...extra, ...modules];

const parts = [];
for (const rel of all) {
  const md = fs.readFileSync(path.join(docs, rel), 'utf8');
  const html = marked.parse(md);
  const name = path.basename(rel, '.md');
  const h = path.join(tmp, name + '.html');
  fs.writeFileSync(h, page(name, html));
  toPdf(h, path.join(out, name + '.pdf'));
  parts.push({ name, html });
  console.log('PDF', name);
}

const today = new Date().toISOString().slice(0, 10);
const cover = `<div class="cover"><h1>RideBokking</h1><p>Complete Project Documentation</p><p>BookTheBus · FriendlyRide · LocalRide</p><p>Testing build · ${today}</p><p>Developed by Rajkumardunna</p></div>`;
const toc = `<h1>Contents</h1><ol class="toc">${parts.map((p) => `<li>${p.name.replace(/_/g, ' ')}</li>`).join('')}</ol>`;
const combined = path.join(tmp, 'combined.html');
fs.writeFileSync(combined, page('RideBokking Documentation', cover + toc + parts.map((p) => p.html).join('\n')));
toPdf(combined, path.join(out, 'RideBokking_Complete_Documentation.pdf'));
console.log('PDF combined done:', all.length, 'documents');
