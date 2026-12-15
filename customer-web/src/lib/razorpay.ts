/**
 * Razorpay Standard Checkout for the web. The server creates the order; this opens Razorpay's own payment
 * window (card/UPI details never touch RideBooking), then the server checks the signature and asks Razorpay
 * whether the money was captured. In DEV the server accepts only Razorpay TEST keys: no real money moves.
 */
const SCRIPT = 'https://checkout.razorpay.com/v1/checkout.js';

export interface RazorpaySuccess { razorpay_payment_id: string; razorpay_order_id: string; razorpay_signature: string }

interface RazorpayInstance { open(): void; on(event: string, cb: (r: unknown) => void): void }
type RazorpayCtor = new (options: Record<string, unknown>) => RazorpayInstance;

let loading: Promise<RazorpayCtor> | null = null;

export function loadRazorpay(): Promise<RazorpayCtor> {
  const w = window as unknown as { Razorpay?: RazorpayCtor };
  if (w.Razorpay) return Promise.resolve(w.Razorpay);
  if (!loading) {
    loading = new Promise((resolve, reject) => {
      const s = document.createElement('script');
      s.src = SCRIPT;
      s.async = true;
      s.onload = () => (w.Razorpay ? resolve(w.Razorpay) : reject(new Error('Payment window could not start')));
      s.onerror = () => { loading = null; reject(new Error('Payment window could not load. Check your internet connection.')); };
      document.head.appendChild(s);
    });
  }
  return loading;
}

export interface CheckoutOptions {
  keyId: string;
  orderId: string;
  amountPaise: number;
  description: string;
  prefill?: { name?: string; contact?: string; email?: string };
}

/** Opens the checkout. Resolves with Razorpay's proof, or null when the customer closed the window. */
export async function openRazorpayCheckout(o: CheckoutOptions): Promise<RazorpaySuccess | null> {
  const Razorpay = await loadRazorpay();
  return new Promise((resolve) => {
    const rz = new Razorpay({
      key: o.keyId,
      order_id: o.orderId,
      amount: o.amountPaise,
      currency: 'INR',
      name: 'RideBooking',
      description: o.description,
      prefill: o.prefill ?? {},
      theme: { color: '#0f766e' },
      handler: (r: RazorpaySuccess) => resolve(r),
      modal: { ondismiss: () => resolve(null) },
    });
    rz.open();
  });
}
