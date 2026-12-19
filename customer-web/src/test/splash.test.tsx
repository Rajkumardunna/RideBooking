import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { blessingFor, BLESSINGS, dayPartOf, GREETINGS, splashWordsFrom } from '../lib/splashWords';
import { ORDER, orderFor, ROUTE_DELAY_S, ROUTE_LOOP_S, routeProgress, shouldShowSplash, SLOTS, SLOTS8, slotsFor, SplashIntro, SPLASH_MS } from '../ui/SplashIntro';
import { rememberSplashStateAt, ROUTE_START, routePlacesFor, STATE_PLACES, stateNear } from '../lib/routePlaces';

describe('start intro words', () => {
  it('time of day: morning 5-11, afternoon 11-16, evening 16-20, night 20-5', () => {
    const at = (h: number) => dayPartOf(new Date(2026, 11, 17, h, 10));
    expect([at(4), at(5), at(10), at(11), at(15), at(16), at(19), at(20)]).toEqual(
      ['night', 'morning', 'morning', 'afternoon', 'afternoon', 'evening', 'evening', 'night']);
    expect(GREETINGS.morning[0]).toBe('Good morning!');
  });

  it('a new blessing every visit, all shown before any repeats, never twice in a row', () => {
    expect(BLESSINGS).toHaveLength(28);
    expect(new Set(BLESSINGS.map((_, i) => blessingFor(i))).size).toBe(28);
    for (let i = 1; i < 28 * 4; i++) expect(blessingFor(i)).not.toBe(blessingFor(i - 1));
  });

  it('line under the headline is "Every journey has a purpose."; Super Admin words win', () => {
    for (const g of Object.values(GREETINGS)) expect(g[1]).toBe('Every journey has a purpose.');
    expect(splashWordsFrom(null, 'morning', 0)).toEqual(['Good morning!', 'Every journey has a purpose.', blessingFor(0)]);
    const admin = { night: { greeting: 'Good night!', line: ' ' }, blessings: ['Travel safe', ' ', 'God bless'] };
    expect(splashWordsFrom(admin, 'night', 3)).toEqual(['Good night!', 'Every journey has a purpose.', 'God bless']);
    expect(splashWordsFrom(admin, 'morning', 0)[0]).toBe('Good morning!');
  });

  it('English only and no environment words', () => {
    for (const w of [...BLESSINGS, ...Object.values(GREETINGS).flat()]) {
      expect(w).toMatch(/^[\x20-\x7E]+$/);
      expect(w).not.toMatch(/\b(DEV|TEST|TESTING|Testing|Test|Sandbox)\b/);
    }
  });
});

describe('route timing', () => {
  it('the whole loop takes 3 s and ends before the intro closes', () => {
    expect(routeProgress(0)).toBe(0);
    expect(routeProgress(ROUTE_DELAY_S + 1.5)).toBeCloseTo(0.5);
    expect(routeProgress(ROUTE_DELAY_S + ROUTE_LOOP_S - 1e-6)).toBeCloseTo(1, 5);
    expect((ROUTE_DELAY_S + ROUTE_LOOP_S) * 1000).toBeLessThan(SPLASH_MS);
  });
});

describe('route of stars places', () => {
  afterEach(() => { localStorage.clear(); sessionStorage.clear(); });

  it('always starts and ends at Pothavaram, the top stop, in every state', () => {
    expect(ROUTE_START).toBe('Pothavaram');
    expect(ORDER[0]).toBe(0);
    expect(ORDER[ORDER.length - 1]).toBe(0);
    for (const sl of [SLOTS, SLOTS8]) for (const s of sl.slice(1)) expect(s[1]).toBeGreaterThan(sl[0][1]);
    expect(orderFor(8)).toEqual([0, 1, 2, 3, 4, 5, 6, 7, 0]);
    for (const st of [null, 'Gujarat', 'Telangana', 'Andhra Pradesh', 'Nowhere']) {
      const p = routePlacesFor(st);
      expect(p[0]).toBe('Pothavaram');
      expect(p).toHaveLength(slotsFor(p.length).length);
      expect(p.length).toBe(st === null || st === 'Nowhere' ? 8 : 6);
    }
  });

  it("places follow the visitor's state; unknown state shows Vizag first after Pothavaram", () => {
    expect(routePlacesFor('Gujarat')).toEqual(['Pothavaram', 'Ahmedabad', 'Surat', 'Vadodara', 'Rajkot', 'Bhavnagar']);
    expect(routePlacesFor('telangana')[1]).toBe('Hyderabad');
    expect(routePlacesFor(null)).toEqual(['Pothavaram', 'Vizag', 'Hyderabad', 'Delhi', 'Mumbai', 'Bengaluru', 'Kolkata', 'Chennai']);
    expect(stateNear(23.03, 72.58)).toBe('Gujarat');
    expect(stateNear(17.44, 78.38)).toBe('Telangana');
    expect(stateNear(17.72, 83.3)).toBe('Andhra Pradesh');
    expect(stateNear(13.05, 80.25)).toBe('Tamil Nadu');
    expect(stateNear(40.7, -74)).toBeNull();
    for (const [s, five] of STATE_PLACES) expect(five, s).toHaveLength(5);
  });

  it('the intro uses the saved state', () => {
    rememberSplashStateAt(23.03, 72.58);
    render(<SplashIntro path="/" force />);
    expect(document.querySelector('canvas.splash-sky')!.getAttribute('data-places')).toBe('Pothavaram|Ahmedabad|Surat|Vadodara|Rajkot|Bhavnagar');
  });
});

describe('start intro', () => {
  afterEach(() => { sessionStorage.clear(); localStorage.clear(); vi.useRealTimers(); });

  it('not on ticket, booking, shared-trip or email links; once per tab session', () => {
    expect(shouldShowSplash('/t/abc', sessionStorage)).toBe(false);
    expect(shouldShowSplash('/b/abc', sessionStorage)).toBe(false);
    expect(shouldShowSplash('/share/abc', sessionStorage)).toBe(false);
    expect(shouldShowSplash('/verify-email', sessionStorage)).toBe(false);
    expect(shouldShowSplash('/', sessionStorage)).toBe(true);
    expect(shouldShowSplash('/bus/search', sessionStorage)).toBe(true);
    sessionStorage.setItem('rb.splash.seen', '1');
    expect(shouldShowSplash('/', sessionStorage)).toBe(false);
  });

  it('shows the greeting and blessing, then goes away by itself', () => {
    vi.useFakeTimers();
    render(<SplashIntro path="/" now={new Date(2026, 11, 17, 21)} />);
    expect(screen.getByText('Travelling tonight?')).toBeInTheDocument();
    expect(screen.getByText(blessingFor(0))).toBeInTheDocument();
    expect(sessionStorage.getItem('rb.splash.seen')).toBe('1');
    expect(localStorage.getItem('rb.splash.visits')).toBe('1');
    act(() => { vi.advanceTimersByTime(SPLASH_MS + 10); });
    act(() => { vi.advanceTimersByTime(500); });
    expect(screen.queryByTestId('splash')).toBeNull();
  });

  it('Skip ends it at once', () => {
    vi.useFakeTimers();
    render(<SplashIntro path="/" />);
    fireEvent.click(screen.getByRole('button', { name: 'Skip' }));
    act(() => { vi.advanceTimersByTime(500); });
    expect(screen.queryByTestId('splash')).toBeNull();
  });

  it('a shared ticket link opens with no intro', () => {
    render(<SplashIntro path="/t/xyz" />);
    expect(screen.queryByTestId('splash')).toBeNull();
  });
});
