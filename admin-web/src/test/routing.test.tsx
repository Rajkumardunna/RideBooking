import { isLegacyPortalPath } from '../App';
import { PORTAL_TITLE, ROLE_NAMES } from '../Login';
import { ALL_NAV_ITEMS, LEGACY_PORTAL_PATHS } from '../nav';
import { ROUTES } from '../routes';

describe('one Main Admin Portal', () => {
  it('old per-role addresses still get an entry page and lead to the one sign-in at /', () => {
    expect(LEGACY_PORTAL_PATHS).toEqual(['/super-admin', '/city-admin', '/support-admin']);
    for (const p of LEGACY_PORTAL_PATHS) {
      expect(isLegacyPortalPath(p)).toBe(true);
      expect(isLegacyPortalPath(p + '/')).toBe(true);
    }
    expect(isLegacyPortalPath('/')).toBe(false);
    expect(isLegacyPortalPath('/admin-users')).toBe(false);
  });
  it('every menu item has a page (no "not found" menu links)', () => {
    for (const item of ALL_NAV_ITEMS) expect(ROUTES[item.path], item.path).toBeTruthy();
  });
  it('Admin User Management is a Super Admin menu item', () => {
    expect(ALL_NAV_ITEMS.find((i) => i.path === '/admin-users')?.roles).toEqual(['SUPER_ADMIN']);
  });
  it('no menu label, portal title or role name shows an environment name', () => {
    const texts = [...ALL_NAV_ITEMS.map((i) => i.label), PORTAL_TITLE, ...Object.values(ROLE_NAMES)];
    for (const t of texts) expect(t).not.toMatch(/\b(DEV|TEST|TESTING|Testing)\b/);
  });
});
