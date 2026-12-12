import { FormEvent, useState } from 'react';
import { useAuth } from './lib/auth';
import { BrandMark } from './ui/Icon';
import { TextField, errorText } from './ui/components';

/** Login for staff dashboards. `allowed` = roles that may use this dashboard. */
export function Login({ title, subtitle, allowed }: { title: string; subtitle: string; allowed?: string[] }) {
  const { login, logout } = useAuth();
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<{ phone?: string; password?: string; form?: string }>({});
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const errs: typeof errors = {};
    if (!/^[6-9][0-9]{9}$/.test(phone)) errs.phone = 'Enter a valid 10-digit mobile number';
    if (password.length < 8) errs.password = 'Password has at least 8 characters';
    setErrors(errs);
    if (Object.keys(errs).length) return;
    setBusy(true);
    try {
      const u = await login(phone, password);
      if (allowed && !allowed.some((r) => u.roles.includes(r))) {
        await logout();
        setErrors({ form: 'This account cannot use this dashboard.' });
      }
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBokking</div><div className="brand-sub">BookTheBus · FriendlyRide · LocalRide</div></div>
        </div>
        <div>
          <h1>{title}</h1>
          <p>{subtitle}</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}>Developed by Rajkumardunna</div>
      </section>
      <section className="login-pane">
        <form className="card card-pad login-card stack" onSubmit={submit} noValidate>
          <div className="row" style={{ justifyContent: 'space-between' }}>
            <h2>Sign in</h2><span className="env-badge">TESTING</span>
          </div>
          {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
          <TextField label="Mobile number" value={phone} onChange={(v) => setPhone(v.replace(/\D/g, '').slice(0, 10))} error={errors.phone} placeholder="10-digit number" />
          <TextField label="Password" type="password" value={password} onChange={setPassword} error={errors.password} />
          <button className="btn btn-primary" type="submit" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
          <p className="small muted" style={{ margin: 0 }}>Testing build. Use the test accounts listed in README.md. Never use real customer data here.</p>
        </form>
      </section>
    </div>
  );
}
