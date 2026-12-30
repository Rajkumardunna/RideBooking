import { otpNotice } from '../lib/api';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { addDays, today, validBirthDate, validPhone } from '../lib/format';
import { customerBookingOn } from '../lib/launch';
import { errorText } from '../ui/components';
import { BrandMark, Icon } from '../ui/Icon';

/** Only same-site paths are allowed as "next", so a link cannot send people to another website after sign-in. */
/** Same rule as the server for new passwords: at least one letter and one number. */
export const STRONG_PASSWORD = /^(?=.*[A-Za-z])(?=.*[0-9])/;

export function safeNext(n: string | null): string {
  return n && n.startsWith('/') && !n.startsWith('//') ? n : '/';
}

function AuthShell({ title, subtitle, children }: { title: string; subtitle: string; children: React.ReactNode }) {
  const booking = customerBookingOn(useAuth().config);
  return (
    <div className="auth-wrap">
      <section className="auth-art" aria-hidden="true">
        <BrandMark size={52} />
        {booking ? <>
        <h2>One account for buses, shared rides and city rides.</h2>
        <ul className="plain">
          <li><Icon name="bus" />BookTheBus — seats, boarding points, e-tickets</li>
          <li><Icon name="car" />FriendlyRide — share a car between cities</li>
          <li><Icon name="bike" />LocalRide — Bike, Auto or Cab in town</li>
        </ul>
        </> : <h2>RideBooking for drivers and bus operators.</h2>}
        <p className="small">The same sign-in works in the RideBooking mobile app.</p>
      </section>
      <section className="auth-pane">
        <div className="auth-card card card-pad">
          <h1>{title}</h1>
          <p className="muted">{subtitle}</p>
          {children}
        </div>
      </section>
    </div>
  );
}

function PhoneField({ value, onChange, error, id = 'phone' }: { value: string; onChange: (v: string) => void; error?: string; id?: string }) {
  return (
    <div className="field">
      <label htmlFor={id}>Mobile number</label>
      <div className="input-group"><span className="prefix">+91</span>
        <input id={id} className="input" inputMode="numeric" autoComplete="tel-national" placeholder="10-digit number" value={value}
          aria-invalid={!!error} aria-describedby={error ? id + '-err' : undefined} onChange={(e) => onChange(e.target.value.replace(/\D/g, '').slice(0, 10))} />
      </div>
      {error && <div className="err" id={id + '-err'}>{error}</div>}
    </div>
  );
}

function PasswordField({ id, label, value, onChange, error, autoComplete }: { id: string; label: string; value: string; onChange: (v: string) => void; error?: string; autoComplete: string }) {
  const [show, setShow] = useState(false);
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className="input-group">
        <input id={id} className="input" type={show ? 'text' : 'password'} autoComplete={autoComplete} value={value} aria-invalid={!!error} onChange={(e) => onChange(e.target.value)} />
        <button type="button" className="suffix" aria-label={show ? 'Hide password' : 'Show password'} onClick={() => setShow(!show)}>{show ? 'Hide' : 'Show'}</button>
      </div>
      {error && <div className="err">{error}</div>}
    </div>
  );
}

/** 6-digit code input with resend countdown. */
function OtpStep({ phone, purpose, onCode, busy, onChangeNumber }: { phone: string; purpose: 'LOGIN' | 'REGISTER' | 'RESET_PASSWORD'; onCode: (c: string) => void; busy: boolean; onChangeNumber: () => void }) {
  const { api } = useAuth();
  const [code, setCode] = useState('');
  const [left, setLeft] = useState(0);
  const [hint, setHint] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const send = async () => {
    setErr(null);
    try { const r = await api.sendOtp(phone, purpose); setHint(otpNotice(r, phone)); setLeft(30); } catch (e) { setErr(errorText(e)); }
  };
  useEffect(() => { send(); }, []); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (left <= 0) return; const t = window.setTimeout(() => setLeft(left - 1), 1000); return () => window.clearTimeout(t); }, [left]);
  return (
    <div className="stack">
      <p>We sent a 6-digit code to <b>+91 {phone}</b>. <button type="button" className="link-btn" onClick={onChangeNumber}>Change number</button></p>
      {hint && <div className="alert alert-warn small" role="status">{hint}</div>}
      <div className="field"><label htmlFor="otp">Code</label>
        <input id="otp" className="input otp-input" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={code}
          onChange={(e) => { const v = e.target.value.replace(/\D/g, '').slice(0, 6); setCode(v); if (v.length === 6) onCode(v); }} /></div>
      {err && <div className="alert alert-bad" role="alert">{err}</div>}
      <button type="button" className="btn btn-primary btn-lg block" disabled={code.length !== 6 || busy} onClick={() => onCode(code)}>{busy ? 'Checking…' : 'Verify and continue'}</button>
      <button type="button" className="btn btn-ghost" disabled={left > 0} onClick={send}>{left > 0 ? `Resend code in ${left}s` : 'Resend code'}</button>
    </div>
  );
}

export function LoginPage() {
  const { login, loginOtp, user, config } = useAuth();
  const booking = customerBookingOn(config);
  const nav = useNavigate();
  const [sp] = useSearchParams();
  const next = safeNext(sp.get('next'));
  const [mode, setMode] = useState<'password' | 'otp'>('password');
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<{ phone?: string; password?: string; form?: string }>({});
  const [busy, setBusy] = useState(false);
  const [otpStep, setOtpStep] = useState(false);

  useEffect(() => { if (user) nav(next, { replace: true }); }, [user]); // eslint-disable-line react-hooks/exhaustive-deps

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!validPhone(phone)) errs.phone = 'Enter a valid 10-digit mobile number';
    if (mode === 'password' && (password.length < 8 || password.length > 72)) errs.password = 'Use 8 to 72 characters';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    if (mode === 'otp') return setOtpStep(true);
    setBusy(true);
    try { await login(phone, password); } catch (err) { setErrors({ form: errorText(err) }); } finally { setBusy(false); }
  };

  const verify = async (code: string) => {
    setBusy(true);
    try { await loginOtp(phone, code); } catch (err) { setErrors({ form: errorText(err) }); } finally { setBusy(false); }
  };

  return (
    <AuthShell title="Sign in" subtitle={sp.get('reason') === 'book' ? 'Sign in to book. Your choices are kept.' : 'Customers and drivers use the same account.'}>
      {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
      {otpStep ? (
        <OtpStep phone={phone} purpose="LOGIN" busy={busy} onCode={verify} onChangeNumber={() => setOtpStep(false)} />
      ) : (
        <form className="stack" onSubmit={submit} noValidate>
          <div className="seg" role="tablist" aria-label="Sign-in method">
            <button type="button" role="tab" aria-selected={mode === 'password'} className={'seg-btn' + (mode === 'password' ? ' on' : '')} onClick={() => setMode('password')}>Password</button>
            <button type="button" role="tab" aria-selected={mode === 'otp'} className={'seg-btn' + (mode === 'otp' ? ' on' : '')} onClick={() => setMode('otp')}>One-time code</button>
          </div>
          <PhoneField value={phone} onChange={setPhone} error={errors.phone} />
          {mode === 'password' ? (
            <>
              <PasswordField id="pw" label="Password" value={password} onChange={setPassword} error={errors.password} autoComplete="current-password" />
              <Link to={'/forgot' + (phone ? '?phone=' + phone : '')} className="small right">Forgot password?</Link>
            </>
          ) : <p className="muted small">We will send a 6-digit code to this number.</p>}
          <button className="btn btn-primary btn-lg block" type="submit" disabled={busy}>{busy ? 'Signing in…' : mode === 'otp' ? 'Get code' : 'Sign in'}</button>
        </form>
      )}
      {!booking ? <p className="center">New here? <Link to="/">Driver or bus operator sign-up</Link></p> : <>
      <p className="center">New here? <Link to={'/register?next=' + encodeURIComponent(next)}>Create account</Link></p>
      <div className="divider"><span>or</span></div>
      <button className="btn btn-lg block" onClick={() => nav(next === '/login' ? '/' : next)}><Icon name="search" />Continue as guest</button>
      <p className="muted small center">Browse buses, shared rides and fares. Sign in only when you book.</p>
      </>}
    </AuthShell>
  );
}

export function RegisterPage() {
  const { register, user, config } = useAuth();
  const nav = useNavigate();
  const [sp] = useSearchParams();
  const next = safeNext(sp.get('next'));
  const [step, setStep] = useState<1 | 2>(1);
  const [phone, setPhone] = useState('');
  const [f, setF] = useState({ otp: '', name: '', email: '', gender: '', dob: '', password: '', again: '' });
  // Asked, optional or required: Admin > Settings, account.dob.signup.
  const dobRule = config.dateOfBirth?.signup ?? 'OPTIONAL';
  const [hint, setHint] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const { api } = useAuth();

  useEffect(() => { if (user) nav(next, { replace: true }); }, [user]); // eslint-disable-line react-hooks/exhaustive-deps

  const sendCode = async (e: FormEvent) => {
    e.preventDefault();
    if (!validPhone(phone)) return setErrors({ phone: 'Enter a valid 10-digit mobile number' });
    setBusy(true);
    setErrors({});
    try { const r = await api.sendOtp(phone, 'REGISTER'); setHint(otpNotice(r, phone)); setStep(2); } catch (err) { setErrors({ form: errorText(err) }); } finally { setBusy(false); }
  };

  const create = async (e: FormEvent) => {
    e.preventDefault();
    const er: Record<string, string> = {};
    if (!/^\d{6}$/.test(f.otp)) er.otp = 'Enter the 6-digit code';
    if (f.name.trim().length < 2) er.name = 'Enter your full name';
    if (f.email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(f.email)) er.email = 'Enter a valid email or leave it empty';
    if (dobRule === 'REQUIRED' && !f.dob) er.dob = 'Enter your date of birth';
    else if (dobRule !== 'OFF' && f.dob && !validBirthDate(f.dob)) er.dob = 'Check your date of birth';
    if (f.password.length < 8 || f.password.length > 72) er.password = 'Use 8 to 72 characters';
    else if (!STRONG_PASSWORD.test(f.password)) er.password = 'Use at least one letter and one number';
    if (f.password !== f.again) er.again = 'Passwords do not match';
    setErrors(er);
    if (Object.keys(er).length) return;
    setBusy(true);
    try {
      await register({ phone, otp: f.otp, fullName: f.name.trim(), password: f.password, ...(f.email ? { email: f.email.trim() } : {}), ...(f.gender ? { gender: f.gender } : {}), ...(dobRule !== 'OFF' && f.dob ? { dateOfBirth: f.dob } : {}) });
    } catch (err) { setErrors({ form: errorText(err) }); } finally { setBusy(false); }
  };

  return (
    <AuthShell title="Create account" subtitle={`Step ${step} of 2 · ${step === 1 ? 'Verify your number' : 'Tell us about you'}`}>
      <div className="progress" aria-hidden="true"><span style={{ width: step === 1 ? '50%' : '100%' }} /></div>
      {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
      {step === 1 ? (
        <form className="stack" onSubmit={sendCode} noValidate>
          <PhoneField value={phone} onChange={setPhone} error={errors.phone} />
          <button className="btn btn-primary btn-lg block" disabled={busy}>{busy ? 'Sending…' : 'Send code'}</button>
        </form>
      ) : (
        <form className="stack" onSubmit={create} noValidate>
          <p className="small">Code sent to <b>+91 {phone}</b>. <button type="button" className="link-btn" onClick={() => setStep(1)}>Change</button></p>
          {hint && <div className="alert alert-warn small" role="status">{hint}</div>}
          <div className="field"><label htmlFor="r-otp">6-digit code</label><input id="r-otp" className="input" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={f.otp} aria-invalid={!!errors.otp} onChange={(e) => setF({ ...f, otp: e.target.value.replace(/\D/g, '') })} />{errors.otp && <div className="err">{errors.otp}</div>}</div>
          <div className="field"><label htmlFor="r-name">Full name</label><input id="r-name" className="input" autoComplete="name" value={f.name} aria-invalid={!!errors.name} onChange={(e) => setF({ ...f, name: e.target.value })} />{errors.name && <div className="err">{errors.name}</div>}</div>
          <div className="form-grid">
            <div className="field"><label htmlFor="r-email">Email <span className="muted">(optional)</span></label><input id="r-email" type="email" className="input" autoComplete="email" value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} />{errors.email && <div className="err">{errors.email}</div>}</div>
            <div className="field"><label htmlFor="r-g">Gender <span className="muted">(optional)</span></label><select id="r-g" className="input" value={f.gender} onChange={(e) => setF({ ...f, gender: e.target.value })}><option value="">Prefer not to say</option><option value="FEMALE">Female</option><option value="MALE">Male</option><option value="OTHER">Other</option></select></div>
          </div>
          {dobRule !== 'OFF' && (
            <div className="field"><label htmlFor="r-dob">Date of birth {dobRule === 'OPTIONAL' && <span className="muted">(optional)</span>}</label>
              <input id="r-dob" type="date" className="input" autoComplete="bday" max={addDays(today(), -1)} value={f.dob} aria-invalid={!!errors.dob} onChange={(e) => setF({ ...f, dob: e.target.value })} />
              {errors.dob && <div className="err">{errors.dob}</div>}
              {config.dateOfBirth?.note && <div className="muted small">{config.dateOfBirth.note}</div>}</div>
          )}
          <PasswordField id="r-pw" label="Password (8+ characters, a letter and a number)" value={f.password} onChange={(v) => setF({ ...f, password: v })} error={errors.password} autoComplete="new-password" />
          <PasswordField id="r-pw2" label="Confirm password" value={f.again} onChange={(v) => setF({ ...f, again: v })} error={errors.again} autoComplete="new-password" />
          <button className="btn btn-primary btn-lg block" disabled={busy}>{busy ? 'Creating…' : 'Create account'}</button>
          <p className="muted small">New accounts are customer accounts. Drivers apply from the mobile app; staff accounts are created by RideBooking.</p>
        </form>
      )}
      <p className="center">Already have an account? <Link to={'/login?next=' + encodeURIComponent(next)}>Sign in</Link></p>
    </AuthShell>
  );
}

export function ForgotPage() {
  const { api } = useAuth();
  const nav = useNavigate();
  const [sp] = useSearchParams();
  const [phone, setPhone] = useState(sp.get('phone') ?? '');
  const [sent, setSent] = useState(false);
  const [hint, setHint] = useState<string | null>(null);
  const [f, setF] = useState({ otp: '', pw: '', again: '' });
  const [err, setErr] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const send = async (e: FormEvent) => {
    e.preventDefault();
    if (!validPhone(phone)) return setErr('Enter a valid 10-digit mobile number');
    setBusy(true);
    setErr(null);
    try { const r = await api.sendOtp(phone, 'RESET_PASSWORD'); setHint(otpNotice(r, phone)); setSent(true); } catch (x) { setErr(errorText(x)); } finally { setBusy(false); }
  };
  const reset = async (e: FormEvent) => {
    e.preventDefault();
    if (!/^\d{6}$/.test(f.otp)) return setErr('Enter the 6-digit code');
    if (f.pw.length < 8 || f.pw.length > 72) return setErr('New password needs 8 to 72 characters');
    if (!STRONG_PASSWORD.test(f.pw)) return setErr('New password needs at least one letter and one number');
    if (f.pw !== f.again) return setErr('Passwords do not match');
    setBusy(true);
    setErr(null);
    try {
      await api.pub('POST', '/api/auth/password/reset', { phone, otp: f.otp, newPassword: f.pw });
      nav('/login', { replace: true });
    } catch (x) { setErr(errorText(x)); } finally { setBusy(false); }
  };

  return (
    <AuthShell title="Reset password" subtitle="We will send a code to your mobile number.">
      {err && <div className="alert alert-bad" role="alert">{err}</div>}
      {!sent ? (
        <form className="stack" onSubmit={send} noValidate>
          <PhoneField value={phone} onChange={setPhone} />
          <button className="btn btn-primary btn-lg block" disabled={busy}>{busy ? 'Sending…' : 'Send code'}</button>
        </form>
      ) : (
        <form className="stack" onSubmit={reset} noValidate>
          {hint && <div className="alert alert-warn small" role="status">{hint}</div>}
          <div className="field"><label htmlFor="f-otp">6-digit code</label><input id="f-otp" className="input" inputMode="numeric" maxLength={6} value={f.otp} onChange={(e) => setF({ ...f, otp: e.target.value.replace(/\D/g, '') })} /></div>
          <PasswordField id="f-pw" label="New password" value={f.pw} onChange={(v) => setF({ ...f, pw: v })} autoComplete="new-password" />
          <PasswordField id="f-pw2" label="Confirm new password" value={f.again} onChange={(v) => setF({ ...f, again: v })} autoComplete="new-password" />
          <button className="btn btn-primary btn-lg block" disabled={busy}>{busy ? 'Saving…' : 'Save new password'}</button>
        </form>
      )}
      <p className="center"><Link to="/login">Back to sign in</Link></p>
    </AuthShell>
  );
}
