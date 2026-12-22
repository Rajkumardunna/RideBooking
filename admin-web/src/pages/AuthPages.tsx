import { FormEvent, useState } from 'react';
import { useAuth } from '../lib/auth';
import { ErrorState, KeyValues, LoadingState, PageHeader, SelectField, TextField, errorText, useAsync } from '../ui/components';

/** Super Admin: the sign-in / OTP policy in force. Values are changed in System Configuration (category AUTH). */
export function AuthPolicyPage() {
  const { api } = useAuth();
  const { data, error, loading, reload } = useAsync(() => api.get<Record<string, unknown>>('/api/admin/auth/otp-policy'), []);
  return (
    <>
      <PageHeader title="Sign-in & OTP" subtitle="How one-time codes are delivered and limited. Change otp.* values in System Configuration (category AUTH); every change needs a reason and is audited. The server ignores modes its environment does not allow: TEST and LOG never work in production." />
      <div className="card">
        {loading ? <LoadingState /> : error ? <ErrorState error={error} onRetry={reload} /> : data && <KeyValues data={data} />}
      </div>
    </>
  );
}

/**
 * DEV only: read the newest TEST-mode OTP or email-verification token for a tester's number / address.
 * The server answers only on testing/DEV servers and only for Super Admin and Support Admin; every lookup is audited.
 */
export function DevCodesPage() {
  const { api } = useAuth();
  const [phone, setPhone] = useState('');
  const [purpose, setPurpose] = useState('REGISTER');
  const [email, setEmail] = useState('');
  const [result, setResult] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const look = async (e: FormEvent, path: string) => {
    e.preventDefault();
    setErr(null);
    setResult(null);
    try {
      const r = await api.get<{ otp?: string; token?: string; expiresAt?: string }>(path);
      setResult(r.otp ? `Code ${r.otp} (valid until ${new Date(r.expiresAt ?? '').toLocaleTimeString()})` : `Token ${r.token}`);
    } catch (x) {
      setErr(/not found/i.test(errorText(x)) ? 'No active code for this number (or code look-up is switched off on this server).' : errorText(x));
    }
  };
  return (
    <>
      <PageHeader title="Verification codes" subtitle="Where SMS and email delivery are switched off, the latest sign-in code or email link for an account is read here. Only Super Admin and Support Admin can open this page, and every look-up is recorded in the audit log." />
      <div className="grid-2">
        <form className="card stack" onSubmit={(e) => look(e, `/api/dev/otp?phone=${encodeURIComponent(phone)}&purpose=${purpose}`)}>
          <h3>Mobile OTP</h3>
          <TextField label="Tester mobile number" value={phone} onChange={setPhone} inputMode="tel" required />
          <SelectField label="Purpose" value={purpose} onChange={setPurpose}
            options={['REGISTER', 'LOGIN', 'RESET_PASSWORD', 'CHANGE_PHONE', 'ADMIN_LOGIN'].map((v) => ({ value: v, label: v }))} />
          <button className="btn btn-primary" type="submit">Show code</button>
        </form>
        <form className="card stack" onSubmit={(e) => look(e, `/api/dev/email-token?email=${encodeURIComponent(email)}`)}>
          <h3>Email verification</h3>
          <TextField label="Tester email" value={email} onChange={setEmail} inputMode="email" required />
          <button className="btn btn-primary" type="submit">Show token</button>
        </form>
      </div>
      {result && <div className="alert alert-info mono" role="status">{result}</div>}
      {err && <div className="alert alert-bad" role="alert">{err}</div>}
    </>
  );
}
