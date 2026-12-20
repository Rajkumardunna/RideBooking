import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { PAGE_META, robotsTxt, seoFiles, siteUrlFrom, sitemapXml, withPageMeta } from '../seo';
import { CUSTOMER_STATIC_ROUTES } from '../staticRoutes';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

function renderAt(path: string, appConfig: unknown) {
  const fetchFn = (async (input: RequestInfo | URL) => {
    const url = String(input);
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json(appConfig);
    return json([]);
  }) as typeof fetch;
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
}

const RELEASE = { version: '0.2.0', build: 31, releaseNotes: '- Bus ticket share\n- Faster start', apkUrl: 'https://example.org/RideBooking.apk', sha256: 'a'.repeat(64) };

describe('Download the app page (/download)', () => {
  it('is a public static page', () => {
    expect(CUSTOMER_STATIC_ROUTES).toContain('/download');
  });

  it('shows the download button from app.apk_url with version, notes and install steps', async () => {
    renderAt('/download', { environment: 'TESTING', latestRelease: RELEASE });
    const link = await screen.findByRole('link', { name: /Download for Android/ });
    expect(link).toHaveAttribute('href', RELEASE.apkUrl);
    expect(screen.getByText(/Version 0\.2\.0 \(build 31\)/)).toBeInTheDocument();
    expect(screen.getByText('Bus ticket share')).toBeInTheDocument();
    expect(screen.getByText('Faster start')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'How to install' })).toBeInTheDocument();
    expect(screen.getByText(/Allow from this source/)).toBeInTheDocument();
    expect(screen.getByText(RELEASE.sha256)).toBeInTheDocument();
    expect(document.title).toBe(PAGE_META.download.title);
  });

  it('says the link is coming soon when no download link is set (no broken button)', async () => {
    renderAt('/download', { environment: 'TESTING', latestRelease: { version: '0.1.0', build: 1 } });
    expect(await screen.findByText(/download link is coming soon/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Download for Android/ })).toBeNull();
  });

  it('home page and footer link to the download page', async () => {
    renderAt('/', { environment: 'TESTING' });
    expect(await screen.findByRole('link', { name: /Get the Android app/ })).toHaveAttribute('href', '/download');
    expect(screen.getByRole('link', { name: 'Download the app' })).toHaveAttribute('href', '/download');
  });
});

describe('Download App on the home page', () => {
  it('header has a Download App button on every page', async () => {
    renderAt('/', { environment: 'TESTING' });
    expect(await screen.findByRole('link', { name: 'Download App' })).toHaveAttribute('href', '/download');
  });

  it('hero downloads the APK straight away when app.apk_url is set', async () => {
    renderAt('/', { environment: 'TESTING', latestRelease: RELEASE });
    expect(await screen.findByRole('link', { name: /Download the Android app/ })).toHaveAttribute('href', RELEASE.apkUrl);
    expect(screen.getByRole('link', { name: /How to install/ })).toHaveAttribute('href', '/download');
  });

  it('no hero download button without a download link', async () => {
    renderAt('/', { environment: 'TESTING' });
    await screen.findByRole('link', { name: 'Download App' });
    expect(screen.queryByRole('link', { name: /Download the Android app/ })).toBeNull();
  });
});

describe('search engine files', () => {
  it('site address: https only, trailing slash dropped, Render address as fallback', () => {
    expect(siteUrlFrom({})).toBeNull();
    expect(siteUrlFrom({ RB_PUBLIC_CUSTOMER_WEB_URL: 'http://plain.example' })).toBeNull();
    expect(siteUrlFrom({ RB_PUBLIC_CUSTOMER_WEB_URL: 'https://ridebooking.example/' })).toBe('https://ridebooking.example');
    expect(siteUrlFrom({ RENDER_EXTERNAL_URL: 'https://rb.onrender.com' })).toBe('https://rb.onrender.com');
    expect(siteUrlFrom({ VITE_SITE_URL: 'https://a.example', RENDER_EXTERNAL_URL: 'https://b.example' })).toBe('https://a.example');
  });

  it('robots.txt allows the site, hides private pages and names the sitemap', () => {
    const r = robotsTxt('https://rb.example');
    expect(r).toContain('Allow: /\n');
    for (const p of ['/account', '/trips', '/t/', '/b/', '/share/']) expect(r).toContain(`Disallow: ${p}\n`);
    expect(r).toContain('Sitemap: https://rb.example/sitemap.xml');
    expect(robotsTxt(null)).not.toContain('Sitemap');
  });

  it('sitemap.xml lists public pages only, with full addresses', () => {
    const x = sitemapXml('https://rb.example', '2026-12-20');
    expect(x).toContain('<loc>https://rb.example/</loc>');
    expect(x).toContain('<loc>https://rb.example/download</loc>');
    expect(x).not.toContain('/account');
    expect(x).not.toContain('/trips');
    expect(x).toContain('<lastmod>2026-12-20</lastmod>');
  });

  it('page meta replaces title and description and adds a canonical link', () => {
    const html = '<head><title>Old</title><meta name="description" content="old" /><meta property="og:title" content="old" /></head>';
    const out = withPageMeta(html, PAGE_META.download, 'https://rb.example/download');
    expect(out).toContain('<title>Download RideBooking app');
    expect(out).toContain('<meta name="description" content="Download the free RideBooking Android app');
    expect(out).toContain('<meta property="og:title" content="Download RideBooking app');
    expect(out).toContain('<link rel="canonical" href="https://rb.example/download" />');
    expect(withPageMeta(html, undefined, null)).toBe(html);
  });

  function runBuild(plugins: { generateBundle?: unknown }[], bundle: Record<string, { type: string; source: string }>) {
    const files: Record<string, string> = {};
    const ctx = { emitFile: (f: { fileName: string; source: string }) => { files[f.fileName] = f.source; }, error: (m: string) => { throw new Error(m); } };
    for (const p of plugins) (p.generateBundle as (this: unknown, o: unknown, b: unknown) => void).call(ctx, {}, bundle);
    return files;
  }

  it('the build writes robots.txt and sitemap.xml', () => {
    const files = runBuild([seoFiles('https://rb.example', () => new Date('2026-12-20T10:00:00Z'))], {});
    expect(files['robots.txt']).toContain('Sitemap: https://rb.example/sitemap.xml');
    expect(files['sitemap.xml']).toContain('<lastmod>2026-12-20</lastmod>');
  });

  it('without a site address the build writes robots.txt only', () => {
    const files = runBuild([seoFiles(null)], {});
    expect(Object.keys(files)).toEqual(['robots.txt']);
  });
});
