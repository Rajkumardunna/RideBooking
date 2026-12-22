import { fireEvent, render, screen, within } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { visibleNav } from '../nav';
import { AdPlansPage, AdRequest, AdRequestsPage, adActions } from '../pages/AdsPages';
import { BANNER_IMAGE, BANNER_LINK, BannersPage } from '../pages/BannersPage';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

const req: AdRequest = {
  id: 42, ref: 'AD-000042', status: 'PAYMENT_CHECK', businessName: 'Sri Sai Sweets', contactPhone: '9876543210', title: 'Sri Sai Sweets, Kakinada',
  subtitle: 'Kaja 10% off', imageUrl: '/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg', linkType: 'WHATSAPP', linkValue: '9876543210',
  cityName: 'Kakinada', planName: 'Monthly', days: 30, startDate: '2026-12-22', endDate: '2027-01-20', price: 1499, gstAmount: 0, total: 1499,
  paymentStatus: 'SUBMITTED', paymentUtr: '434512987654', paymentApp: 'PhonePe', hasProof: true, reviewStatus: 'PENDING', views: 0, taps: 0,
  createdAt: '2026-12-21T05:00:00Z',
};

function setup(handler: (url: string, init?: RequestInit) => unknown) {
  const s = memStorage();
  s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles: ['SUPER_ADMIN'] }));
  const calls: { url: string; method: string; body?: string }[] = [];
  const fetchFn = (async (url: string, init?: RequestInit) => {
    calls.push({ url: String(url), method: init?.method ?? 'GET', body: typeof init?.body === 'string' ? init.body : undefined });
    return new Response(JSON.stringify(handler(String(url), init) ?? {}), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as unknown as typeof fetch;
  return { api: new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn }), calls };
}

describe('advertiser ads (admin)', () => {
  it('only Super Admin sees Ad requests and Ad plans', () => {
    const labels = (roles: string[]) => visibleNav(roles).flatMap((g) => g.items.map((i) => i.label));
    expect(labels(['SUPER_ADMIN'])).toEqual(expect.arrayContaining(['Ad requests', 'Ad plans']));
    expect(labels(['CITY_ADMIN'])).not.toContain('Ad requests');
    expect(labels(['SUPPORT_ADMIN'])).not.toContain('Ad plans');
  });

  it('buttons follow money and review state', () => {
    expect(adActions({ paymentStatus: 'SUBMITTED', reviewStatus: 'PENDING' })).toMatchObject({ confirmMoney: true, moneyNotFound: true, approve: false, reject: true });
    expect(adActions({ paymentStatus: 'CONFIRMED', reviewStatus: 'PENDING' })).toMatchObject({ confirmMoney: false, approve: true, reject: true });
    expect(adActions({ paymentStatus: 'CONFIRMED', reviewStatus: 'APPROVED' })).toMatchObject({ approve: false, reject: false, refunded: false });
    expect(adActions({ paymentStatus: 'REFUND_DUE', reviewStatus: 'REJECTED' })).toMatchObject({ refunded: true, reject: false });
  });

  it('banner photo: https link or uploaded photo; link: web, WhatsApp, call or page', () => {
    expect(BANNER_IMAGE.test('https://cdn.x/a.jpg')).toBe(true);
    expect(BANNER_IMAGE.test('/api/public/ad-images/0123456789abcdef0123456789abcdef.png')).toBe(true);
    expect(BANNER_IMAGE.test('javascript:alert(1)')).toBe(false);
    expect(BANNER_LINK.test('https://wa.me/919876543210')).toBe(true);
    expect(BANNER_LINK.test('tel:+919876543210')).toBe(true);
    expect(BANNER_LINK.test('/bus/search')).toBe(true);
    expect(BANNER_LINK.test('javascript:alert(1)')).toBe(false);
  });

  it('lists requests to check, shows UTR, and Confirm money sends the reason', async () => {
    const { api, calls } = setup((u) => (u.includes('/api/admin/ad-requests?') ? { counts: { checkPayment: 1, approval: 0, refundDue: 0 }, items: [req] } : {}));
    render(<ToastProvider><AuthProvider api={api}><AdRequestsPage /></AuthProvider></ToastProvider>);
    const table = await screen.findByRole('table', { name: 'Ad requests' });
    expect(within(table).getByText('Sri Sai Sweets, Kakinada')).toBeInTheDocument();
    expect(within(table).getByText('434512987654')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Check money (1)' })).toBeInTheDocument();
    expect(table.querySelector('img')?.getAttribute('src')).toBe('http://x/api/public/ad-images/0123456789abcdef0123456789abcdef.jpg');
    fireEvent.click(within(table).getByRole('button', { name: 'Confirm money' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Seen in UPI app' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm money' }));
    await screen.findByText('Saved');
    const post = calls.find((c) => c.method === 'POST' && c.url.endsWith('/api/admin/ad-requests/42/confirm-payment'));
    expect(post?.body).toContain('Seen in UPI app');
  });

  it('plans page lists plans and the UPI / GST settings in simple words', async () => {
    const { api } = setup((u) => (u.includes('/api/admin/ad-plans') ? [{ id: 1, name: 'Weekly', days: 7, price: 499, active: true, sortOrder: 1 }]
      : u.includes('/api/admin/settings') ? [{ key: 'ads.upi_id', value: '-', valueType: 'STRING' }, { key: 'ads.gst_enabled', value: 'false', valueType: 'BOOLEAN' }] : {}));
    render(<ToastProvider><AuthProvider api={api}><AdPlansPage /></AuthProvider></ToastProvider>);
    const plans = await screen.findByRole('table', { name: 'Ad plans' });
    expect(within(plans).getByText('Weekly')).toBeInTheDocument();
    const settings = await screen.findByRole('table', { name: 'Ad payment settings' });
    expect(await within(settings).findByText('UPI ID that receives the money')).toBeInTheDocument();
    expect(within(settings).getByText('Add GST on ads')).toBeInTheDocument();
  });

  it('example ad photo: Admin uploads a photo and saves it', async () => {
    const url = '/api/public/ad-images/0123456789abcdef0123456789abcdef.png';
    const { api, calls } = setup((u) => (u.includes('/api/admin/ad-plans') ? [] : u.endsWith('/api/ads/images') ? { url }
      : u.includes('/api/admin/settings') ? [{ key: 'ads.example_image', value: '-', valueType: 'STRING' }] : {}));
    render(<ToastProvider><AuthProvider api={api}><AdPlansPage /></AuthProvider></ToastProvider>);
    const table = await screen.findByRole('table', { name: 'Ad payment settings' });
    fireEvent.click(await within(table).findByRole('button', { name: 'Change' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Upload photo'), { target: { files: [new File(['x'], 'shop.png', { type: 'image/png' })] } });
    expect(await within(dialog).findByDisplayValue(url)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'my own photo' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Save' }));
    await screen.findByText('Saved');
    expect(calls.find((c) => c.method === 'PUT' && c.url.endsWith('/api/admin/settings/ads.example_image'))?.body).toContain(url);
  });

  it('Add banner form has a simple hint under the boxes and an Upload photo button', async () => {
    const { api } = setup((u) => (u.includes('/api/admin/banners') || u.includes('/api/admin/cities') || u.includes('/api/admin/settings') ? [] : {}));
    render(<ToastProvider><AuthProvider api={api}><BannersPage /></AuthProvider></ToastProvider>);
    fireEvent.click(await screen.findByRole('button', { name: 'Add banner' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/The photo shown in the ad/)).toBeInTheDocument();
    expect(within(dialog).getByText(/1 = first \(the top banner\)/)).toBeInTheDocument();
    expect(within(dialog).getByText(/Only admins see this/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Upload photo')).toBeInTheDocument();
  });

  it('a waiting change shows what changed, and Approve change calls the server', async () => {
    const live: AdRequest = { ...req, status: 'LIVE', paymentStatus: 'CONFIRMED', reviewStatus: 'APPROVED', bannerId: 7, editCount: 2, editStatus: 'PENDING',
      pendingEdit: { title: 'Sri Sai Sweets, new branch', subtitle: 'Kaja 10% off', imageUrl: req.imageUrl, linkType: 'CALL', linkValue: '9876543210', cityName: 'Kakinada', startDate: req.startDate, endDate: req.endDate } };
    expect(adActions(live)).toMatchObject({ approveEdit: true, rejectEdit: true, approve: false, reject: false });
    const { api, calls } = setup((u) => (u.includes('/api/admin/ad-requests?') ? { counts: { edits: 1 }, items: [live] } : {}));
    render(<ToastProvider><AuthProvider api={api}><AdRequestsPage /></AuthProvider></ToastProvider>);
    const table = await screen.findByRole('table', { name: 'Ad requests' });
    expect(screen.getByRole('tab', { name: 'Changes to check (1)' })).toBeInTheDocument();
    const box = within(table).getByLabelText('New version waiting');
    expect(within(box).getByText('Title: Sri Sai Sweets, new branch')).toBeInTheDocument();
    expect(within(box).getByText('Tap opens: Call 9876543210')).toBeInTheDocument();
    expect(within(box).queryByText(/One line/)).toBeNull();
    fireEvent.click(within(table).getByRole('button', { name: 'Approve change' }));
    await screen.findByText(/Change approved/);
    expect(calls.some((c) => c.method === 'POST' && c.url.endsWith('/api/admin/ad-requests/42/approve-edit'))).toBe(true);
  });
});
