/**
 * Search-engine files for the customer website, written by the build (see vite.config.ts): robots.txt, sitemap.xml
 * and a page title/description per public page. Pure functions, no browser APIs, so vite.config.ts can use them.
 *
 * The site address comes from the build environment: RB_PUBLIC_CUSTOMER_WEB_URL or VITE_SITE_URL, else Render's
 * RENDER_EXTERNAL_URL (set on Render static sites). Without one, robots.txt has no Sitemap line and no sitemap.xml
 * is written, because a sitemap must use full https addresses.
 */
import type { Plugin } from 'vite';

/** Public pages that search engines may list. Private pages (trips, account, tickets, shared trips) are not here. */
export const SITEMAP_PATHS = ['/', '/download', '/bus/search', '/carpool', '/ride', '/register', '/promote', '/about', '/contact', '/faq', '/terms', '/privacy', '/refund-policy', '/delivery-policy'];

/** Pages and link prefixes search engines should skip: signed-in pages and private ticket / trip-share links. */
export const ROBOTS_DISALLOW = ['/account', '/trips', '/notifications', '/support', '/safety', '/verify-email', '/forgot', '/t/', '/b/', '/share/', '/promote/pay/'];

/** Title and description written into a page's own entry file, so Google shows the right words for that page. */
export const PAGE_META: Record<string, { title: string; description: string }> = {
  about: { title: 'About us — RideBooking', description: 'RideBooking: bus tickets, shared car rides and local Bike, Auto and Cab rides in one app, from villages to cities.' },
  contact: { title: 'Contact us — RideBooking', description: 'Contact RideBooking support for bookings, payments, refunds and safety.' },
  faq: { title: 'FAQ — RideBooking', description: 'Answers about booking bus tickets, cancellations and refunds, payments, FriendlyRide and LocalRide.' },
  terms: { title: 'Terms & Conditions — RideBooking', description: 'Terms for using the RideBooking website and app.' },
  privacy: { title: 'Privacy Policy — RideBooking', description: 'How RideBooking collects, uses and protects your personal data.' },
  'refund-policy': { title: 'Cancellation & Refund Policy — RideBooking', description: 'How to cancel bus tickets and rides on RideBooking, refund amounts and refund time.' },
  'delivery-policy': { title: 'Service Delivery Policy — RideBooking', description: 'How RideBooking delivers e-tickets and ride confirmations. No physical shipping.' },
  download: {
    title: 'Download RideBooking app (Android APK) — Bus, Carpool & Local rides',
    description: 'Download the free RideBooking Android app: book intercity buses, share car rides between cities and get a Bike, Auto or Cab in town.',
  },
  promote: {
    title: 'Advertise your shop on RideBooking — Weekly & Monthly ad plans',
    description: 'Promote your business to people booking buses and rides near you. Upload a photo, choose a weekly or monthly plan, pay by UPI.',
  },
};

/** The customer site's public https address without a trailing slash, or null when none is set or it is not https. */
export function siteUrlFrom(env: Record<string, string | undefined>): string | null {
  for (const key of ['RB_PUBLIC_CUSTOMER_WEB_URL', 'VITE_SITE_URL', 'RENDER_EXTERNAL_URL']) {
    const v = (env[key] ?? '').trim().replace(/\/+$/, '');
    if (/^https:\/\/[^\s/?#]+(\/[^\s?#]*)?$/.test(v)) return v;
  }
  return null;
}

export function robotsTxt(siteUrl: string | null): string {
  const lines = ['User-agent: *', 'Allow: /', ...ROBOTS_DISALLOW.map((p) => `Disallow: ${p}`)];
  if (siteUrl) lines.push('', `Sitemap: ${siteUrl}/sitemap.xml`);
  return lines.join('\n') + '\n';
}

function xmlEscape(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

export function sitemapXml(siteUrl: string, lastmod: string): string {
  const urls = SITEMAP_PATHS.map((p) => {
    const priority = p === '/' ? '1.0' : p === '/download' ? '0.9' : '0.7';
    return `  <url><loc>${xmlEscape(siteUrl + (p === '/' ? '/' : p))}</loc><lastmod>${lastmod}</lastmod><priority>${priority}</priority></url>`;
  });
  return `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls.join('\n')}\n</urlset>\n`;
}

/** index.html with this page's title and description, and a canonical link when the site address is known. */
export function withPageMeta(html: string, meta: { title: string; description: string } | undefined, canonical: string | null): string {
  let out = html;
  if (meta) {
    out = out.replace(/<title>[\s\S]*?<\/title>/, `<title>${xmlEscape(meta.title)}</title>`)
      .replace(/(<meta name="description" content=")[^"]*(")/, `$1${xmlEscape(meta.description)}$2`)
      .replace(/(<meta property="og:title" content=")[^"]*(")/, `$1${xmlEscape(meta.title)}$2`)
      .replace(/(<meta property="og:description" content=")[^"]*(")/, `$1${xmlEscape(meta.description)}$2`);
  }
  if (canonical) out = out.replace('</head>', `  <link rel="canonical" href="${xmlEscape(canonical)}" />\n  </head>`);
  return out;
}

/**
 * robots.txt and sitemap.xml so Google can find the site (search "RideBooking"). The sitemap needs the site's https
 * address from the build environment (see siteUrlFrom); without it only robots.txt is written.
 */
export function seoFiles(siteUrl: string | null, now: () => Date = () => new Date()): Plugin {
  return {
    name: 'rb-seo-files',
    apply: 'build',
    generateBundle() {
      this.emitFile({ type: 'asset', fileName: 'robots.txt', source: robotsTxt(siteUrl) });
      if (siteUrl) this.emitFile({ type: 'asset', fileName: 'sitemap.xml', source: sitemapXml(siteUrl, now().toISOString().slice(0, 10)) });
    },
  };
}
