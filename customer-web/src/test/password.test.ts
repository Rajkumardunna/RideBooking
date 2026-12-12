import { STRONG_PASSWORD } from '../pages/AuthPages';

describe('new password rule (same as the server)', () => {
  it('needs a letter and a number', () => {
    expect(STRONG_PASSWORD.test('Travel2026')).toBe(true);
    expect(STRONG_PASSWORD.test('onlyletters')).toBe(false);
    expect(STRONG_PASSWORD.test('12345678')).toBe(false);
  });
});
