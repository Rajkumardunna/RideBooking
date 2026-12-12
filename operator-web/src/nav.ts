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
    { path: '/', label: 'Account & Status', icon: '◧', roles: ANY },
    { path: '/analytics', label: 'Analytics & Reports', icon: '▤', roles: MANAGE },
  ] },
  { title: 'Fleet', items: [
    { path: '/buses', label: 'Buses', icon: '⛍', roles: ANY },
    { path: '/layouts', label: 'Seat Layouts', icon: '▦', roles: ANY },
    { path: '/routes', label: 'Routes & Stops', icon: '↝', roles: ANY },
  ] },
  { title: 'Trips', items: [
    { path: '/trips', label: 'Trips & Schedules', icon: '⏱', roles: ANY },
    { path: '/pricing', label: 'Prices & Cancellation', icon: '₹', roles: ANY },
  ] },
  { title: 'Passengers', items: [
    { path: '/bookings', label: 'Bookings', icon: '☰', roles: BOOKINGS },
    { path: '/boarding', label: 'Boarding Scan', icon: '⌗', roles: BOARDING },
  ] },
  { title: 'Business', items: [
    { path: '/settlements', label: 'Settlements', icon: '⇄', roles: MANAGE },
    { path: '/staff', label: 'Staff', icon: '☺', roles: MANAGE },
  ] },
];

export const ALL_NAV_ITEMS = NAV.flatMap((g) => g.items);

export function visibleNav(staffRole: string | undefined): NavGroup[] {
  return NAV.map((g) => ({ ...g, items: g.items.filter((i) => !!staffRole && i.roles.includes(staffRole)) }))
    .filter((g) => g.items.length > 0);
}
