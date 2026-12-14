import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { money } from '../lib/format';
import { Icon } from './Icon';
import { openRazorpayCheckout } from '../lib/razorpay';

export function errorText(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.details && Object.keys(e.details).length) return Object.values(e.details).join(' ');
    return e.message;
  }
  return e instanceof Error ? e.message : 'Something went wrong';
}

/** Loads data with loading / error / reload state. */
export function useAsync<T>(load: () => Promise<T>, deps: unknown[]) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [loading, setLoading] = useState(true);
  const seq = useRef(0);
  const run = useCallback(async () => {
    const my = ++seq.current;
    setLoading(true);
    setError(null);
    try {
      const d = await load();
      if (my === seq.current) setData(d);
    } catch (e) {
      if (my === seq.current) setError(e);
    } finally {
      if (my === seq.current) setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  useEffect(() => { run(); }, [run]);
  return { data, error, loading, reload: run, setData };
}

export function Loading({ text = 'Loading…' }: { text?: string }) {
  return <div className="state" role="status"><span className="spinner" aria-hidden="true" /> <div>{text}</div></div>;
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return (
    <div className="state" role="alert">
      <div className="state-title">Could not load this</div>
      <div className="muted">{errorText(error)}</div>
      {onRetry && <button className="btn mt" onClick={onRetry}>Try again</button>}
    </div>
  );
}

export function Empty({ icon = 'search', title, children }: { icon?: string; title: string; children?: React.ReactNode }) {
  return (
    <div className="state">
      <div className="state-icon"><Icon name={icon} size={28} /></div>
      <div className="state-title">{title}</div>
      {children && <div className="muted">{children}</div>}
    </div>
  );
}

/** Shows loading / error / empty, else the content. */
export function Async<T>({ state, empty, children }: {
  state: { data: T | null; error: unknown; loading: boolean; reload: () => void };
  empty?: (d: T) => React.ReactNode | null;
  children: (d: T) => React.ReactNode;
}) {
  if (state.loading && state.data == null) return <Loading />;
  if (state.error) return <ErrorState error={state.error} onRetry={state.reload} />;
  if (state.data == null) return null;
  const e = empty?.(state.data);
  return <>{e ?? children(state.data)}</>;
}

export function Field({ label, error, hint, children, id }: { label: string; error?: string; hint?: string; id: string; children: React.ReactNode }) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children}
      {error ? <div className="err" id={id + '-err'}>{error}</div> : hint ? <div className="hint">{hint}</div> : null}
    </div>
  );
}

export function Modal({ title, onClose, children, footer }: { title: string; onClose: () => void; children: React.ReactNode; footer?: React.ReactNode }) {
  useEffect(() => {
    const k = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', k);
    return () => window.removeEventListener('keydown', k);
  }, [onClose]);
  return (
    <div className="modal-back" onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div className="modal" role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-head"><h2>{title}</h2><button className="btn btn-ghost icon-btn" aria-label="Close" onClick={onClose}><Icon name="close" /></button></div>
        <div className="modal-body">{children}</div>
        {footer && <div className="modal-foot">{footer}</div>}
      </div>
    </div>
  );
}

const TONE: Record<string, string> = {
  CONFIRMED: 'ok', COMPLETED: 'ok', PAID: 'ok', SUCCESS: 'ok', ACCEPTED: 'ok', BOARDED: 'ok', RESOLVED: 'ok',
  PENDING: 'warn', PENDING_PAYMENT: 'warn', COUNTERED: 'warn', SEARCHING: 'warn', OPEN: 'info', IN_PROGRESS: 'info',
  STARTED: 'info', ARRIVED: 'info', PARTIALLY_CANCELLED: 'warn', PARTIALLY_REFUNDED: 'warn', REFUNDED: 'info', CANCELLED: 'bad', FAILED: 'bad', REJECTED: 'bad', EXPIRED: 'bad', NO_DRIVER: 'bad',
};

export function StatusBadge({ value }: { value: unknown }) {
  const v = String(value ?? '');
  return <span className={'badge badge-' + (TONE[v] ?? 'muted')}>{v.replace(/_/g, ' ').toLowerCase()}</span>;
}

/** Hook: returns a function that sends guests to sign in and back to this page afterwards. */
export function useRequireLogin() {
  const { user } = useAuth();
  const nav = useNavigate();
  const loc = useLocation();
  return useCallback((reason?: string) => {
    if (user) return true;
    const next = loc.pathname + loc.search;
    nav('/login?next=' + encodeURIComponent(next) + (reason ? '&reason=' + encodeURIComponent(reason) : ''));
    return false;
  }, [user, nav, loc]);
}

// ---------- toast ----------
let pushToast: (t: { text: string; bad?: boolean }) => void = () => {};
export const toast = (text: string, bad = false) => pushToast({ text, bad });

export function Toaster() {
  const [t, setT] = useState<{ text: string; bad?: boolean } | null>(null);
  useEffect(() => {
    pushToast = (x) => { setT(x); window.setTimeout(() => setT((c) => (c === x ? null : c)), 4000); };
    return () => { pushToast = () => {}; };
  }, []);
  return t ? <div className={'toast' + (t.bad ? ' bad' : '')} role="status">{t.text}</div> : null;
}

// ---------- payment (sandbox simulator in local testing, Razorpay test/live checkout on hosted servers) ----------
export interface PaymentView { paymentRef: string; amount: number; status: string; method: string; provider?: string; providerOrderId?: string }

/**
 * After an API created a payment: cash needs nothing more. Local testing uses the sandbox simulator (tester picks
 * success/failure). Hosted DEV/production opens Razorpay's checkout; DEV accepts only Razorpay TEST keys.
 */
export function PaymentDialog({ payment, description, onDone }: { payment: PaymentView; description: string; onDone: (status: string | null) => void }) {
  const { api, config, user } = useAuth();
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [testMode, setTestMode] = useState<boolean | null>(null);
  const sandbox = payment.provider === 'SANDBOX_SIMULATOR' || (payment.provider == null && config.paymentSandbox);
  const razorpay = payment.provider === 'RAZORPAY' && !!payment.providerOrderId;
  const complete = async (success: boolean) => {
    setBusy(true);
    setErr(null);
    try {
      const r = await api.post<PaymentView>(`/api/payments/${payment.paymentRef}/sandbox/complete`,
        { success, ...(success ? {} : { failureReason: 'Tester chose failure' }) });
      onDone(r.status);
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };
  const payOnline = async () => {
    setBusy(true);
    setErr(null);
    try {
      const m = await api.get<{ keyId?: string; testMode?: boolean }>('/api/payments/methods');
      if (!m.keyId) throw new Error('Online payment is not available right now.');
      setTestMode(!!m.testMode);
      const proof = await openRazorpayCheckout({
        keyId: m.keyId, orderId: payment.providerOrderId!, amountPaise: Math.round(payment.amount * 100), description,
        prefill: { name: user?.fullName, contact: user?.phone, email: user?.email ?? undefined },
      });
      if (!proof) { setBusy(false); return; } // closed the window: booking stays unpaid until it times out
      const r = await api.post<PaymentView>(`/api/payments/${payment.paymentRef}/verify`,
        { providerPaymentId: proof.razorpay_payment_id, signature: proof.razorpay_signature });
      onDone(r.status);
    } catch (e) {
      setErr(errorText(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal title={sandbox ? 'Test payment' : 'Payment'} onClose={() => onDone(null)}>
      {sandbox ? (
        <div className="stack">
          <div className="alert alert-warn">Testing environment: no real money moves. Choose what the payment gateway should answer.</div>
          <div><div className="muted small">{description}</div><div className="big-amount">{money(payment.amount)}</div>
            <div className="muted small mono">Ref {payment.paymentRef}</div></div>
          {err && <div className="alert alert-bad" role="alert">{err}</div>}
          <button className="btn btn-primary btn-lg" disabled={busy} onClick={() => complete(true)}><Icon name="check" />Payment succeeds</button>
          <button className="btn btn-lg" disabled={busy} onClick={() => complete(false)}><Icon name="close" />Payment fails</button>
        </div>
      ) : razorpay ? (
        <div className="stack">
          {(testMode ?? config.environment !== 'PRODUCTION') && (
            <div className="alert alert-warn">Test payment (Razorpay test mode): no real money moves. Use Razorpay test cards or test UPI.</div>
          )}
          <div><div className="muted small">{description}</div><div className="big-amount">{money(payment.amount)}</div>
            <div className="muted small mono">Ref {payment.paymentRef}</div></div>
          {err && <div className="alert alert-bad" role="alert">{err}</div>}
          <button className="btn btn-primary btn-lg" disabled={busy} onClick={payOnline}><Icon name="check" />{busy ? 'Waiting for payment…' : 'Pay ' + money(payment.amount)}</button>
        </div>
      ) : (
        <div className="alert alert-info">Online payment is not set up in this environment yet. Your booking is saved; pay later from My trips.</div>
      )}
    </Modal>
  );
}
