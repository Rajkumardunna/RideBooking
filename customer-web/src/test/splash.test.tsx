import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { blessingFor, BLESSINGS, dayPartOf, GREETINGS } from '../lib/splashWords';
import { shouldShowSplash, SplashIntro, SPLASH_MS } from '../ui/SplashIntro';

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

  it('English only and no environment words', () => {
    for (const w of [...BLESSINGS, ...Object.values(GREETINGS).flat()]) {
      expect(w).toMatch(/^[\x20-\x7E]+$/);
      expect(w).not.toMatch(/\b(DEV|TEST|TESTING|Testing|Test|Sandbox)\b/);
    }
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
