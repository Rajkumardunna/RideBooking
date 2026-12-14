import { PORTALS, portalForPath } from '../Login';
import { ALL_NAV_ITEMS, PORTAL_PATHS } from '../nav';
import { ROUTES } from '../routes';

describe('admin portal addresses', () => {
  it('the build writes an entry page for every role portal', () => {
    expect(PORTALS.map((p) => p.path)).toEqual(PORTAL_PATHS);
    expect(PORTAL_PATHS).toEqual(['/super-admin', '/city-admin', '/support-admin']);
  });
  it('each portal address opens the sign-in for its own role, with or without a trailing slash', () => {
    expect(portalForPath('/super-admin')?.role).toBe('SUPER_ADMIN');
    expect(portalForPath('/super-admin/')?.role).toBe('SUPER_ADMIN');
    expect(portalForPath('/city-admin')?.role).toBe('CITY_ADMIN');
    expect(portalForPath('/support-admin/')?.role).toBe('SUPPORT_ADMIN');
    expect(portalForPath('/drivers')).toBeUndefined();
  });
  it('every menu item has a page (no "not found" menu links)', () => {
    for (const item of ALL_NAV_ITEMS) expect(ROUTES[item.path], item.path).toBeTruthy();
  });
  it('no menu label or portal title shows an environment name', () => {
    const texts = [...ALL_NAV_ITEMS.map((i) => i.label), ...PORTALS.flatMap((p) => [p.title, p.subtitle, p.name])];
    for (const t of texts) expect(t).not.toMatch(/\b(DEV|TEST|TESTING|Testing)\b/);
  });
});
