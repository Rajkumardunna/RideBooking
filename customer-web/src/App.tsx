import { useMemo } from 'react';
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { ApiClient } from './lib/api';
import { AuthProvider, useAuth } from './lib/auth';
import { Layout } from './Layout';
import { CustomerOnly, StartPage } from './pages/LaunchPage';
import { BusResultsPage, BusTripPage } from './pages/BusPages';
import { CarpoolPage } from './pages/CarpoolPage';
import { LocalRidePage, LocalRideTrackPage } from './pages/LocalRidePages';
import { BusBookingPage, TripsPage } from './pages/TripsPages';
import { AccountPage, SupportPage, VerifyEmailPage } from './pages/AccountPages';
import { ForgotPage, LoginPage, RegisterPage } from './pages/AuthPages';
import { SafetyPage } from './pages/SafetyPages';
import { BookingTicketPage, NotificationsPage, SharedTripPage, TicketPage } from './pages/MorePages';
import { DownloadPage } from './pages/DownloadPage';
import { PromotePage, PromotePayPage } from './pages/PromotePages';
import { AboutPage, ContactPage, DeliveryPolicyPage, FaqPage, PrivacyPage, RefundPolicyPage, TermsPage } from './pages/InfoPages';
import { SplashIntro } from './ui/SplashIntro';
import { SiteContentProvider } from './lib/siteContent';
import { useFreshVersion } from './lib/freshVersion';

/** Pages that need a signed-in customer. Guests are sent to sign in and come back here afterwards. */
export function Protected({ children }: { children: JSX.Element }) {
  const { user } = useAuth();
  const loc = useLocation();
  if (!user) return <Navigate to={'/login?next=' + encodeURIComponent(loc.pathname + loc.search)} replace />;
  return children;
}

export function AppRoutes() {
  useFreshVersion();
  return (
    <SiteContentProvider>
      <Routes>
        <Route element={<Layout />}>
          <Route path="/" element={<StartPage />} />
          <Route path="/bus/search" element={<CustomerOnly><BusResultsPage /></CustomerOnly>} />
          <Route path="/bus/trip/:id" element={<CustomerOnly><BusTripPage /></CustomerOnly>} />
          <Route path="/carpool" element={<CustomerOnly><CarpoolPage /></CustomerOnly>} />
          <Route path="/ride" element={<CustomerOnly><LocalRidePage /></CustomerOnly>} />
          <Route path="/trips" element={<Protected><TripsPage /></Protected>} />
          <Route path="/trips/bus/:id" element={<Protected><BusBookingPage /></Protected>} />
          <Route path="/trips/local/:id" element={<Protected><LocalRideTrackPage /></Protected>} />
          <Route path="/account" element={<Protected><AccountPage /></Protected>} />
          <Route path="/support" element={<Protected><SupportPage /></Protected>} />
          <Route path="/safety" element={<Protected><SafetyPage /></Protected>} />
          <Route path="/notifications" element={<Protected><NotificationsPage /></Protected>} />
          <Route path="/share/:token" element={<SharedTripPage />} />
          <Route path="/t/:token" element={<TicketPage />} />
          <Route path="/b/:token" element={<BookingTicketPage />} />
          <Route path="/download" element={<DownloadPage />} />
          <Route path="/promote" element={<PromotePage />} />
          <Route path="/promote/pay/:id" element={<Protected><PromotePayPage /></Protected>} />
          <Route path="/about" element={<AboutPage />} />
          <Route path="/contact" element={<ContactPage />} />
          <Route path="/faq" element={<FaqPage />} />
          <Route path="/terms" element={<TermsPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/refund-policy" element={<RefundPolicyPage />} />
          <Route path="/delivery-policy" element={<DeliveryPolicyPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<CustomerOnly><RegisterPage /></CustomerOnly>} />
          <Route path="/forgot" element={<ForgotPage />} />
          <Route path="/verify-email" element={<VerifyEmailPage />} />
          <Route path="*" element={<div className="container state"><div className="state-title">Page not found</div><a href="/">Go home</a></div>} />
        </Route>
      </Routes>
    </SiteContentProvider>
  );
}

export function App() {
  const api = useMemo(() => new ApiClient({ storageKey: 'rb.web' }), []);
  return (
    <AuthProvider api={api}>
      <SplashIntro />
      <BrowserRouter>
        <AppRoutes />
      </BrowserRouter>
    </AuthProvider>
  );
}
