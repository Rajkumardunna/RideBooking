import { describe, expect, it } from 'vitest';
import { toLocalInput, toValues } from '../ui/resource';

describe('edit form date-times (offer validFrom / validTo)', () => {
  it('shows a UTC instant from the API in local time, so saving it again keeps the same moment', () => {
    for (const iso of ['2026-12-20T04:30:00Z', '2027-01-01T18:45:00Z', '2026-12-17T00:00:00.000Z']) {
      const shown = toLocalInput(iso);
      expect(shown).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
      // The form sends new Date(value).toISOString(): it must be the original instant, not 5h30m earlier.
      expect(new Date(shown).toISOString()).toBe(new Date(iso).toISOString());
    }
  });

  it('gives India time for an India browser', () => {
    if (new Date('2026-12-20T04:30:00Z').getTimezoneOffset() !== -330) return; // run with TZ=Asia/Kolkata
    expect(toLocalInput('2026-12-20T04:30:00Z')).toBe('2026-12-20T10:00');
    expect(toLocalInput('2026-12-20T04:30:00+00:00')).toBe('2026-12-20T10:00');
  });

  it('keeps a value that has no time zone as it is', () => {
    expect(toLocalInput('2026-12-20T10:00:00')).toBe('2026-12-20T10:00');
  });

  it('is used by toValues for datetime fields', () => {
    const v = toValues({ validFrom: '2026-12-20T04:30:00Z', code: 'FIRST10' },
      [{ name: 'validFrom', label: 'From', type: 'datetime' }, { name: 'code', label: 'Code' }]);
    expect(new Date(v.validFrom as string).toISOString()).toBe('2026-12-20T04:30:00.000Z');
    expect(v.code).toBe('FIRST10');
  });
});
