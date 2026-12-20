/// <reference types="vitest" />
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import { CUSTOMER_STATIC_ROUTES } from './src/staticRoutes';
import { PAGE_META, seoFiles, siteUrlFrom, withPageMeta } from './src/seo';


/**
 * Static hosts without a rewrite rule (for example a Render static site) answer "Not Found" for client-side
 * routes such as /super-admin. This writes a copy of index.html at every known route (route/index.html and
 * route.html), so direct links and browser refresh work on any host. Routes with parameters (/share/:token)
 * still need the host's SPA rewrite rule: Source /*, Destination /index.html, Action Rewrite.
 */
export function spaEntryPages(routes: string[], siteUrl: string | null = null): Plugin {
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
        const source = withPageMeta(String(index.source), PAGE_META[p], siteUrl ? `${siteUrl}/${p}` : null);
        this.emitFile({ type: 'asset', fileName: `${p}/index.html`, source });
        this.emitFile({ type: 'asset', fileName: `${p}.html`, source });
      }
      if (siteUrl) index.source = withPageMeta(String(index.source), undefined, `${siteUrl}/`);
    },
  };
}

// Node's process (no @types/node in this project): only the build environment variables are read.
declare const process: { env: Record<string, string | undefined> };
const SITE_URL = siteUrlFrom(process.env);

export default defineConfig({
  plugins: [react(), spaEntryPages(CUSTOMER_STATIC_ROUTES, SITE_URL), seoFiles(SITE_URL)],
  server: { port: 5175, strictPort: true },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
