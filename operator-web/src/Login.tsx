import { useAuth } from './lib/auth';
import { SignInForm } from './SignInForm';
import { BrandMark } from './ui/Icon';

/** Customer website on the same computer (port 5175): new operators create their RideBokking account there first. */
export function customerSiteUrl(path = '/register'): string {
  return `${window.location.protocol}//${window.location.hostname}:5175${path}`;
}

/** Operator portal sign-in. `allowed` = roles that may use this dashboard (any signed-in person may register a travels). */
export function Login({ title, subtitle, allowed }: { title: string; subtitle: string; allowed?: string[] }) {
  const { logout } = useAuth();
  return (
    <div className="login-wrap">
      <section className="login-art" aria-hidden="true">
        <div className="brand" style={{ padding: 0 }}>
          <BrandMark />
          <div><div className="brand-name">RideBokking</div><div className="brand-sub">Bus Operator Portal</div></div>
        </div>
        <div>
          <h1>{title}</h1>
          <p>{subtitle}</p>
        </div>
        <div className="small" style={{ color: '#7c8aa5' }}>@rajkumardunna</div>
      </section>
      <section className="login-pane">
        <SignInForm heading="Bus Operator sign in" onSignedIn={async (u) => {
          if (allowed && !allowed.some((r) => u.roles.includes(r))) {
            await logout();
            throw new Error('This account cannot use this dashboard.');
          }
        }}>
          <p className="small muted" style={{ margin: 0 }}>
            New bus operator? <a href={customerSiteUrl()}>Create a RideBokking account</a>, then sign in here and choose
            <b> Register my travels</b>. RideBokking Admin approves new operators. Staff: ask your owner to add your mobile number.
          </p>
          <p className="small muted" style={{ margin: 0 }}>Testing build. Use the test accounts listed in README.md. Never use real customer data here.</p>
        </SignInForm>
      </section>
    </div>
  );
}
