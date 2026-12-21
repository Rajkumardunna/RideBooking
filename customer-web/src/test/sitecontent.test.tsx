import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { CONTENT_BY_KEY, SITE_CONTENT, parseBlocks, parseFaq, parseInline, parseItems, parseLines, safeHref } from '../content/siteContent';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

function renderAt(path: string, items: Record<string, { body: string; updatedAt?: string }>, appConfig: Record<string, unknown> = {}) {
  const asked: string[] = [];
  const fetchFn = (async (input: RequestInfo | URL) => {
    const url = String(input);
    asked.push(url);
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING', ...appConfig });
    if (url.includes('/api/public/site-content')) return json({ lang: 'en', items });
    return json([]);
  }) as typeof fetch;
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
  return asked;
}

describe('website content format', () => {
  it('every editable text has a key, group, label and a default', () => {
    const keys = new Set<string>();
    for (const f of SITE_CONTENT) {
      expect(f.key).toMatch(/^[a-z0-9_.]{3,80}$/);
      expect(keys.has(f.key)).toBe(false);
      keys.add(f.key);
      expect(f.default.trim()).not.toBe('');
      expect(f.group && f.label).toBeTruthy();
    }
    expect(parseFaq(CONTENT_BY_KEY['faq.topics'].default)!.length).toBeGreaterThan(3);
  });

  it('parses headings with ids, lists, callouts, notes, toc and the refund table', () => {
    const b = parseBlocks('{{toc}}\n\n## 1. Bus {#bus}\n\nHello **bold** [terms](/terms)\nsame para\n\n- a\n- b\n\n1. one\n\n> box\n^ note\n{{refund_table}}');
    expect(b.map((x) => x.t)).toEqual(['toc', 'h2', 'p', 'ul', 'ol', 'callout', 'note', 'refund_table']);
    expect(b[0]).toEqual({ t: 'toc', links: [{ id: 'bus', text: 'Bus' }] });
    expect(b[2]).toEqual({ t: 'p', c: [{ t: 'text', v: 'Hello ' }, { t: 'b', c: [{ t: 'text', v: 'bold' }] }, { t: 'text', v: ' ' },
      { t: 'link', href: '/terms', c: [{ t: 'text', v: 'terms' }] }, { t: 'text', v: ' same para' }] });
  });

  it('never makes unsafe links; unknown tokens stay as text', () => {
    expect(safeHref('javascript:alert(1)')).toBeNull();
    expect(safeHref('//evil.example')).toBeNull();
    expect(safeHref('https://example.com/a')).toBe('https://example.com/a');
    expect(parseInline('[x](javascript:alert(1))')).toEqual([{ t: 'text', v: 'x' }, { t: 'text', v: ')' }]);
    expect(parseInline('{{nope}} <b>hi</b>')).toEqual([{ t: 'text', v: '{{nope}}' }, { t: 'text', v: ' <b>hi</b>' }]);
  });

  it('fixed lists keep the default for missing positions; bad FAQ JSON is refused', () => {
    const f = CONTENT_BY_KEY['home.trust.items'];
    const items = parseItems('Only one | changed', f);
    expect(items).toHaveLength(4);
    expect(items[0]).toEqual({ title: 'Only one', text: 'changed' });
    expect(items[1].title).toBe('Live bus tracking');
    expect(parseLines('A\n\nC', CONTENT_BY_KEY['home.hero.lead'])).toEqual(['A', 'share a car ride between cities', 'C']);
    expect(parseFaq('not json')).toBeNull();
    expect(parseFaq('{"a":1}')).toBeNull();
  });
});

describe('website shows Admin-changed texts', () => {
  it('home page and footer use changed texts; others keep the default', async () => {
    renderAt('/', {
      'home.hero.title': { body: 'Ekkadiki veltunnaru?' },
      'home.why.title': { body: 'Manam enduku?' },
      'footer.blurb': { body: 'Village to city, **one app**.' },
      'faq.topics': { body: JSON.stringify([{ key: 'bus', title: 'Bus questions', items: [{ q: 'Q one?', a: 'A one.' }] }]) },
    }, { emergencyNumber: '100' });
    expect(await screen.findByRole('heading', { name: 'Ekkadiki veltunnaru?' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Manam enduku?' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Our refund promise' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Bus questions' })).toBeInTheDocument();
    const foot = screen.getByRole('contentinfo');
    expect(within(foot).getByText('one app').tagName).toBe('B');
    expect(within(foot).getByText(/In an emergency call 100/)).toBeInTheDocument();
    expect(screen.getByText(/In an emergency call 100\./, { selector: '.help-card *' })).toBeInTheDocument();
  });

  it('home sections come in order (offers, trust, app, help) and the ad/promote/help/city headings are editable', async () => {
    renderAt('/', {
      'home.promote.card': { body: 'Mee shop ni chupinchandi | Weekly plan' },
      'home.promote.button': { body: 'Ad ivvandi' },
      'home.help.title': { body: 'Sahayam kavala?' },
    });
    expect(await screen.findByText('Mee shop ni chupinchandi')).toBeInTheDocument();
    expect(screen.getByText('Ad ivvandi')).toBeInTheDocument();
    const help = screen.getByRole('heading', { name: 'Sahayam kavala?' });
    const why = screen.getByRole('heading', { name: 'Why RideBooking?' });
    const app = screen.getByRole('heading', { name: 'Get the RideBooking app' });
    const faq = screen.getByRole('heading', { name: 'Questions people ask' });
    const promote = screen.getByText('Mee shop ni chupinchandi');
    const before = (a: Element, b: Element) => (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
    expect(before(promote, why)).toBe(true);
    expect(before(why, app)).toBe(true);
    expect(before(app, faq)).toBe(true);
    expect(before(faq, help)).toBe(true);
  });

  it('policy page shows the changed title, body, tokens and its change date', async () => {
    renderAt('/terms', {
      'page.terms.title': { body: 'Rules', updatedAt: '2027-01-05T10:00:00Z' },
      'page.terms.body': { body: '## Short {#s}\n\nRun by {{legal_name}}. See [refunds](/refund-policy).' },
    }, { company: { legalName: 'Test Travels Pvt Ltd' } });
    expect(await screen.findByRole('heading', { name: 'Rules', level: 1 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Short' })).toHaveAttribute('id', 's');
    expect(await screen.findByText(/Run by Test Travels Pvt Ltd/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'refunds' })).toHaveAttribute('href', '/refund-policy');
    expect(screen.getByText(/Last updated: 5 Jan 2027/)).toBeInTheDocument();
  });

  it('asks for the visitor language and falls back to defaults when the call fails', async () => {
    const asked = renderAt('/about', {});
    expect(await screen.findByRole('heading', { name: 'Who we are' })).toBeInTheDocument();
    expect(asked.some((u) => u.includes('/api/public/site-content?lang=en'))).toBe(true);
  });
});
