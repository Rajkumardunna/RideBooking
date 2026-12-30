import { FormEvent, useEffect, useState } from 'react';
import { ApiError, otpNotice } from './lib/api';
import { useAuth } from './lib/auth';
import { EnvBadge, LaunchOfferNote } from './ui/EnvBadge';
import { TextField, errorText } from './ui/components';
import { PasswordField, RESEND_SECONDS } from './SignInForm';

const PHONE = /^[6-9][0-9]{9}$/;
const STRONG = /^(?=.*[A-Za-z])(?=.*[0-9]).{8,72}$/;
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/**
 * New bus operator: creates a RideBooking account right here (mobile number + code + name + password) and is signed in.
 * The portal then asks for the travels details ("Register my travels"); RideBooking Admin approves the operator.
 * Uses the same account as the RideBooking app, so the person can also book tickets with it.
 */
export function SignUpForm({ onSignIn }: { onSignIn: (phone?: string) => void }) {
  const { api, register } = useAuth();
  const [phone, setPhone] = useState('');
  const [codeSent, setCodeSent] = useState(false);
  const [testCode, setTestCode] = useState<string | null>(null);
  const [wait, setWait] = useState(0);
  const [f, setF] = useState({ code: '', name: '', email: '', password: '', confirm: '' });
  const [busy, setBusy] = useState(false);
  const [info, setInfo] = useState('');
  const [registered, setRegistered] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});

  useEffect(() => {
    if (wait <= 0) return;
    const t = setTimeout(() => setWait(wait - 1), 1000);
    return () => clearTimeout(t);
  }, [wait]);

  const run = async (fn: () => Promise<void>) => {
    if (busy) return; // one request at a time: no double submits
    setBusy(true);
    try { await fn(); } catch (err) {
      setRegistered(err instanceof ApiError && err.code === 'PHONE_ALREADY_REGISTERED');
      setErrors({ form: errorText(err) });
    } finally { setBusy(false); }
  };

  const sendCode = () => {
    if (!PHONE.test(phone)) { setErrors({ phone: 'Enter a valid 10-digit mobile number' }); return; }
    if (wait > 0) return;
    setErrors({}); setRegistered(false);
    return run(async () => {
      const r = await api.sendOtp(phone, 'REGISTER');
      setCodeSent(true);
      setTestCode(r.testOtp ?? null);
      setWait(r.resendAfterSeconds ?? RESEND_SECONDS);
      setInfo(otpNotice(r, phone));
    });
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (!codeSent) return sendCode();
    const errs: Record<string, string> = {};
    if (!/^[0-9]{6}$/.test(f.code)) errs.code = 'Enter the 6-digit code';
    if (f.name.trim().length < 2) errs.name = 'Enter your full name';
    if (f.email.trim() && !EMAIL.test(f.email.trim())) errs.email = 'Enter a valid email or leave it empty';
    if (!STRONG.test(f.password)) errs.password = 'At least 8 characters with a letter and a number';
    if (f.confirm !== f.password) errs.confirm = 'The two passwords are not the same';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    return run(async () => { await register(phone, f.code, f.name.trim(), f.password, f.email.trim() || undefined); });
  };

  const changeNumber = () => {
    setCodeSent(false); setTestCode(null); setWait(0); setInfo(''); setErrors({}); setF({ ...f, code: '' });
  };

  return (
    <form className="card card-pad login-card stack" onSubmit={submit} noValidate aria-busy={busy}>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <h2>Create operator account</h2><EnvBadge api={api} />
      </div>
      <p className="small muted" style={{ margin: 0 }}>
        Step {codeSent ? 2 : 1} of 3 · {codeSent ? 'Your details and password' : 'Verify your mobile number'}. Step 3: register your travels.
      </p>
      <LaunchOfferNote api={api} />
      {errors.form && (
        <div className="alert alert-bad" role="alert">
          {errors.form}
          {registered && <> <button type="button" className="btn btn-ghost btn-sm" onClick={() => onSignIn(phone)}>Sign in</button></>}
        </div>
      )}
      {info && !errors.form && <div className="alert alert-info" role="status">{info}</div>}
      <TextField label="Mobile number" inputMode="numeric" autoComplete="tel-national" value={phone} disabled={codeSent}
        onChange={(v) => setPhone(v.replace(/\D/g, '').slice(0, 10))} error={errors.phone} placeholder="10-digit number" />
      {codeSent && (
        <>
          <button type="button" className="btn btn-ghost btn-sm" style={{ alignSelf: 'flex-start' }} onClick={changeNumber}>Change number</button>
          <TextField label="6-digit code" inputMode="numeric" autoComplete="one-time-code" value={f.code}
            onChange={(v) => setF({ ...f, code: v.replace(/\D/g, '').slice(0, 6) })} error={errors.code}
            hint={testCode ? `Your code is ${testCode}` : undefined} />
          <button type="button" className="btn btn-ghost btn-sm" style={{ alignSelf: 'flex-start' }} disabled={wait > 0 || busy} onClick={sendCode}>
            {wait > 0 ? `Send again in ${wait} s` : 'Send a new code'}
          </button>
          <TextField label="Your full name" autoComplete="name" value={f.name} onChange={(v) => setF({ ...f, name: v })} error={errors.name} />
          <TextField label="Email (optional)" type="email" inputMode="email" autoComplete="email" value={f.email} onChange={(v) => setF({ ...f, email: v })} error={errors.email} />
          <PasswordField label="Password" value={f.password} onChange={(v) => setF({ ...f, password: v })} error={errors.password} autoComplete="new-password" />
          <PasswordField label="Type the password again" value={f.confirm} onChange={(v) => setF({ ...f, confirm: v })} error={errors.confirm} autoComplete="new-password" />
        </>
      )}
      <button className="btn btn-primary" type="submit" disabled={busy}>
        {!codeSent ? (busy ? 'Sending…' : 'Send code') : (busy ? 'Creating…' : 'Create account')}
      </button>
      <div className="row small" style={{ justifyContent: 'space-between' }}>
        <span className="muted">Already have a RideBooking account?</span>
        <button type="button" className="btn btn-ghost btn-sm" onClick={() => onSignIn()}>Sign in</button>
      </div>
      <p className="small muted" style={{ margin: 0 }}>
        After this you register your travels; RideBooking Admin approves new operators. You can use the same mobile number and password in the RideBooking app.
      </p>
    </form>
  );
}
