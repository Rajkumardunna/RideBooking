import React from 'react';
import { InsurancePage, OffersPage, OperatorsPage } from './pages/BusPages';
import { BannersPage } from './pages/BannersPage';
import { AdPlansPage, AdRequestsPage } from './pages/AdsPages';
import { DashboardPage } from './pages/DashboardPage';
import { BonusesPage, DriversPage, SubscriptionsPage, VehiclesPage } from './pages/DriverPages';
import { CitiesPage, ServiceAreasPage } from './pages/GeoPages';
import { NotificationsPage } from './pages/NotificationsPage';
import { ReportsPage, RoutesPage, SettlementsPage } from './pages/OpsPages';
import { PaymentsPage } from './pages/PaymentPages';
import { BookingsPage, PricingPage } from './pages/RidePages';
import { ChatbotPage, LanguagesPage, SosPage, SupportPage } from './pages/SupportPages';
import { AuditPage, SettingsPage } from './pages/SystemPages';
import { LaunchPage } from './pages/LaunchPage';
import { RingtonePage } from './pages/RingtonePage';
import { SiteContentPage } from './pages/SiteContentPage';
import { AdminUsersPage } from './pages/AdminUsersPage';
import { AuthPolicyPage, DevCodesPage } from './pages/AuthPages';
import { CustomersPage, RolesPage } from './pages/UsersPages';

/** Page component per menu path (all 25 sections are connected to real server APIs). */
export const ROUTES: Record<string, React.ComponentType> = {
  '/': DashboardPage,
  '/reports': ReportsPage,
  '/admin-users': AdminUsersPage,
  '/customers': () => <CustomersPage />,
  '/drivers': DriversPage,
  '/vehicles': VehiclesPage,
  '/operators': OperatorsPage,
  '/cities': CitiesPage,
  '/service-areas': ServiceAreasPage,
  '/routes': RoutesPage,
  '/pricing': PricingPage,
  '/bookings': BookingsPage,
  '/driver-ringtone': RingtonePage,
  '/sos': SosPage,
  '/support': SupportPage,
  '/chatbot': ChatbotPage,
  '/payments': PaymentsPage,
  '/settlements': SettlementsPage,
  '/subscriptions': SubscriptionsPage,
  '/bonuses': BonusesPage,
  '/launch-offer': LaunchPage,
  '/offers': OffersPage,
  '/banners': BannersPage,
  '/ad-requests': AdRequestsPage,
  '/ad-plans': AdPlansPage,
  '/insurance': InsurancePage,
  '/languages': LanguagesPage,
  '/notifications': NotificationsPage,
  '/roles': RolesPage,
  '/audit': AuditPage,
  '/settings': SettingsPage,
  '/site-content': SiteContentPage,
  '/auth-policy': AuthPolicyPage,
  '/verification-codes': DevCodesPage,
};
