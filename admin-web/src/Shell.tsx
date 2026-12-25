import { useState } from 'react';
import { DeveloperCredit, EnvBadge } from './ui/EnvBadge';
import { NavLink, Outlet } from 'react-router-dom';
import { ACCENTS, ThemeMode, useAuth, useTheme } from './lib/auth';
import { BrandMark, Icon } from './ui/Icon';
import { visibleNav } from './nav';
import { adminRole, ROLE_NAMES } from './Login';

/** Role line under the portal name: one Admin Portal, the role decides the dashboard and menu. */
export function roleLabel(roles: string[]): string {
  const role = adminRole(roles);
  return role ? ROLE_NAMES[role] : 'Admin';
}

export function Shell() {
  const { api, user, logout } = useAuth();
  const { mode, setMode, accent, setAccent } = useTheme('rb.admin');
  const [open, setOpen] = useState(false);
  // Wide screens: the menu button hides or shows the side menu (remembered). Phones: it opens the menu as a drawer.
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem('rb.admin.menuHidden') === '1');
  const toggleMenu = () => {
    if (window.matchMedia?.('(max-width: 900px)').matches) { setOpen(!open); return; }
    const next = !collapsed;
    setCollapsed(next);
    localStorage.setItem('rb.admin.menuHidden', next ? '1' : '0');
  };
  const groups = visibleNav(user?.roles ?? []);
  return (
    <div className={'shell' + (collapsed ? ' collapsed' : '')}>
      <aside className={'sidebar' + (open ? ' open' : '')} aria-label="Main menu">
        <div className="brand">
          <BrandMark />
          <div><div className="brand-name">RideBooking</div><div className="brand-sub">Admin Portal · {roleLabel(user?.roles ?? [])}</div></div>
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
        <div className="sidebar-foot">BookTheBus · FriendlyRide · LocalRide<DeveloperCredit api={api} /></div>
      </aside>
      <div className="main">
        <header className="topbar">
          <button className="btn btn-ghost menu-btn" aria-label={collapsed || !open ? 'Show menu' : 'Hide menu'} aria-expanded={!collapsed} onClick={toggleMenu}><Icon name="menu" /></button>
          <span className="topbar-brand"><BrandMark size={26} /><b>Admin Portal</b></span>
          <EnvBadge api={api} />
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
