// The 25 Admin sections (spec §15). "roles" = who sees the menu item. The backend enforces again.
export const SUPER = 'SUPER_ADMIN';
export const CITY = 'CITY_ADMIN';
export const SUPPORT = 'SUPPORT_ADMIN';
export const ALL_ADMINS = [SUPER, CITY, SUPPORT];
/**
 * Old per-role addresses from before the one Main Admin Portal. They only send people to the common sign-in at /
 * (old bookmarks keep working). The build writes an entry page for each, for static hosts.
 */
export const LEGACY_PORTAL_PATHS = ['/super-admin', '/city-admin', '/support-admin'];

export interface NavItem { path: string; label: string; icon: string; roles: string[] }
export interface NavGroup { title: string; items: NavItem[] }

export const NAV: NavGroup[] = [
  { title: 'Overview', items: [
    { path: '/', label: 'Dashboard', icon: 'dashboard', roles: ALL_ADMINS },
    { path: '/reports', label: 'Reports', icon: 'chart', roles: [SUPER, CITY] },
  ] },
  { title: 'People', items: [
    { path: '/admin-users', label: 'Admin Users', icon: 'key', roles: [SUPER] },
    { path: '/customers', label: 'Customers', icon: 'users', roles: ALL_ADMINS },
    { path: '/drivers', label: 'Drivers', icon: 'driver', roles: ALL_ADMINS },
    { path: '/vehicles', label: 'Vehicles', icon: 'car', roles: ALL_ADMINS },
    { path: '/operators', label: 'Bus Operators', icon: 'building', roles: [SUPER, CITY, SUPPORT] },
  ] },
  { title: 'Network', items: [
    { path: '/cities', label: 'Cities', icon: 'pin', roles: [SUPER, CITY] },
    { path: '/service-areas', label: 'Service Areas', icon: 'target', roles: [SUPER, CITY] },
    { path: '/routes', label: 'Routes', icon: 'route', roles: [SUPER, CITY] },
    { path: '/pricing', label: 'Pricing', icon: 'rupee', roles: [SUPER, CITY] },
  ] },
  { title: 'Operations', items: [
    { path: '/bookings', label: 'Bookings & Rides', icon: 'ticket', roles: ALL_ADMINS },
    { path: '/driver-ringtone', label: 'Driver ringtone', icon: 'bell', roles: [SUPER] },
    { path: '/sos', label: 'SOS & Safety', icon: 'alert', roles: [SUPER, SUPPORT] },
    { path: '/support', label: 'Support Tickets', icon: 'mail', roles: [SUPER, SUPPORT] },
    { path: '/chatbot', label: 'Chatbot', icon: 'chat', roles: [SUPER, SUPPORT] },
  ] },
  { title: 'Money', items: [
    { path: '/payments', label: 'Payments & Refunds', icon: 'card', roles: [SUPER, SUPPORT] },
    { path: '/settlements', label: 'Settlements', icon: 'swap', roles: [SUPER, CITY] },
    { path: '/subscriptions', label: 'Subscriptions', icon: 'repeat', roles: [SUPER, CITY] },
    { path: '/bonuses', label: 'Bonuses', icon: 'star', roles: [SUPER, CITY] },
    { path: '/launch-offer', label: 'Launch offer', icon: 'star', roles: [SUPER] },
    { path: '/offers', label: 'Offers', icon: 'percent', roles: [SUPER] },
    { path: '/banners', label: 'Banner Ads', icon: 'image', roles: [SUPER] },
    { path: '/ad-requests', label: 'Ad requests', icon: 'image', roles: [SUPER] },
    { path: '/ad-plans', label: 'Ad plans', icon: 'rupee', roles: [SUPER] },
    { path: '/insurance', label: 'Insurance', icon: 'shield', roles: [SUPER] },
  ] },
  { title: 'Platform', items: [
    { path: '/languages', label: 'Languages', icon: 'language', roles: [SUPER, CITY] },
    { path: '/notifications', label: 'Notifications', icon: 'bell', roles: [SUPER, SUPPORT] },
    { path: '/roles', label: 'Roles & Permissions', icon: 'key', roles: [SUPER] },
    { path: '/audit', label: 'Audit Logs', icon: 'list', roles: [SUPER, SUPPORT] },
    { path: '/settings', label: 'System Configuration', icon: 'settings', roles: [SUPER] },
    { path: '/site-content', label: 'Website content', icon: 'layout', roles: [SUPER] },
    { path: '/auth-policy', label: 'Sign-in & OTP', icon: 'key', roles: [SUPER] },
    { path: '/verification-codes', label: 'Verification Codes', icon: 'shield', roles: [SUPER, SUPPORT] },
  ] },
];

export const ALL_NAV_ITEMS = NAV.flatMap((g) => g.items);

export function visibleNav(roles: string[]): NavGroup[] {
  return NAV.map((g) => ({ ...g, items: g.items.filter((i) => i.roles.some((r) => roles.includes(r))) }))
    .filter((g) => g.items.length > 0);
}
