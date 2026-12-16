import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { ApiClient, tabStorage } from './lib/api';
import { AuthProvider, RequireRole, useAuth } from './lib/auth';
import { Login } from './Login';
import { ALL_ADMINS, ALL_NAV_ITEMS, LEGACY_PORTAL_PATHS } from './nav';
import { Shell } from './Shell';
import { ToastProvider } from './ui/components';
import { ROUTES } from './routes';

export const adminApi = new ApiClient({ storageKey: 'rb.admin', storage: tabStorage('rb.admin') });

/** Old per-role addresses (/super-admin, /city-admin, /support-admin) lead to the one admin portal at /. */
export const isLegacyPortalPath = (path: string) => LEGACY_PORTAL_PATHS.includes(path.replace(/\/+$/, '') || '/');

function Gate() {
  const { user } = useAuth();
  const { pathname } = useLocation();
  // One Main Admin Portal and one sign-in for every admin role. The backend checks every request again.
  if (isLegacyPortalPath(pathname)) return <Navigate to="/" replace />;
  if (!user || !ALL_ADMINS.some((r) => user.roles.includes(r))) return <Login />;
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
        <AuthProvider api={adminApi} sessionGuard>
          <Gate />
        </AuthProvider>
      </ToastProvider>
    </BrowserRouter>
  );
}
