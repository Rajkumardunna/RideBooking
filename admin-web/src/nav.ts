// The 25 Admin sections (spec §15). "roles" = who sees the menu item. The backend enforces again.
export const SUPER = 'SUPER_ADMIN';
export const CITY = 'CITY_ADMIN';
export const SUPPORT = 'SUPPORT_ADMIN';
export const ALL_ADMINS = [SUPER, CITY, SUPPORT];

export interface NavItem { path: string; label: string; icon: string; roles: string[] }
export interface NavGroup { title: string; items: NavItem[] }

export const NAV: NavGroup[] = [
  { title: 'Overview', items: [
    { path: '/', label: 'Dashboard', icon: '◧', roles: ALL_ADMINS },
    { path: '/reports', label: 'Reports', icon: '▤', roles: [SUPER, CITY] },
  ] },
  { title: 'People', items: [
    { path: '/customers', label: 'Customers', icon: '☺', roles: ALL_ADMINS },
    { path: '/drivers', label: 'Drivers', icon: '⛟', roles: ALL_ADMINS },
    { path: '/vehicles', label: 'Vehicles', icon: '⛍', roles: ALL_ADMINS },
    { path: '/operators', label: 'Bus Operators', icon: '⛿', roles: [SUPER, SUPPORT] },
  ] },
  { title: 'Network', items: [
    { path: '/cities', label: 'Cities', icon: '⌂', roles: [SUPER, CITY] },
    { path: '/service-areas', label: 'Service Areas', icon: '◎', roles: [SUPER, CITY] },
    { path: '/routes', label: 'Routes', icon: '↝', roles: [SUPER, CITY, SUPPORT] },
    { path: '/pricing', label: 'Pricing', icon: '₹', roles: [SUPER, CITY] },
  ] },
  { title: 'Operations', items: [
    { path: '/bookings', label: 'Bookings & Rides', icon: '▦', roles: ALL_ADMINS },
    { path: '/sos', label: 'SOS & Safety', icon: '⚠', roles: [SUPER, SUPPORT] },
    { path: '/support', label: 'Support Tickets', icon: '✉', roles: [SUPER, SUPPORT] },
    { path: '/chatbot', label: 'Chatbot', icon: '☏', roles: [SUPER, SUPPORT] },
  ] },
  { title: 'Money', items: [
    { path: '/payments', label: 'Payments & Refunds', icon: '◈', roles: [SUPER, SUPPORT] },
    { path: '/settlements', label: 'Settlements', icon: '⇄', roles: [SUPER, CITY] },
    { path: '/subscriptions', label: 'Subscriptions', icon: '♺', roles: [SUPER, CITY] },
    { path: '/bonuses', label: 'Bonuses', icon: '★', roles: [SUPER, CITY] },
    { path: '/offers', label: 'Offers', icon: '%', roles: [SUPER] },
    { path: '/insurance', label: 'Insurance', icon: '⛨', roles: [SUPER] },
  ] },
  { title: 'Platform', items: [
    { path: '/languages', label: 'Languages', icon: 'अ', roles: [SUPER, CITY] },
    { path: '/notifications', label: 'Notifications', icon: '✆', roles: [SUPER, SUPPORT] },
    { path: '/roles', label: 'Roles & Permissions', icon: '⚿', roles: [SUPER] },
    { path: '/audit', label: 'Audit Logs', icon: '☰', roles: [SUPER, SUPPORT] },
    { path: '/settings', label: 'System Configuration', icon: '⚙', roles: [SUPER, CITY, SUPPORT] },
  ] },
];

export const ALL_NAV_ITEMS = NAV.flatMap((g) => g.items);

export function visibleNav(roles: string[]): NavGroup[] {
  return NAV.map((g) => ({ ...g, items: g.items.filter((i) => i.roles.some((r) => roles.includes(r))) }))
    .filter((g) => g.items.length > 0);
}
