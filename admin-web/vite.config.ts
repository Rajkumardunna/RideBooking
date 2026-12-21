/// <reference types="vitest" />
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import { ALL_NAV_ITEMS, LEGACY_PORTAL_PATHS } from './src/nav';


/**
 * Static hosts without a rewrite rule (for example a Render static site) answer "Not Found" for client-side
 * routes such as /super-admin. This writes a copy of index.html at every known route (route/index.html and
 * route.html), so direct links and browser refresh work on any host. Routes with parameters (/share/:token)
 * still need the host's SPA rewrite rule: Source /*, Destination /index.html, Action Rewrite.
 */
export function spaEntryPages(routes: string[]): Plugin {
  return {
    name: 'rb-spa-entry-pages',
    apply: 'build',
    enforce: 'post',
    generateBundle(_options, bundle) {
      const index = bundle['index.html'];
      if (!index || index.type !== 'asset') this.error('index.html missing from the build');
      for (const route of new Set(routes)) {
        const p = route.replace(/^\/+|\/+$/g, '');
        if (!p || p.includes(':') || p.includes('*')) continue;
        this.emitFile({ type: 'asset', fileName: `${p}/index.html`, source: index.source });
        this.emitFile({ type: 'asset', fileName: `${p}.html`, source: index.source });
      }
    },
  };
}

export default defineConfig({
  plugins: [react(), spaEntryPages([...LEGACY_PORTAL_PATHS, ...ALL_NAV_ITEMS.map((i) => i.path)])],
  // fs.allow '..': the Website content page reads the website's own texts from ../customer-web/src/content.
  server: { port: 5173, strictPort: true, fs: { allow: ['..'] } },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
