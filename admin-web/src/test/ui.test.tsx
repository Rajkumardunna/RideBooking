import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider, RequireRole } from '../lib/auth';
import { visibleNav, ALL_NAV_ITEMS } from '../nav';
import { checkRefundAmount } from '../pages/PaymentPages';
import { RazorpayStatusCard, SettingDialog, checkSettingValue } from '../pages/SystemPages';
import { DataTable, ToastProvider } from '../ui/components';
import { validate } from '../ui/resource';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
function clientWithRoles(roles: string[], fetchFn: typeof fetch = async () => new Response('{}', { status: 200 })) {
  const s = memStorage();
  s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles }));
  return new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn });
}

describe('role-based navigation and guard', () => {
  it('has all 34 admin sections (27 + Launch offer + Admin User Management + Banner Ads + Ad requests + Ad plans + Website content)', () => {
    expect(ALL_NAV_ITEMS.length).toBe(34);
  });
  it('City Admin does not see money/platform admin pages', () => {
    const labels = visibleNav(['CUSTOMER', 'CITY_ADMIN']).flatMap((g) => g.items.map((i) => i.label));
    expect(labels).toContain('Drivers');
    expect(labels).toContain('Service Areas');
    expect(labels).not.toContain('Payments & Refunds');
    expect(labels).not.toContain('SOS & Safety');
    expect(labels).not.toContain('Roles & Permissions');
    expect(labels).not.toContain('Audit Logs');
  });
  it('Super Admin sees everything', () => {
    expect(visibleNav(['SUPER_ADMIN']).flatMap((g) => g.items).length).toBe(34);
  });
  it('RequireRole hides content from other roles', () => {
    render(<AuthProvider api={clientWithRoles(['SUPPORT_ADMIN'])}><RequireRole roles={['SUPER_ADMIN']}><p>secret</p></RequireRole></AuthProvider>);
    expect(screen.queryByText('secret')).toBeNull();
    expect(screen.getByText('No permission')).toBeInTheDocument();
  });
  it('RequireRole shows content to allowed roles', () => {
    render(<AuthProvider api={clientWithRoles(['SUPER_ADMIN'])}><RequireRole roles={['SUPER_ADMIN']}><p>secret</p></RequireRole></AuthProvider>);
    expect(screen.getByText('secret')).toBeInTheDocument();
  });
});

describe('form rules', () => {
  it('setting values are checked by type', () => {
    expect(checkSettingValue('INT', '15')).toBeNull();
    expect(checkSettingValue('INT', '1.5')).not.toBeNull();
    expect(checkSettingValue('BOOLEAN', 'yes')).not.toBeNull();
    expect(checkSettingValue('DECIMAL', '1.3')).toBeNull();
    expect(checkSettingValue('STRING', '  ')).not.toBeNull();
  });
  it('refund cannot be more than the amount left', () => {
    const p = { amount: 1000, refundedAmount: 400 };
    expect(checkRefundAmount('600', p)).toBeNull();
    expect(checkRefundAmount('600.01', p)).toMatch(/Cannot refund more/);
    expect(checkRefundAmount('0', p)).toMatch(/more than zero/);
    expect(checkRefundAmount('abc', p)).toMatch(/Enter an amount/);
    expect(checkRefundAmount('10.005', p)).toMatch(/2 decimals/);
  });
  it('schema validation catches required, number range and pattern', () => {
    const errs = validate([
      { name: 'a', label: 'A', required: true },
      { name: 'b', label: 'B', type: 'number', min: 1, max: 5 },
      { name: 'c', label: 'C', pattern: /^[A-Z]+$/ },
    ], { a: '', b: '9', c: 'abc' });
    expect(Object.keys(errs).sort()).toEqual(['a', 'b', 'c']);
  });
  it('setting change is not sent without a reason', async () => {
    const calls: string[] = [];
    const api = clientWithRoles(['SUPER_ADMIN'], async (url) => { calls.push(String(url)); return new Response('{}', { status: 200 }); });
    render(<ToastProvider><AuthProvider api={api}>
      <SettingDialog setting={{ key: 'payment.timeout.minutes', value: '15', valueType: 'INT', category: 'PAYMENT' }} onClose={() => {}} onSaved={() => {}} />
    </AuthProvider></ToastProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Save change' }));
    expect(await screen.findByText(/Please write a reason/)).toBeInTheDocument();
    expect(calls.filter((u) => u.includes('/api/admin/settings'))).toHaveLength(0);
  });
});

describe('Razorpay status card', () => {
  const statusClient = (body: object | null) => clientWithRoles(['SUPER_ADMIN'], async (url) =>
    String(url).includes('/razorpay-status') && body ? new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
      : new Response('{"code":"FORBIDDEN"}', { status: 403, headers: { 'Content-Type': 'application/json' } }));
  const show = (api: ApiClient) => render(<ToastProvider><AuthProvider api={api}><RazorpayStatusCard /></AuthProvider></ToastProvider>);

  it('shows switch OFF with keys configured, never the keys', async () => {
    show(statusClient({ switchOn: false, keysConfigured: true, testMode: true, onlineForCustomers: false }));
    expect(await screen.findByText('OFF (cash only)')).toBeInTheDocument();
    expect(screen.getByText('Test (no real money)')).toBeInTheDocument();
    expect(document.body.textContent).not.toMatch(/rzp_/);
  });
  it('warns when the switch is ON but the server has no keys', async () => {
    show(statusClient({ switchOn: true, keysConfigured: false, testMode: null, onlineForCustomers: false }));
    expect(await screen.findByText(/keys are not set on the server/)).toBeInTheDocument();
  });
  it('shows ON for customers when switch and keys are both there', async () => {
    show(statusClient({ switchOn: true, keysConfigured: true, testMode: true, onlineForCustomers: true }));
    expect(await screen.findByText('ON for customers')).toBeInTheDocument();
  });
  it('stays hidden when the status cannot be read', async () => {
    const { container } = show(statusClient(null));
    await new Promise((r) => setTimeout(r, 20));
    expect(container.textContent).not.toMatch(/Razorpay/);
  });
});

describe('DataTable', () => {
  it('renders rows and an empty state', () => {
    const cols = [{ key: 'name', header: 'Name' }, { key: 'ok', header: 'OK' }];
    const { rerender } = render(<DataTable columns={cols} rows={[{ name: 'Hyderabad', ok: true }]} />);
    expect(screen.getByText('Hyderabad')).toBeInTheDocument();
    expect(screen.getByText('Yes')).toBeInTheDocument();
    rerender(<DataTable columns={cols} rows={[]} emptyText="No cities" />);
    expect(screen.getByText('No cities')).toBeInTheDocument();
  });
  it('shows "Not available yet" for a missing endpoint', async () => {
    const { ApiError } = await import('../lib/api');
    render(<DataTable columns={[]} rows={undefined} error={new ApiError(404, 'NOT_FOUND', 'Not found')} />);
    expect(screen.getByText('Not available yet')).toBeInTheDocument();
  });
});

describe('portal identity and icons', () => {
  it('one Admin Portal; the role line comes from the widest admin role', async () => {
    const { roleLabel } = await import('../Shell');
    expect(roleLabel(['CUSTOMER', 'SUPER_ADMIN', 'CITY_ADMIN'])).toBe('Super Admin');
    expect(roleLabel(['CITY_ADMIN'])).toBe('City Admin');
    expect(roleLabel(['SUPPORT_ADMIN'])).toBe('Support Admin');
  });
  it('every menu item has a drawn icon', async () => {
    const { ICON_NAMES } = await import('../ui/Icon');
    const { NAV } = await import('../nav');
    for (const g of NAV) for (const i of g.items) expect(ICON_NAMES).toContain(i.icon);
  });
});

describe('sign-in policy and DEV codes navigation', () => {
  it('only Super Admin sees the OTP policy and System Configuration; Support Admin gets DEV codes', () => {
    const support = visibleNav(['SUPPORT_ADMIN']).flatMap((g) => g.items.map((i) => i.label));
    expect(support).toContain('Verification Codes');
    expect(support).not.toContain('Sign-in & OTP');
    expect(support).not.toContain('System Configuration');
    const city = visibleNav(['CITY_ADMIN']).flatMap((g) => g.items.map((i) => i.label));
    expect(city).not.toContain('Verification Codes');
    expect(city).not.toContain('System Configuration');
  });
  it('Support Admin is not offered Routes (the routes API is Super Admin and City Admin only)', () => {
    const support = visibleNav(['SUPPORT_ADMIN']).flatMap((g) => g.items.map((i) => i.path));
    expect(support).not.toContain('/routes');
    expect(visibleNav(['CITY_ADMIN']).flatMap((g) => g.items.map((i) => i.path))).toContain('/routes');
  });
});
