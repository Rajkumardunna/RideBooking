/**
 * Words on the website's start intro (same as the Android app's splash, English only, chosen 17-Dec-2026).
 * Greeting by the visitor's local time of day; a journey blessing that changes on every visit, with no repeat
 * until all have been shown.
 */
export type DayPart = 'morning' | 'afternoon' | 'evening' | 'night';

/** Morning 5–11, afternoon 11–16, evening 16–20, night 20–5. */
export function dayPartOf(d: Date): DayPart {
  const h = d.getHours();
  if (h >= 5 && h < 11) return 'morning';
  if (h >= 11 && h < 16) return 'afternoon';
  if (h >= 16 && h < 20) return 'evening';
  return 'night';
}

/** The line under the headline, the same at every time of day (owner's choice, 18-Dec-2026). */
export const DEFAULT_LINE = 'Every journey has a purpose.';

/** Built-in headline and line; Super Admin words (app-config splash.text) win, see splashWordsFrom. */
export const GREETINGS: Record<DayPart, [string, string]> = {
  morning: ['Good morning!', DEFAULT_LINE],
  afternoon: ['Good afternoon!', DEFAULT_LINE],
  evening: ['Good evening!', DEFAULT_LINE],
  night: ['Travelling tonight?', DEFAULT_LINE],
};

/** Super Admin splash words from app-config (Admin > System Configuration > SPLASH). */
export interface SplashText {
  morning?: { greeting?: string; line?: string };
  afternoon?: { greeting?: string; line?: string };
  evening?: { greeting?: string; line?: string };
  night?: { greeting?: string; line?: string };
  blessings?: string[];
}

const clean = (v: unknown) => (typeof v === 'string' && v.trim() ? v.trim() : null);

/** Headline, line and blessing for this visit: Super Admin words first, then the built-in ones. */
export function splashWordsFrom(text: SplashText | null | undefined, part: DayPart, visit: number): [string, string, string] {
  const p = text?.[part];
  const list = (text?.blessings ?? []).map(clean).filter((b): b is string => !!b);
  return [
    clean(p?.greeting) ?? GREETINGS[part][0],
    clean(p?.line) ?? GREETINGS[part][1],
    list.length ? list[Math.max(0, Math.floor(visit)) % list.length] : blessingFor(visit),
  ];
}

/** The app's English journey quotes (mobile-app/lib/core/journey_quotes.dart), same order. */
export const BLESSINGS: string[] = [
  "Every journey begins with trust.",
  "Every journey is a new blessing.",
  "May grace guide every road you travel.",
  "Travel safely, arrive happily.",
  "Every destination begins with a journey.",
  "Trust the journey and cherish every moment.",
  "May every road lead you safely home.",
  "The best journeys are shared with care.",
  "Go gently. Someone is waiting for you.",
  "Every mile brings you closer to the people you love.",
  "Safe roads, kind hearts, happy arrivals.",
  "A good journey starts with a calm heart.",
  "Travel light, travel safe, travel happy.",
  "Every ride is a story waiting to be told.",
  "May your path be smooth and your return joyful.",
  "Arrive with a smile. The road remembers kindness.",
  "Wherever you go, go with peace.",
  "Small journeys, big blessings.",
  "Home is where every good journey ends.",
  "Patience on the road is the shortest way home.",
  "May God's blessings travel with you.",
  "Begin with hope, travel with care, arrive with joy.",
  "Every sunrise is an invitation to a new journey.",
  "Kind fellow travellers make every road lighter.",
  "The road may be long, but you are never alone.",
  "Let every journey bring you peace.",
  "Journeys end, memories travel on.",
  "Today's road leads to tomorrow's smiles."
];

/** Seeded shuffle (small LCG) so every round has its own order. */
function roundOrder(round: number): number[] {
  const order = BLESSINGS.map((_, i) => i);
  let seed = (round * 7919 + 17) >>> 0;
  const next = () => ((seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296);
  for (let i = order.length - 1; i > 0; i--) {
    const j = Math.floor(next() * (i + 1));
    [order[i], order[j]] = [order[j], order[i]];
  }
  return order;
}

/** Blessing for visit number [visit] (0, 1, 2, ...): each once per round, never the same twice in a row. */
export function blessingFor(visit: number): string {
  const n = Math.max(0, Math.floor(visit));
  const round = Math.floor(n / BLESSINGS.length);
  let order = roundOrder(round);
  if (round > 0 && order[0] === roundOrder(round - 1)[BLESSINGS.length - 1]) order = [...order.slice(1), order[0]];
  return BLESSINGS[order[n % BLESSINGS.length]];
}
