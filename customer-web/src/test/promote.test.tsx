import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '../App';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { addDays, today } from '../lib/format';
import { checkAdForm, checkEditForm, editFormFromAd, editNotice, emptyAdForm, EXAMPLE_AD, exampleAd, formFromAd, isPhone, MyAd } from '../pages/PromotePages';
import { bannerTarget } from '../ui/BannerAds';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

const PLANS = { enabled: true, payReady: true, gstEnabled: false, gstPercent: 0, plans: [
  { id: 1, name: 'Weekly', days: 7, price: 499, gstAmount: 0, total: 499 },
  { id: 2, name: 'Monthly', days: 30, price: 1499, gstAmount: 0, total: 1499 },
] };

const AD: MyAd = {
  id: 42, ref: 'AD-000042', status: 'AWAITING_PAYMENT', businessName: 'Sri Sai Sweets', contactPhone: '9876543210', title: 'Sri Sai Sweets, Kakinada',
  subtitle: 'Kaja 10% off', imageUrl: '/api/public/ad-images/0123456789abcdef0123456789abcdef.png', linkType: 'WHATSAPP', linkValue: '9876543210',
  cityId: null, planId: 2, planName: 'Monthly', days: 30, startDate: '2027-01-02', endDate: '2027-01-31', price: 1499, gstAmount: 0, total: 1499,
  paymentStatus: 'UNPAID', views: 0, taps: 0,
};

const LIVE_AD: MyAd = {
  ...AD, id: 77, ref: 'AD-000077', status: 'LIVE', paymentStatus: 'CONFIRMED', cityId: 5, title: 'Hotel Annapurna', startDate: '2026-12-21', endDate: '2026-12-23', days: 3,
  canEdit: true, canChangeDate: false, canChangeCity: false, editCount: 1, nextEditNeedsApproval: true, views: 10, taps: 1,
};

type Call = { url: string; method: string; body?: unknown };

function server(calls: Call[], state: { ad: MyAd; adsOff?: boolean }) {
  return (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const method = init?.method ?? 'GET';
    const body = typeof init?.body === 'string' ? JSON.parse(init.body) : init?.body;
    calls.push({ url, method, body });
    const json = (b: unknown, status = 200) => new Response(JSON.stringify(b), { status, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json({ environment: 'TESTING' });
    if (url.endsWith('/api/public/cities')) return json([{ id: 5, name: 'Kakinada', latitude: 16.9, longitude: 82.2 }]);
    if (url.includes('/api/public/ad-plans')) return json(PLANS);
    if (url.includes('/api/public/banners')) return json(state.adsOff ? [] : [
      { id: 7, title: 'Hotel Annapurna', subtitle: 'AC rooms from 999', buttonLabel: 'Call now', imageUrl: '/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg', linkUrl: 'tel:+919000011122', service: 'ALL' },
      { id: 8, title: 'Vijaya Mobiles', imageUrl: 'https://cdn.test/m.jpg', linkUrl: 'https://wa.me/919876543210', service: 'ALL' },
    ]);
    if (url.endsWith('/api/ads/images')) return json({ url: '/api/public/ad-images/0123456789abcdef0123456789abcdef.png' });
    if (url.endsWith('/api/ads') && method === 'POST') return json(AD);
    if (url.endsWith('/api/ads/mine')) return json([{ ...AD, id: 9, ref: 'AD-000009', status: 'ENDED', views: 120, taps: 7 }, LIVE_AD]);
    if (url.endsWith('/api/ads/77') && method === 'PUT') return json({ ...LIVE_AD, editCount: 2, editStatus: 'PENDING' });
    if (url.endsWith('/api/ads/42/payment')) return json({ ref: 'AD-000042', total: 1499, payReady: true, upiId: 'owner@ybl', upiName: 'OWNER', upiLink: 'upi://pay?pa=owner%40ybl&am=1499.00', paymentStatus: state.ad.paymentStatus });
    if (url.endsWith('/api/ads/42/paid')) { state.ad = { ...state.ad, status: 'PAYMENT_CHECK', paymentStatus: 'SUBMITTED', paymentUtr: '434512987654' }; return json(state.ad); }
    if (url.endsWith('/api/ads/42/payment-qr.png')) return new Response(new Blob(['png']), { status: 200, headers: { 'Content-Type': 'image/png' } });
    if (url.endsWith('/api/ads/42')) return json(state.ad);
    return json([]);
  }) as typeof fetch;
}

function renderAt(path: string, signedIn: boolean, adsOff = false, wrap?: (f: typeof fetch) => typeof fetch) {
  const calls: Call[] = [];
  const state = { ad: { ...AD }, adsOff };
  const storage = new MemStorage();
  if (signedIn) {
    storage.setItem('t.access', 'tok');
    storage.setItem('t.refresh', 'ref');
    storage.setItem('t.user', JSON.stringify({ id: 3, phone: '9876543210', fullName: 'Srinivas', roles: ['CUSTOMER'] }));
  }
  const api = new ApiClient({ base: 'http://test', storageKey: 't', storage, fetchFn: wrap ? wrap(server(calls, state)) : server(calls, state) });
  render(<AuthProvider api={api}><MemoryRouter initialEntries={[path]}><AppRoutes /></MemoryRouter></AuthProvider>);
  return { calls, state };
}

describe('ads on the home page', () => {
  it('top banner shows title, one line and button; Offers row has cards with Ad tag, arrows and the promote link', async () => {
    renderAt('/', false);
    const top = await screen.findByAltText('Hotel Annapurna');
    expect(top.getAttribute('src')).toBe('http://test/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg');
    expect(top.closest('a')?.getAttribute('href')).toBe('tel:+919000011122');
    const offers = await screen.findByRole('region', { name: 'Offers near you' });
    expect(within(offers).getByText('AC rooms from 999')).toBeInTheDocument();
    expect(within(offers).getByText('Call now')).toBeInTheDocument();
    expect(within(offers).getAllByText('Ad')).toHaveLength(2);
    expect(within(offers).getByRole('button', { name: 'More offers' })).toBeInTheDocument();
    expect(within(offers).getByText('Vijaya Mobiles').closest('a')?.getAttribute('href')).toBe('https://wa.me/919876543210');
    expect(screen.getAllByRole('link', { name: /Promote my business/ })[0]).toHaveAttribute('href', '/promote');
  });

  it('all ads switched off: no top banner and no Offers row; the rest of the home stays', async () => {
    const { calls } = renderAt('/', false, true);
    await waitFor(() => expect(calls.some((c) => c.url.includes('/api/public/banners'))).toBe(true));
    expect((await screen.findAllByRole('link', { name: /Promote my business/ })).length).toBeGreaterThan(0);
    expect(screen.queryByRole('region', { name: 'Featured' })).toBeNull();
    expect(screen.queryByRole('region', { name: 'Offers near you' })).toBeNull();
    expect(document.querySelector('.top-banner')).toBeNull();
  });

  it('top banner has left/right arrow buttons and clickable dots', async () => {
    renderAt('/', false);
    const featured = await screen.findByRole('region', { name: 'Featured' });
    const dot = (n: number) => within(featured).getByRole('button', { name: `Show banner ${n}` });
    expect(dot(1)).toHaveAttribute('aria-current', 'true');
    await userEvent.click(within(featured).getByRole('button', { name: 'Next banner' }));
    expect(dot(2)).toHaveAttribute('aria-current', 'true');
    await userEvent.click(within(featured).getByRole('button', { name: 'Next banner' })); // wraps to the first
    expect(dot(1)).toHaveAttribute('aria-current', 'true');
    await userEvent.click(within(featured).getByRole('button', { name: 'Previous banner' }));
    expect(dot(2)).toHaveAttribute('aria-current', 'true');
    await userEvent.click(dot(1));
    expect(dot(1)).toHaveAttribute('aria-current', 'true');
  });

  it('phone-call links are allowed, unsafe ones are not', () => {
    expect(bannerTarget('tel:+919876543210')).toEqual({ external: 'tel:+919876543210' });
    expect(bannerTarget('tel:abc')).toEqual({});
  });
});

describe('Promote my business', () => {
  it('form checks: photo, words, tap number and plan', () => {
    const e = checkAdForm({ ...emptyAdForm(''), linkValue: '12' });
    expect(Object.keys(e)).toEqual(expect.arrayContaining(['imageUrl', 'businessName', 'contactPhone', 'title', 'linkValue', 'planId']));
    const ok = { ...emptyAdForm('9876543210'), imageUrl: 'https://x/a.jpg', businessName: 'Shop', title: 'Shop', planId: '1' };
    expect(checkAdForm(ok)).toEqual({});
    expect(checkAdForm({ ...ok, linkType: 'WEBSITE', linkValue: 'shop.com' }).linkValue).toBe('Link must start with https://');
    expect(formFromAd(AD).startDate).toBe(addDays(today(), 1));
    expect(isPhone('Mozilla/5.0 (Linux; Android 14) Mobile')).toBe(true);
    expect(isPhone('Mozilla/5.0 (Windows NT 10.0; Win64; x64)')).toBe(false);
  });

  it('guests see plans and a sign-in button', async () => {
    renderAt('/promote', false);
    expect(await screen.findByRole('heading', { name: 'Promote my business' })).toBeInTheDocument();
    expect(await screen.findByRole('radio', { name: /Monthly/ })).toHaveAttribute('aria-checked', 'true');
    expect(screen.getByRole('link', { name: 'Sign in to continue' })).toHaveAttribute('href', '/login?next=%2Fpromote');
  });

  it('signed in: upload photo, fill, continue to UPI payment, then "I have paid" shows the receipt', async () => {
    const { calls } = renderAt('/promote', true);
    const user = userEvent.setup();
    await screen.findByLabelText('Upload photo');
    await user.upload(screen.getByLabelText('Upload photo'), new File(['x'], 'shop.png', { type: 'image/png' }));
    expect(await screen.findByAltText('Your ad photo')).toHaveAttribute('src', 'http://test/api/public/ad-images/0123456789abcdef0123456789abcdef.png');
    await user.type(screen.getByLabelText('Business name'), 'Sri Sai Sweets');
    await user.type(screen.getByLabelText('2. Title'), 'Sri Sai Sweets, Kakinada');
    await user.type(screen.getByLabelText('3. One line about your offer'), 'Kaja 10% off');
    await user.selectOptions(screen.getByLabelText('5. Where to show'), '5');
    expect(screen.getByLabelText('WhatsApp')).toHaveValue('9876543210');
    // My ads: old ad with views and Run again
    expect(await screen.findByText('👁 120 views · 👆 7 taps')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Continue to pay ₹1,499' }));
    const create = calls.find((c) => c.method === 'POST' && c.url.endsWith('/api/ads'))!;
    expect(create.body).toMatchObject({ businessName: 'Sri Sai Sweets', title: 'Sri Sai Sweets, Kakinada', linkType: 'WHATSAPP', linkValue: '9876543210', cityId: 5, planId: 2 });

    // Pay page: amount, UPI ID, QR
    expect(await screen.findByRole('heading', { name: 'Pay by UPI' })).toBeInTheDocument();
    expect(await screen.findByText('owner@ybl')).toBeInTheDocument();
    expect(screen.getByText('₹1,499')).toBeInTheDocument();
    await user.type(screen.getByLabelText('UTR / Transaction ID (optional)'), '434512987654');
    await user.selectOptions(screen.getByLabelText('Paid from (optional)'), 'PhonePe');
    await user.click(screen.getByRole('button', { name: 'I have paid' }));
    expect(await screen.findByRole('heading', { name: 'Payment sent for checking' })).toBeInTheDocument();
    expect(screen.getByText('434512987654')).toBeInTheDocument();
    const paid = calls.find((c) => c.url.endsWith('/api/ads/42/paid'))!;
    expect(paid.body).toEqual({ utr: '434512987654', paidFrom: 'PhonePe' });
    await waitFor(() => expect(calls.some((c) => c.url.endsWith('/payment-qr.png'))).toBe(true));
  });

  it('example ad on the create form; edit rules in simple words', async () => {
    renderAt('/promote', true);
    const ex = await screen.findByLabelText('Example ad');
    expect(within(ex).getByText(EXAMPLE_AD.title)).toBeInTheDocument();
    expect(within(ex).getByAltText('Example ad photo').getAttribute('src')).toMatch(/^data:image\/svg\+xml/);
    expect(exampleAd(null)).toEqual({ title: EXAMPLE_AD.title, subtitle: EXAMPLE_AD.subtitle, tap: 'WhatsApp', image: null });
    expect(exampleAd({ title: 'Ravi Mobiles, Guntur', line: '-', imageUrl: 'https://cdn.test/s.jpg' }))
      .toEqual({ title: 'Ravi Mobiles, Guntur', subtitle: EXAMPLE_AD.subtitle, tap: 'WhatsApp', image: 'https://cdn.test/s.jpg' });
    expect(editNotice({ ...AD })).toBe('You can change anything until you pay.');
    expect(editNotice({ ...LIVE_AD, nextEditNeedsApproval: false })).toMatch(/first change after approval goes live at once.*Paid dates, plan and city stay the same/);
    expect(editNotice(LIVE_AD)).toMatch(/needs our team's OK/);
    const pending = editFormFromAd({ ...LIVE_AD, pendingEdit: { title: 'New name', imageUrl: LIVE_AD.imageUrl, linkType: 'CALL', linkValue: '9876543210', cityId: 5 } });
    expect(pending).toMatchObject({ title: 'New name', linkType: 'CALL', startDate: '2026-12-21', cityId: '5' });
    // A paid ad that started keeps its old start date: no date error
    expect(checkEditForm({ ...pending, startDate: '2026-12-01' }, false).startDate).toBeUndefined();
  });

  it('Admin changes every word, sample text and the example photo of the form', async () => {
    const texts: Record<string, string> = {
      'promote.title': 'Mee shop ad', 'promote.fields': 'Photo pettandi | Pedda photo', 'promote.samples': 'my-photo-link',
      'promote.example.title': 'Ila undali', 'promote.example.tips': 'Photo | manchi photo\nPeru | {title} laaga',
    };
    renderAt('/promote', true, false, (f) => (async (input: RequestInfo | URL, init?: RequestInit) => {
      const reply = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
      if (String(input).includes('/api/public/site-content')) return reply({ lang: 'en', items: Object.fromEntries(Object.entries(texts).map(([k, body]) => [k, { body }])) });
      if (String(input).includes('/api/public/ad-plans')) return reply({ ...PLANS, example: { title: 'Nissy HomeFood, Pothavaram', line: 'Pootharekulu 10% off', tap: 'WhatsApp', imageUrl: '/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg' } });
      return f(input, init);
    }) as typeof fetch);
    expect(await screen.findByRole('heading', { name: 'Mee shop ad' })).toBeInTheDocument();
    expect(await screen.findByText('Pedda photo')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('my-photo-link')).toBeInTheDocument();
    expect(screen.getByLabelText('2. Title')).toHaveAttribute('placeholder', 'Nissy HomeFood, Pothavaram');
    expect(screen.getByLabelText('3. One line about your offer')).toHaveAttribute('placeholder', 'Pootharekulu 10% off');
    expect(screen.getByText('Ila undali')).toBeInTheDocument();
    expect(screen.getByText(/Nissy HomeFood, Pothavaram laaga/)).toBeInTheDocument();
    expect(screen.getByAltText('Example ad photo')).toHaveAttribute('src', 'http://test/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg');
  });

  it('paid live ad: Edit locks dates and city, and sends the change for OK', async () => {
    const { calls } = renderAt('/promote', true);
    const user = userEvent.setup();
    const edits = await screen.findAllByRole('button', { name: 'Edit' });
    expect(edits).toHaveLength(1); // the ended ad cannot be edited
    await user.click(edits[0]);
    expect(screen.getByText(/Editing AD-000077/)).toBeInTheDocument();
    expect(screen.getByLabelText('Start date')).toBeDisabled();
    expect(screen.getByLabelText('5. Where to show')).toBeDisabled();
    expect(screen.queryByLabelText('Example ad')).toBeNull();
    const title = screen.getByLabelText('2. Title');
    await user.clear(title);
    await user.type(title, 'Hotel Annapurna, AC rooms');
    await user.click(screen.getByRole('button', { name: 'Send change for OK' }));
    await waitFor(() => expect(calls.some((c) => c.method === 'PUT' && c.url.endsWith('/api/ads/77'))).toBe(true));
    const put = calls.find((c) => c.method === 'PUT')!;
    expect(put.body).toMatchObject({ title: 'Hotel Annapurna, AC rooms', cityId: 5, startDate: '2026-12-21' });
    expect(put.body).not.toHaveProperty('endDate');
  });
});
