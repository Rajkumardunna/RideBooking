// Formatting and small rules shared by the customer pages.

export const money = (v: unknown) =>
  '₹' + Number(v ?? 0).toLocaleString('en-IN', { maximumFractionDigits: 2, minimumFractionDigits: Number(v ?? 0) % 1 ? 2 : 0 });

export const toDate = (v: unknown): Date | null => {
  if (!v) return null;
  const d = new Date(String(v));
  return isNaN(d.getTime()) ? null : d;
};

export const time = (v: unknown) => toDate(v)?.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }) ?? '—';
export const date = (v: unknown) => toDate(v)?.toLocaleDateString('en-IN', { weekday: 'short', day: 'numeric', month: 'short' }) ?? '—';
export const dateTime = (v: unknown) => (toDate(v) ? `${date(v)}, ${time(v)}` : '—');

export function duration(min: number) {
  const h = Math.floor(min / 60);
  const m = min % 60;
  return h ? `${h}h ${m.toString().padStart(2, '0')}m` : `${m}m`;
}

/** yyyy-mm-dd in the user's local time (what the API expects for journey dates). */
export function apiDate(d: Date) {
  const p = (n: number) => n.toString().padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

export const today = () => apiDate(new Date());

export function addDays(iso: string, n: number) {
  const [y, m, d] = iso.split('-').map(Number);
  return apiDate(new Date(y, m - 1, d + n));
}

export const validPhone = (p: string) => /^[6-9][0-9]{9}$/.test(p);

export const label = (s: unknown) =>
  String(s ?? '').toLowerCase().replace(/_/g, ' ').replace(/^\w/, (c) => c.toUpperCase());

// ---------- bus seat rules (same as the mobile app) ----------
export interface Seat {
  seatNumber: string; deck: string; row: number; col: number; seatType: string; position?: string;
  ladiesOnly: boolean; status: string; lockedByMe: boolean; price: number; bookedGender?: string;
}

export const MAX_SEATS = 6;

export const seatSelectable = (s: Seat) => s.status === 'AVAILABLE' || (s.status === 'LOCKED' && s.lockedByMe);

export type SeatPick = 'added' | 'removed' | 'limit' | 'unavailable';

export function toggleSeat(selected: string[], s: Seat): { next: string[]; result: SeatPick } {
  if (selected.includes(s.seatNumber)) return { next: selected.filter((x) => x !== s.seatNumber), result: 'removed' };
  if (!seatSelectable(s)) return { next: selected, result: 'unavailable' };
  if (selected.length >= MAX_SEATS) return { next: selected, result: 'limit' };
  return { next: [...selected, s.seatNumber], result: 'added' };
}

export const seatTotal = (seats: Seat[], selected: string[]) =>
  seats.filter((s) => selected.includes(s.seatNumber)).reduce((a, s) => a + Number(s.price), 0);

/** Seats reserved for women that have a passenger who is not FEMALE. */
export function ladiesViolations(gender: Record<string, string | undefined>, ladies: Record<string, boolean>) {
  return Object.keys(gender).filter((n) => ladies[n] && gender[n] && gender[n] !== 'FEMALE');
}
