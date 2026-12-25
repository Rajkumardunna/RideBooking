import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { visibleNav } from '../nav';
import { SiteContentPage, check } from '../pages/SiteContentPage';
import { ToastProvider } from '../ui/components';
import { CONTENT_BY_KEY } from '../../../customer-web/src/content/siteContent';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

function renderPage(roles: string[], items: Record<string, unknown> = {}) {
  const s = memStorage();
  s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles }));
  const calls: { method: string; url: string; body?: unknown }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    const u = String(url);
    calls.push({ method: init?.method ?? 'GET', url: u, body: init?.body ? JSON.parse(String(init.body)) : undefined });
    const body = u.includes('/api/admin/site-content') && (init?.method ?? 'GET') === 'GET'
      ? { lang: 'en', items, english: items, languages: [{ code: 'en', name: 'English', enabled: true }, { code: 'te', name: 'Telugu', enabled: true }] }
      : u.includes('/api/admin/settings') && (init?.method ?? 'GET') === 'GET' ? [
        { key: 'branding.developer_credit', value: 'Developed by Rajkumardhunna', valueType: 'STRING' },
        { key: 'branding.developer_credit.enabled', value: 'true', valueType: 'BOOLEAN' }]
      : {};
    return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn });
  render(<ToastProvider><AuthProvider api={api}><SiteContentPage /></AuthProvider></ToastProvider>);
  return calls;
}

describe('Admin > Website content', () => {
  it('only Super Admin sees the menu item', () => {
    const labels = (roles: string[]) => visibleNav(roles).flatMap((g) => g.items.map((i) => i.label));
    expect(labels(['SUPER_ADMIN'])).toContain('Website content');
    expect(labels(['CITY_ADMIN'])).not.toContain('Website content');
    expect(labels(['SUPPORT_ADMIN'])).not.toContain('Website content');
  });

  it('shows the website built-in texts and the changed ones', async () => {
    renderPage(['SUPER_ADMIN'], { 'home.hero.title': { body: 'Ekkadiki?', updatedAt: '2026-12-21T10:00:00Z' } });
    const hero = await screen.findByRole('region', { name: 'Big heading at the top' });
    expect(within(hero).getByText('Ekkadiki?')).toBeInTheDocument();
    expect(within(hero).getByText(/^Changed/)).toBeInTheDocument();
    const why = screen.getByRole('region', { name: '"Why us" heading' });
    expect(within(why).getByText('Why RideBooking?')).toBeInTheDocument();
    expect(within(why).getByText('Built-in text')).toBeInTheDocument();
  });

  it('edits a text with preview and saves it with a reason', async () => {
    const calls = renderPage(['SUPER_ADMIN']);
    const card = await screen.findByRole('region', { name: '"Why us" heading' });
    fireEvent.click(within(card).getByRole('button', { name: 'Edit' }));
    fireEvent.change(within(card).getByLabelText('Text'), { target: { value: 'Mana **RideBooking**' } });
    expect(within(card).getByText('RideBooking').tagName).toBe('B');
    fireEvent.click(within(card).getByRole('button', { name: 'Save change' }));
    fireEvent.change(await screen.findByLabelText('Reason (required)'), { target: { value: 'Telugu touch' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save change' }));
    await screen.findByText('Website text saved');
    const put = calls.find((c) => c.method === 'PUT')!;
    expect(put.url).toContain('/api/admin/site-content/home.why.title?lang=en');
    expect(put.body).toEqual({ body: 'Mana **RideBooking**', reason: 'Telugu touch' });
  });

  it('changes and turns off the Developed by line in the Footer section', async () => {
    const calls = renderPage(['SUPER_ADMIN']);
    fireEvent.change(await screen.findByLabelText('Section'), { target: { value: 'Footer' } });
    const card = await screen.findByRole('region', { name: 'Developed by line' });
    const box = within(card).getByLabelText('Developed by text');
    expect(box).toHaveValue('Developed by Rajkumardhunna');
    fireEvent.change(box, { target: { value: ' ' } });
    expect(within(card).getByRole('button', { name: 'Save text' })).toBeDisabled();
    fireEvent.change(box, { target: { value: 'Made by Nissy ' } });
    fireEvent.click(within(card).getByRole('button', { name: 'Save text' }));
    fireEvent.change(await screen.findByLabelText('Reason (required)'), { target: { value: 'New line' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save change' }));
    await screen.findByText('Developed by line saved');
    fireEvent.click(await within(card).findByRole('button', { name: 'Turn off' }));
    fireEvent.change(await screen.findByLabelText('Reason (required)'), { target: { value: 'Hide it' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Turn off' }));
    await waitFor(() => expect(calls.filter((c) => c.method === 'PUT').map((c) => ({ url: c.url, body: c.body }))).toEqual([
      { url: 'http://x/api/admin/settings/branding.developer_credit', body: { value: 'Made by Nissy', reason: 'New line' } },
      { url: 'http://x/api/admin/settings/branding.developer_credit.enabled', body: { value: 'false', reason: 'Hide it' } },
    ]));
  });

  it('City Admin gets no editor', async () => {
    renderPage(['CITY_ADMIN']);
    expect(await screen.findByText('Only Super Admin can change website content.')).toBeInTheDocument();
  });

  it('checks text before saving', () => {
    expect(check(CONTENT_BY_KEY['home.hero.title'], '  ')).toMatch(/empty/);
    expect(check(CONTENT_BY_KEY['faq.topics'], 'nope')).toMatch(/format/);
    expect(check(CONTENT_BY_KEY['faq.topics'], JSON.stringify([{ key: 'bus', title: 'Bus', items: [{ q: 'Q', a: '' }] }]))).toMatch(/answer/);
    expect(check(CONTENT_BY_KEY['home.trust.items'], 'a|b\nc|d\ne|f\ng|h\ni|j')).toMatch(/Only 4/);
    expect(check(CONTENT_BY_KEY['faq.topics'], CONTENT_BY_KEY['faq.topics'].default)).toBeNull();
  });
});
