import { useEffect, useRef, useState } from 'react';
import { blessingFor, dayPartOf, GREETINGS, type DayPart } from '../lib/splashWords';

/**
 * "Route of stars" start intro for the customer website (same picture and words as the Android app's splash):
 * a starry sky coloured by the visitor's time of day and a glowing route travelling between cities.
 * - Once per browser tab session, about 2.8 s, then it fades away. A click, Enter, Escape or "Skip" ends it at once.
 * - Not shown on ticket, booking-ticket, shared-trip and email-check links (people open those to check something fast).
 * - Reduced motion: a still picture for a shorter time.
 */
const SKY: Record<DayPart, [string, string, string]> = {
  morning: ['#20164a', '#4a3a8a', '#c77d9a'],
  afternoon: ['#06283d', '#0d5163', '#1a7a7a'],
  evening: ['#1c0b2b', '#4a1544', '#8a2f4a'],
  night: ['#020410', '#071028', '#0d1a3d'],
};
const CITIES: [string, number, number][] = [
  ['Hyderabad', 0.3, 0.25], ['Warangal', 0.56, 0], ['Vijayawada', 0.7, 0.55],
  ['Vizag', 0.85, 0.18], ['Tirupati', 0.6, 1], ['Kurnool', 0.32, 0.85],
];
const ORDER = [0, 1, 3, 2, 4, 5, 0];
const SKIP_PATHS = /^\/(t|b|share|verify-email)(\/|$)/;
const SEEN_KEY = 'rb.splash.seen';
const COUNT_KEY = 'rb.splash.visits';
export const SPLASH_MS = 2800;

/** Should the intro show for this page load? */
export function shouldShowSplash(path: string, storage: Pick<Storage, 'getItem'> | null): boolean {
  if (SKIP_PATHS.test(path)) return false;
  try {
    return storage?.getItem(SEEN_KEY) !== '1';
  } catch {
    return true;
  }
}

function nextVisit(): number {
  try {
    const n = Number(localStorage.getItem(COUNT_KEY) || 0) || 0;
    localStorage.setItem(COUNT_KEY, String(n + 1));
    return n;
  } catch {
    return Math.floor(Math.random() * 1000);
  }
}

function draw(cx: CanvasRenderingContext2D, W: number, H: number, t: number, part: DayPart, stars: number[][]) {
  const sky = SKY[part];
  const g = cx.createLinearGradient(0, 0, 0, H);
  g.addColorStop(0, sky[0]); g.addColorStop(0.55, sky[1]); g.addColorStop(1, sky[2]);
  cx.fillStyle = g; cx.fillRect(0, 0, W, H);
  const sa = part === 'afternoon' ? 0.45 : 0.9;
  for (const [x, y, r, p, s] of stars) {
    cx.fillStyle = `rgba(255,255,255,${sa * (0.3 + 0.7 * (0.5 + 0.5 * Math.sin(t * s + p)))})`;
    cx.beginPath(); cx.arc(x * W, y * H, r, 0, 7); cx.fill();
  }
  const glow = (x: number, y: number, r: number, col: string, a: number) => {
    const rg = cx.createRadialGradient(x, y, 0, x, y, r);
    rg.addColorStop(0, `rgba(${col},${a})`); rg.addColorStop(1, `rgba(${col},0)`);
    cx.fillStyle = rg; cx.fillRect(x - r, y - r, r * 2, r * 2);
  };
  // Map box: wide screens keep it centred and not too wide.
  const mw = Math.min(W, 560), mx = (W - mw) / 2, top = H * 0.58, mh = H * 0.25;
  const pt = (i: number): [number, number] => [mx + mw * CITIES[i][1], top + mh * CITIES[i][2]];
  const at = (s: number): [number, number] => {
    const n = ORDER.length - 1, f = Math.min(1, Math.max(0, s)) * n, i = Math.min(n - 1, Math.floor(f)), k = f - i;
    const a = pt(ORDER[i]), b = pt(ORDER[i + 1]), m = [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - H * 0.05], u = 1 - k;
    return [u * u * a[0] + 2 * u * k * m[0] + k * k * b[0], u * u * a[1] + 2 * u * k * m[1] + k * k * b[1]];
  };
  cx.fillStyle = 'rgba(255,255,255,.07)';
  for (let y = top - H * 0.04; y < H; y += 16) for (let x = 8; x < W; x += 16) cx.fillRect(x, y, 1.5, 1.5);
  cx.strokeStyle = 'rgba(255,255,255,.13)'; cx.lineWidth = 2; cx.setLineDash([3, 7]);
  cx.beginPath(); for (let s = 0; s <= 1; s += 0.005) { const [x, y] = at(s); s ? cx.lineTo(x, y) : cx.moveTo(x, y); } cx.stroke();
  cx.setLineDash([]);
  const prog = (0.15 + t * 0.12) % 1.15, hd = Math.min(1, prog), from = Math.max(0, hd - 0.35);
  cx.save(); cx.globalCompositeOperation = 'lighter';
  for (const [w, a] of [[10, 0.08], [4, 0.3], [2, 0.95]]) {
    cx.strokeStyle = `rgba(51,240,181,${a})`; cx.lineWidth = w; cx.lineCap = 'round';
    cx.beginPath(); for (let s = from; s <= hd; s += 0.004) { const [x, y] = at(s); s === from ? cx.moveTo(x, y) : cx.lineTo(x, y); } cx.stroke();
  }
  if (prog < 1) { const [x, y] = at(hd); glow(x, y, 40, '255,220,140', 0.9); }
  cx.restore();
  cx.font = '600 11px system-ui, sans-serif'; cx.textAlign = 'center';
  CITIES.forEach((c, i) => {
    const [x, y] = pt(i), pu = (t * 0.8 + i) % 2;
    glow(x, y, 26, '51,240,181', 0.35);
    cx.strokeStyle = `rgba(51,240,181,${Math.max(0, 0.6 - pu * 0.3)})`; cx.lineWidth = 1.5;
    cx.beginPath(); cx.arc(x, y, 6 + pu * 14, 0, 7); cx.stroke();
    cx.fillStyle = '#fff'; cx.beginPath(); cx.arc(x, y, 4, 0, 7); cx.fill();
    cx.fillStyle = 'rgba(255,255,255,.75)'; cx.fillText(c[0], x, y + 20);
  });
}

export function SplashIntro({ path = window.location.pathname, now = new Date(), force = false }: { path?: string; now?: Date; force?: boolean }) {
  const [show, setShow] = useState(() => force || shouldShowSplash(path, typeof sessionStorage === 'undefined' ? null : sessionStorage));
  const [leaving, setLeaving] = useState(false);
  const [visit] = useState(() => (show ? nextVisit() : 0));
  const canvas = useRef<HTMLCanvasElement>(null);
  const part = dayPartOf(now);
  const [greeting, line] = GREETINGS[part];

  useEffect(() => {
    if (!show) return;
    try { sessionStorage.setItem(SEEN_KEY, '1'); } catch { /* private mode: show again next time */ }
    const reduce = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
    const el = canvas.current, cx = el?.getContext?.('2d');
    const stars = Array.from({ length: 170 }, () => [Math.random(), Math.random() * 0.75, 0.4 + Math.random() * 1.2, Math.random() * 6.28, 0.6 + Math.random() * 1.4]);
    let raf = 0;
    const t0 = performance.now();
    const frame = (n: number) => {
      if (!el || !cx) return;
      const dpr = Math.min(2, window.devicePixelRatio || 1), W = el.clientWidth, H = el.clientHeight;
      if (el.width !== Math.round(W * dpr)) { el.width = Math.round(W * dpr); el.height = Math.round(H * dpr); }
      cx.setTransform(dpr, 0, 0, dpr, 0, 0);
      draw(cx, W, H, reduce ? 5 : Math.max(0, (n - t0) / 1000), part, stars);
      if (!reduce) raf = requestAnimationFrame(frame);
    };
    raf = requestAnimationFrame(frame);
    const end = window.setTimeout(() => setLeaving(true), reduce ? 1400 : SPLASH_MS);
    return () => { cancelAnimationFrame(raf); window.clearTimeout(end); };
  }, [show, part]);

  useEffect(() => {
    if (!leaving) return;
    const done = window.setTimeout(() => setShow(false), 450);
    return () => window.clearTimeout(done);
  }, [leaving]);

  useEffect(() => {
    if (!show) return;
    const key = (e: KeyboardEvent) => { if (e.key === 'Escape' || e.key === 'Enter') setLeaving(true); };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, [show]);

  if (!show) return null;
  return (
    <div className={'splash' + (leaving ? ' splash-out' : '')} role="dialog" aria-label="Welcome to RideBooking" data-testid="splash" onClick={() => setLeaving(true)}>
      <canvas ref={canvas} className="splash-sky" aria-hidden="true" />
      <div className="splash-text">
        <svg className="splash-logo" viewBox="0 0 84 84" role="img" aria-label="RideBooking logo">
          <rect width="84" height="84" rx="22" fill="#0FA37F" />
          <path d="M26 58C34 58 36 44 44 42C52 40 54 30 60 26" stroke="#F6C76B" strokeWidth="7" strokeLinecap="round" fill="none" />
          <circle cx="26" cy="58" r="7" fill="#F6C76B" /><circle cx="60" cy="26" r="7" fill="#F6C76B" />
        </svg>
        <div className="splash-name s1">RideBooking</div>
        <div className="splash-svc s2">BookTheBus · FriendlyRide · LocalRide</div>
        <div className="splash-greet s3">{greeting}</div>
        <div className="splash-line s4">{line}</div>
        <div className="splash-bless s5">{blessingFor(visit)}</div>
      </div>
      <div className="splash-foot s5">YOUR JOURNEY. YOUR DESTINATION.</div>
      <button type="button" className="splash-skip" onClick={(e) => { e.stopPropagation(); setLeaving(true); }}>Skip</button>
    </div>
  );
}
