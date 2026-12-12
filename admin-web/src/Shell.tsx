import { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import { ACCENTS, ThemeMode, useAuth, useTheme } from './lib/auth';
import { BrandMark, Icon } from './ui/Icon';
import { visibleNav } from './nav';

/** Which admin portal this is, from the highest admin role. */
export function portalName(roles: string[]): string {
  if (roles.includes('SUPER_ADMIN')) return 'Super Admin Portal';
  if (roles.includes('CITY_ADMIN')) return 'City Admin Portal';
  if (roles.includes('SUPPORT_ADMIN')) return 'Support Portal';
  return 'Admin Portal';
}

export function Shell() {
  const { user, logout } = useAuth();
  const { mode, setMode, accent, setAccent } = useTheme('rb.admin');
  const [open, setOpen] = useState(false);
  const groups = visibleNav(user?.roles ?? []);
  return (
    <div className="shell">
      <aside className={'sidebar' + (open ? ' open' : '')} aria-label="Main menu">
        <div className="brand">
          <BrandMark />
          <div><div className="brand-name">RideBokking</div><div className="brand-sub">{portalName(user?.roles ?? [])}</div></div>
        </div>
        <nav>
          {groups.map((g) => (
            <div className="nav-group" key={g.title}>
              <div className="nav-title">{g.title}</div>
              {g.items.map((i) => (
                <NavLink key={i.path} to={i.path} end={i.path === '/'} className={({ isActive }) => 'nav-link' + (isActive ? ' active' : '')} onClick={() => setOpen(false)}>
                  <span className="nav-icon"><Icon name={i.icon} /></span>{i.label}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        <div className="sidebar-foot">BookTheBus · FriendlyRide · LocalRide<br />Developed by Rajkumardunna</div>
      </aside>
      <div className="main">
        <header className="topbar">
          <button className="btn btn-ghost menu-btn" aria-label="Open menu" onClick={() => setOpen(!open)}><Icon name="menu" /></button>
          <span className="topbar-brand"><BrandMark size={26} /><b>{portalName(user?.roles ?? [])}</b></span>
          <span className="env-badge" title="Testing environment: sandbox payments and test data">TESTING</span>
          <div className="spacer" />
          <label className="sr-only" htmlFor="theme">Theme</label>
          <select id="theme" className="input" style={{ width: 110 }} value={mode} onChange={(e) => setMode(e.target.value as ThemeMode)}>
            <option value="SYSTEM">System</option><option value="LIGHT">Light</option><option value="DARK">Dark</option>
          </select>
          <label className="sr-only" htmlFor="accent">Accent colour</label>
          <select id="accent" className="input" style={{ width: 120 }} value={accent} onChange={(e) => setAccent(e.target.value)}>
            {ACCENTS.map((a) => <option key={a} value={a}>{a.charAt(0) + a.slice(1).toLowerCase()}</option>)}
          </select>
          <div className="small" style={{ textAlign: 'right' }}>
            <div style={{ fontWeight: 600 }}>{user?.fullName}</div>
            <div className="muted">{user?.roles.filter((r) => r !== 'CUSTOMER').map((r) => r.replace('_', ' ')).join(', ')}</div>
          </div>
          <button className="btn btn-sm" onClick={() => logout()}><Icon name="logout" size={16} />Log out</button>
        </header>
        <main className="content" id="main"><Outlet /></main>
      </div>
    </div>
  );
}
