import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { ApiClient, tabStorage } from './lib/api';
import { AuthProvider, useAuth } from './lib/auth';
import { Login } from './Login';
import { ALL_NAV_ITEMS } from './nav';
import { OperatorProvider, RequireStaff, useOperatorMe } from './op';
import { RegistrationPage } from './pages/AccountPages';
import { ROUTES } from './routes';
import { Shell } from './Shell';
import { ErrorState, LoadingState, ToastProvider } from './ui/components';

export const operatorApi = new ApiClient({ storageKey: 'rb.operator', storage: tabStorage('rb.operator') });

/** Signed-in user → load their operator. No operator / not approved → registration status page. */
function OperatorGate() {
  const { data, error, loading, reload } = useOperatorMe();
  if (error) return <div className="content"><ErrorState error={error} onRetry={reload} /></div>;
  if (loading || !data) return <div className="content"><LoadingState /></div>;
  if (!data.me) return <RegistrationPage denied={data.denied ?? ''} onChanged={reload} />;
  return (
    <OperatorProvider value={{ operator: data.me.operator, staffRole: data.me.staffRole, reload }}>
      <Routes>
        <Route element={<Shell />}>
          {ALL_NAV_ITEMS.map((item) => {
            const Page = ROUTES[item.path];
            return <Route key={item.path} path={item.path} element={<RequireStaff roles={item.roles}>{Page ? <Page /> : null}</RequireStaff>} />;
          })}
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </OperatorProvider>
  );
}

function Gate() {
  const { user } = useAuth();
  if (!user) {
    return <Login title="Run your bus business with confidence." subtitle="Buses, seat layouts, routes, trips, prices, bookings, boarding and settlements – in one place." />;
  }
  return <OperatorGate />;
}

export function App() {
  return (
    <BrowserRouter>
      <ToastProvider>
        <AuthProvider api={operatorApi} sessionGuard>
          <Gate />
        </AuthProvider>
      </ToastProvider>
    </BrowserRouter>
  );
}
