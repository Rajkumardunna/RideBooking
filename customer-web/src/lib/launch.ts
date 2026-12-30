import type { AppConfig } from './auth';

/** A text in each language Admin filled in; English is always there unless Admin removed it. */
export type LaunchText = { en?: string; te?: string; hi?: string };
export interface LaunchCard { open: boolean; text?: LaunchText; offer?: LaunchText; spotsLeft?: LaunchText; price?: LaunchText; counts?: LaunchText; left?: number; image?: string }
/** Sign-up page words and the launch offer (Admin > Launch offer). Numbers are already filled in by the server. */
export interface LaunchConfig { title?: LaunchText; text?: LaunchText; driver?: LaunchCard; bus?: LaunchCard }

/** false only when Super Admin turned "Customer booking" off; an older server or no answer yet means on. */
export function customerBookingOn(config: AppConfig): boolean { return config.customerBooking !== false; }

/** The visitor's language: the account's, else a Telugu or Hindi browser, else English. */
export function launchLang(preferred?: string): keyof LaunchText {
  const list = preferred ? [preferred] : [...(navigator.languages ?? [])];
  const hit = list.map((l) => l.slice(0, 2).toLowerCase()).find((l) => l === 'te' || l === 'hi' || l === 'en');
  return (hit ?? 'en') as keyof LaunchText;
}

export function launchText(t: LaunchText | undefined, lang: keyof LaunchText): string { return t?.[lang] ?? t?.en ?? ''; }

// "Booking is off" is remembered in this browser, so the booking pages do not flash while the server answers.
const KEY = 'rb.web.launch';

export function rememberLaunch(c: AppConfig) {
  try {
    if (customerBookingOn(c)) localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, JSON.stringify({ customerBooking: false, launch: c.launch }));
  } catch { /* private mode: only the flash is not avoided */ }
}

export function rememberedLaunch(): AppConfig {
  try {
    const c = JSON.parse(localStorage.getItem(KEY) ?? '{}') as AppConfig;
    return c.customerBooking === false ? c : {};
  } catch { return {}; }
}
