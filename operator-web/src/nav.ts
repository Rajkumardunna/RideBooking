// Operator menu. "roles" = operator staff roles (from GET /api/operator/me → staffRole).
// The server checks the same roles again (OperatorAccess ANY / MANAGE / BOOKINGS / BOARDING / OWNER).
export const OWNER = 'OWNER';
export const MANAGER = 'MANAGER';
export const BOOKING_STAFF = 'BOOKING_STAFF';
export const BOARDING_STAFF = 'BOARDING_STAFF';
export const ANY = [OWNER, MANAGER, BOOKING_STAFF, BOARDING_STAFF];
export const MANAGE = [OWNER, MANAGER];
export const BOOKINGS = [OWNER, MANAGER, BOOKING_STAFF];
export const BOARDING = [OWNER, MANAGER, BOARDING_STAFF];

export interface NavItem { path: string; label: string; icon: string; roles: string[] }
export interface NavGroup { title: string; items: NavItem[] }

export const NAV: NavGroup[] = [
  { title: 'Overview', items: [
    { path: '/', label: 'Account & Status', icon: 'dashboard', roles: ANY },
    { path: '/analytics', label: 'Analytics & Reports', icon: 'chart', roles: MANAGE },
  ] },
  { title: 'Fleet', items: [
    { path: '/buses', label: 'Buses', icon: 'bus', roles: ANY },
    { path: '/layouts', label: 'Seat Layouts', icon: 'layout', roles: ANY },
    { path: '/routes', label: 'Routes & Stops', icon: 'route', roles: ANY },
  ] },
  { title: 'Trips', items: [
    { path: '/trips', label: 'Trips & Schedules', icon: 'clock', roles: ANY },
    { path: '/pricing', label: 'Prices & Cancellation', icon: 'rupee', roles: ANY },
  ] },
  { title: 'Passengers', items: [
    { path: '/bookings', label: 'Bookings', icon: 'ticket', roles: BOOKINGS },
    { path: '/boarding', label: 'Boarding Scan', icon: 'scan', roles: BOARDING },
  ] },
  { title: 'Business', items: [
    { path: '/settlements', label: 'Settlements', icon: 'swap', roles: MANAGE },
    { path: '/staff', label: 'Staff', icon: 'users', roles: MANAGE },
    { path: '/website-api', label: 'Website & API', icon: 'key', roles: [OWNER] },
  ] },
];

export const ALL_NAV_ITEMS = NAV.flatMap((g) => g.items);

export function visibleNav(staffRole: string | undefined): NavGroup[] {
  return NAV.map((g) => ({ ...g, items: g.items.filter((i) => !!staffRole && i.roles.includes(staffRole)) }))
    .filter((g) => g.items.length > 0);
}
