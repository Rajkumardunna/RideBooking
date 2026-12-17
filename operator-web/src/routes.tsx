import React from 'react';
import { AccountPage } from './pages/AccountPages';
import { AnalyticsPage, SettlementsPage, StaffPage } from './pages/BusinessPages';
import { BusesPage, LayoutsPage, RoutesPage } from './pages/FleetPages';
import { BoardingPage, BookingsPage } from './pages/PassengerPages';
import { PricingPage } from './pages/PricingPage';
import { PartnerApiPage } from './pages/SeatSalesPages';
import { TripsPage } from './pages/TripsPage';

export const ROUTES: Record<string, React.ComponentType> = {
  '/': AccountPage,
  '/analytics': AnalyticsPage,
  '/buses': BusesPage,
  '/layouts': LayoutsPage,
  '/routes': RoutesPage,
  '/trips': TripsPage,
  '/pricing': PricingPage,
  '/bookings': BookingsPage,
  '/boarding': BoardingPage,
  '/settlements': SettlementsPage,
  '/staff': StaffPage,
  '/website-api': PartnerApiPage,
};
