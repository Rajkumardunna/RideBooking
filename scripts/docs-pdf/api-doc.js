// Generates docs/06_API_Documentation.md from the backend controller source code,
// so the endpoint list always matches the real code. Usage: node api-doc.js
const fs = require('fs');
const path = require('path');
const root = path.resolve(__dirname, '..', '..');
const src = path.join(root, 'backend', 'src', 'main', 'java', 'com', 'ridebokking');

function walk(d) {
  return fs.readdirSync(d, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? walk(path.join(d, e.name)) : e.name.endsWith('Controller.java') ? [path.join(d, e.name)] : []);
}

const groups = [];
for (const file of walk(src).sort()) {
  const text = fs.readFileSync(file, 'utf8');
  const cls = (text.match(/public class (\w+)/) || [])[1] || path.basename(file);
  const classMap = (text.match(/@RequestMapping\("([^"]*)"\)\s*(?:@[^\n]*\n\s*)*public class/) || [])[1] || '';
  const classAuth = (text.match(/@PreAuthorize\("([^"]+)"\)\s*(?:@[^\n]*\n\s*)*public class/) || [])[1] || '';
  const rows = [];
  const lines = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    const mm = lines[i].match(/^\s*@(Get|Post|Put|Delete|Patch)Mapping(?:\((?:value\s*=\s*|path\s*=\s*)?(?:\{)?\s*"([^"]*)")?/);
    if (!mm) continue;
    // look back over the annotation block and javadoc
    let j = i - 1, auth = '', doc = '';
    while (j >= 0 && /^\s*(@|\*|\/\*\*|\*\/|\/\/)/.test(lines[j])) {
      const a = lines[j].match(/@PreAuthorize\("([^"]+)"\)/); if (a) auth = a[1];
      if (/^\s*(\*|\/\*\*)/.test(lines[j]) && !/^\s*\*\//.test(lines[j])) doc = lines[j].replace(/^\s*(\/\*\*|\*)\s?/, '').replace(/\s*\*\/\s*$/, '').trim() + ' ' + doc;
      j--;
    }
    // look forward for the method name and more annotations
    let k = i + 1, name = '';
    while (k < lines.length && k < i + 15) {
      const a = lines[k].match(/@PreAuthorize\("([^"]+)"\)/); if (a) auth = a[1];
      const n = lines[k].match(/^\s*public\s+.*?\s(\w+)\s*\(/); if (n) { name = n[1]; break; }
      k++;
    }
    auth = auth || classAuth;
    rows.push({ method: mm[1].toUpperCase(), path: (classMap + (mm[2] || '')).replace(/\/+/g, '/') || '/', name,
      auth: auth.replace(/hasAnyRole\(|hasRole\(|\)|'/g, '').replace(/,/g, ', '), doc: doc.trim() });
  }
  if (rows.length) groups.push({ cls, file: path.relative(root, file).replace(/\\/g, '/'), rows });
}

const total = groups.reduce((n, g) => n + g.rows.length, 0);
let md = `# 06 – API Documentation

Simple English. **Generated from the source code** by \`scripts/docs-pdf/api-doc.js\` on ${new Date().toISOString().slice(0, 10)}.
Run it again after changing a controller.

## 1. Basics

- Base address (testing): \`http://<server>:8080\`. All data is JSON.
- Log in with \`POST /api/auth/login\` → you get \`accessToken\` and \`refreshToken\`.
- Send \`Authorization: Bearer <accessToken>\` on every other call. When it expires (60 min), call \`POST /api/auth/refresh\`.
- Payment-creating calls need an \`Idempotency-Key\` header (any unique text, max 80 characters). Sending the same key again returns the same payment.
- Errors always look like: \`{"code":"SEAT_NOT_AVAILABLE","message":"...","details":{...}}\`. Apps show text by \`code\`.
- Paths under \`/api/public/**\` need no login. \`/api/admin/**\` needs an admin role, \`/api/operator/**\` an operator role.
  "Access" below shows extra role rules written on the method; ownership checks (your own booking, your own operator) are also done inside the services.

Total endpoints: **${total}** in **${groups.length}** controllers.

## 2. Endpoints by controller
`;
for (const g of groups) {
  md += `\n### ${g.cls}\nFile: \`${g.file}\`\n\n| Method | Path | Access | Note |\n|---|---|---|---|\n`;
  for (const r of g.rows) md += `| ${r.method} | \`${r.path}\` | ${r.auth || 'logged-in / see path rule'} | ${r.doc.replace(/\|/g, '/') || r.name} |\n`;
}
fs.writeFileSync(path.join(root, 'docs', '06_API_Documentation.md'), md);
console.log('API endpoints:', total, 'controllers:', groups.length);
