import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { ApiClient } from './lib/api';
import { AuthProvider, RequireRole, useAuth } from './lib/auth';
import { Login, PORTALS, PortalMismatch, portalForPath } from './Login';
import { ALL_ADMINS, ALL_NAV_ITEMS } from './nav';
import { Shell } from './Shell';
import { ToastProvider } from './ui/components';
import { ROUTES } from './routes';

export const adminApi = new ApiClient({ storageKey: 'rb.admin' });

function Gate() {
  const { user } = useAuth();
  const { pathname } = useLocation();
  const portal = portalForPath(pathname);
  if (user && portal && !user.roles.includes(portal.role)) return <PortalMismatch portal={portal} roles={user.roles} />;
  if (!user || !ALL_ADMINS.some((r) => user.roles.includes(r))) {
    // One admin app, three entry pages: /super-admin, /city-admin and /support-admin each accept only their
    // own role; / accepts any admin role. The backend checks every request again, whatever page was used.
    if (portal) return <Login key={portal.path} title={portal.title} subtitle={portal.subtitle} allowed={[portal.role]} portal={portal} />;
    return <Login title="Run the whole platform from one place." subtitle="Buses, carpools and city rides – people, money, safety and settings, with a full audit trail." allowed={ALL_ADMINS} showPortals />;
  }
  if (PORTALS.some((p) => p.path === pathname)) return <Navigate to="/" replace />;
  return (
    <Routes>
      <Route element={<Shell />}>
        {ALL_NAV_ITEMS.map((item) => {
          const Page = ROUTES[item.path];
          return <Route key={item.path} path={item.path} element={<RequireRole roles={item.roles}>{Page ? <Page /> : null}</RequireRole>} />;
        })}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}

export function App() {
  return (
    <BrowserRouter>
      <ToastProvider>
        <AuthProvider api={adminApi}>
          <Gate />
        </AuthProvider>
      </ToastProvider>
    </BrowserRouter>
  );
}
