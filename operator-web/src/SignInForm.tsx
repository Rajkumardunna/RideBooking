import { FormEvent, useEffect, useState } from 'react';
import type { UserView } from './lib/api';
import { ApiError, otpNotice } from './lib/api';
import { EnvBadge } from './ui/EnvBadge';
import { useAuth } from './lib/auth';
import { Field, TextField, errorText } from './ui/components';

/**
 * Sign-in used by the staff portals: password, one-time code (OTP), and Forgot password.
 * `onSignedIn` may check the account's role and sign it out again with a message.
 */
type Mode = 'password' | 'otp' | 'reset';
const PHONE = /^[6-9][0-9]{9}$/;
const STRONG = /^(?=.*[A-Za-z])(?=.*[0-9]).{8,72}$/;
export const RESEND_SECONDS = 30;

export function PasswordField({ label, value, onChange, error, autoComplete }: { label: string; value: string; onChange: (v: string) => void; error?: string; autoComplete: string }) {
  const [show, setShow] = useState(false);
  return (
    <Field label={label} error={error}>
      {(id) => (
        <div style={{ position: 'relative' }}>
          <input id={id} className="input" type={show ? 'text' : 'password'} value={value} autoComplete={autoComplete} aria-invalid={!!error}
            onChange={(e) => onChange(e.target.value)} style={{ paddingRight: 64 }} />
          <button type="button" className="btn btn-ghost btn-sm" aria-pressed={show} aria-label={show ? 'Hide password' : 'Show password'}
            onClick={() => setShow(!show)} style={{ position: 'absolute', right: 4, top: '50%', transform: 'translateY(-50%)' }}>
            {show ? 'Hide' : 'Show'}
          </button>
        </div>
      )}
    </Field>
  );
}

export function SignInForm({ heading, notice, onSignedIn, initialPhone = '', children }: { heading: React.ReactNode; notice?: string; onSignedIn?: (u: UserView) => Promise<void> | void; initialPhone?: string; children?: React.ReactNode }) {
  const { api, login, loginWithOtp } = useAuth();
  const [mode, setMode] = useState<Mode>('password');
  const [phone, setPhone] = useState(initialPhone);
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [codeSent, setCodeSent] = useState(false);
  /** Admin 2-step sign-in: the password was right and the server sent a code. */
  const [secondStep, setSecondStep] = useState(false);
  const [testCode, setTestCode] = useState<string | null>(null);
  const [wait, setWait] = useState(0);
  const [busy, setBusy] = useState(false);
  const [info, setInfo] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (wait <= 0) return;
    const t = setTimeout(() => setWait(wait - 1), 1000);
    return () => clearTimeout(t);
  }, [wait]);

  const switchTo = (m: Mode) => {
    setMode(m); setErrors({}); setInfo(''); setCode(''); setCodeSent(false); setSecondStep(false); setTestCode(null); setWait(0);
  };
  const run = async (fn: () => Promise<void>) => {
    if (busy) return; // one request at a time: no double submits
    setBusy(true);
    try { await fn(); } catch (err) { setErrors({ form: errorText(err) }); } finally { setBusy(false); }
  };
  const checkPhone = () => {
    if (PHONE.test(phone)) return true;
    setErrors({ phone: 'Enter a valid 10-digit mobile number' });
    return false;
  };
  /** Password sign-in. An admin account may answer OTP_REQUIRED: then the form asks for the code. */
  const passwordSignIn = async (otp?: string) => {
    let u: UserView;
    try {
      u = await login(phone, password, otp);
    } catch (err) {
      if (!(err instanceof ApiError) || err.code !== 'OTP_REQUIRED') throw err;
      setSecondStep(true);
      setCode('');
      setWait(RESEND_SECONDS);
      setInfo(err.message);
      return;
    }
    await onSignedIn?.(u);
  };
  const sendCode = () => {
    if (!checkPhone() || wait > 0) return;
    setErrors({});
    return run(async () => {
      const r = await api.sendOtp(phone, mode === 'reset' ? 'RESET_PASSWORD' : 'LOGIN');
      setCodeSent(true);
      setTestCode(r.testOtp ?? null);
      setWait(r.resendAfterSeconds ?? RESEND_SECONDS);
      setInfo(otpNotice(r, phone));
    });
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!checkPhone()) return;
    if (mode === 'password') {
      if (password.length < 8) { setErrors({ password: 'Password has at least 8 characters' }); return; }
      if (secondStep && !/^[0-9]{6}$/.test(code)) { setErrors({ code: 'Enter the 6-digit code' }); return; }
      setErrors({});
      return run(() => passwordSignIn(secondStep ? code : undefined));
    }
    if (!codeSent) return sendCode();
    if (!/^[0-9]{6}$/.test(code)) { setErrors({ code: 'Enter the 6-digit code' }); return; }
    if (mode === 'otp') {
      setErrors({});
      return run(async () => { const u = await loginWithOtp(phone, code); await onSignedIn?.(u); });
    }
    const errs: Record<string, string> = {};
    if (!STRONG.test(newPassword)) errs.newPassword = 'At least 8 characters with a letter and a number';
    if (confirm !== newPassword) errs.confirm = 'The two passwords are not the same';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    return run(async () => {
      await api.resetPassword(phone, code, newPassword);
      switchTo('password');
      setPassword('');
      setInfo('Password changed. Sign in with your new password.');
    });
  };

  const title = mode === 'password' ? heading : mode === 'otp' ? 'Sign in with a code' : 'Reset your password';
  const action = mode === 'password' ? (busy ? 'Signing in…' : secondStep ? 'Verify and sign in' : 'Sign in')
    : !codeSent ? (busy ? 'Sending…' : 'Send code')
      : mode === 'otp' ? (busy ? 'Checking…' : 'Verify and sign in') : (busy ? 'Saving…' : 'Save new password');

  return (
    <form className="card card-pad login-card stack" onSubmit={submit} noValidate aria-busy={busy}>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <h2>{title}</h2><EnvBadge api={api} />
      </div>
      {notice && !errors.form && !info && <div className="alert alert-bad" role="alert">{notice}</div>}
      {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
      {info && !errors.form && <div className="alert alert-info" role="status">{info}</div>}
      <TextField label="Mobile number" inputMode="numeric" autoComplete="tel-national" value={phone} disabled={codeSent || secondStep}
        onChange={(v) => setPhone(v.replace(/\D/g, '').slice(0, 10))} error={errors.phone} placeholder="10-digit number" />
      {mode === 'password' && !secondStep && (
        <PasswordField label="Password" value={password} onChange={setPassword} error={errors.password} autoComplete="current-password" />
      )}
      {secondStep && (
        <>
          <TextField label="6-digit code" inputMode="numeric" autoComplete="one-time-code" value={code}
            onChange={(v) => setCode(v.replace(/\D/g, '').slice(0, 6))} error={errors.code} />
          <button type="button" className="btn btn-ghost btn-sm" style={{ alignSelf: 'flex-start' }} disabled={wait > 0 || busy}
            onClick={() => { setErrors({}); void run(() => passwordSignIn()); }}>
            {wait > 0 ? `Send again in ${wait} s` : 'Send a new code'}
          </button>
        </>
      )}
      {mode !== 'password' && codeSent && (
        <>
          <TextField label="6-digit code" inputMode="numeric" autoComplete="one-time-code" value={code}
            onChange={(v) => setCode(v.replace(/\D/g, '').slice(0, 6))} error={errors.code}
            hint={testCode ? `Your code is ${testCode}` : undefined} />
          <button type="button" className="btn btn-ghost btn-sm" style={{ alignSelf: 'flex-start' }} disabled={wait > 0 || busy} onClick={sendCode}>
            {wait > 0 ? `Send again in ${wait} s` : 'Send a new code'}
          </button>
        </>
      )}
      {mode === 'reset' && codeSent && (
        <>
          <PasswordField label="New password" value={newPassword} onChange={setNewPassword} error={errors.newPassword} autoComplete="new-password" />
          <PasswordField label="Type the new password again" value={confirm} onChange={setConfirm} error={errors.confirm} autoComplete="new-password" />
        </>
      )}
      <button className="btn btn-primary" type="submit" disabled={busy}>{action}</button>
      <div className="row small" style={{ justifyContent: 'space-between' }}>
        {mode === 'password' && !secondStep
          ? <><button type="button" className="btn btn-ghost btn-sm" onClick={() => switchTo('otp')}>Sign in with OTP</button>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => switchTo('reset')}>Forgot password?</button></>
          : <button type="button" className="btn btn-ghost btn-sm" onClick={() => switchTo('password')}>Back to password sign-in</button>}
      </div>
      {children}
    </form>
  );
}
