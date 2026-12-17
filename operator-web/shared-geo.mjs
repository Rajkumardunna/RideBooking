// Village lists for the route place picker are the admin portal's files (admin-web/public/geo, one JSON per district),
// not a second copy: served from there in development and copied into the build output (dist/geo).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const GEO_DIR = path.resolve(here, '../admin-web/public/geo');

export function sharedGeo() {
  return {
    name: 'rb-shared-geo',
    configureServer(server) {
      server.middlewares.use('/geo', (req, res, next) => {
        const file = path.join(GEO_DIR, decodeURIComponent((req.url ?? '').split('?')[0]));
        if (!file.startsWith(GEO_DIR) || !fs.existsSync(file) || !fs.statSync(file).isFile()) return next();
        res.setHeader('Content-Type', 'application/json');
        fs.createReadStream(file).pipe(res);
      });
    },
    closeBundle() {
      const dist = path.resolve(here, 'dist');
      if (!fs.existsSync(GEO_DIR)) { console.warn('[rb-shared-geo] admin-web/public/geo not found: village lists not copied'); return; }
      if (fs.existsSync(dist)) fs.cpSync(GEO_DIR, path.join(dist, 'geo'), { recursive: true });
    },
  };
}
