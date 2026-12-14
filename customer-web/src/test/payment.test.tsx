import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { PaymentDialog } from '../ui/components';

class MemStorage implements Storage {
  m = new Map<string, string>();
  getItem(k: string) { return this.m.get(k) ?? null; }
  setItem(k: string, v: string) { this.m.set(k, v); }
  removeItem(k: string) { this.m.delete(k); }
}

function setup(calls: { url: string; body?: string }[]) {
  const fetchFn = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    calls.push({ url, body: init?.body as string | undefined });
    const json = (b: unknown) => new Response(JSON.stringify(b), { status: 200, headers: { 'Content-Type': 'application/json' } });
    if (url.includes('/api/public/app-config')) return json({ environment: 'DEV', paymentSandbox: false });
    if (url.endsWith('/api/payments/methods')) return json({ methods: ['UPI'], provider: 'RAZORPAY', keyId: 'rzp_test_key', testMode: true });
    if (url.endsWith('/api/payments/PAY1/verify')) return json({ paymentRef: 'PAY1', amount: 499.5, status: 'SUCCESS', method: 'UPI' });
    return json([]);
  }) as typeof fetch;
  return new ApiClient({ base: 'http://test', storageKey: 't', storage: new MemStorage(), fetchFn });
}

describe('Razorpay checkout (hosted DEV / production)', () => {
  afterEach(() => { delete (window as unknown as { Razorpay?: unknown }).Razorpay; });

  it('opens Razorpay with the server order and sends the proof to the server for checking', async () => {
    const opened: Record<string, unknown>[] = [];
    (window as unknown as { Razorpay: unknown }).Razorpay = class {
      constructor(private o: Record<string, unknown>) { opened.push(o); }
      on() {}
      open() { (this.o.handler as (r: unknown) => void)({ razorpay_payment_id: 'pay_1', razorpay_order_id: 'order_1', razorpay_signature: 'sig' }); }
    };
    const calls: { url: string; body?: string }[] = [];
    const done = vi.fn();
    render(<AuthProvider api={setup(calls)}><MemoryRouter>
      <PaymentDialog payment={{ paymentRef: 'PAY1', amount: 499.5, status: 'CREATED', method: 'UPI', provider: 'RAZORPAY', providerOrderId: 'order_1' }}
        description="Bus ticket" onDone={done} />
    </MemoryRouter></AuthProvider>);
    expect(screen.getByText(/no real money is charged/i)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Pay/ }));
    await waitFor(() => expect(done).toHaveBeenCalledWith('SUCCESS'));
    expect(opened[0]).toMatchObject({ key: 'rzp_test_key', order_id: 'order_1', amount: 49950, currency: 'INR' });
    const verify = calls.find((c) => c.url.endsWith('/verify'))!;
    expect(JSON.parse(verify.body!)).toEqual({ providerPaymentId: 'pay_1', signature: 'sig' });
  });

  it('never shows UPI/card buttons when no gateway is configured', () => {
    render(<AuthProvider api={setup([])}><MemoryRouter>
      <PaymentDialog payment={{ paymentRef: 'PAY2', amount: 10, status: 'CREATED', method: 'UPI', provider: 'NOT_CONFIGURED' }}
        description="x" onDone={() => {}} />
    </MemoryRouter></AuthProvider>);
    expect(screen.getByText(/not set up in this environment/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Pay/ })).toBeNull();
  });
});
