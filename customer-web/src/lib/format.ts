// Formatting and small rules shared by the customer pages.

export const money = (v: unknown) =>
  '₹' + Number(v ?? 0).toLocaleString('en-IN', { maximumFractionDigits: 2, minimumFractionDigits: Number(v ?? 0) % 1 ? 2 : 0 });

export const toDate = (v: unknown): Date | null => {
  if (!v) return null;
  const d = new Date(String(v));
  return isNaN(d.getTime()) ? null : d;
};

/** Buses and rides run on Indian time, so every time is shown in it, wherever the visitor's device is. */
export const IST = 'Asia/Kolkata';

export const time = (v: unknown) => toDate(v)?.toLocaleTimeString('en-IN', { timeZone: IST, hour: '2-digit', minute: '2-digit' }) ?? '—';
export const date = (v: unknown) => toDate(v)?.toLocaleDateString('en-IN', { timeZone: IST, weekday: 'short', day: 'numeric', month: 'short' }) ?? '—';
export const dateTime = (v: unknown) => (toDate(v) ? `${date(v)}, ${time(v)}` : '—');

export function duration(min: number) {
  const h = Math.floor(min / 60);
  const m = min % 60;
  return h ? `${h}h ${m.toString().padStart(2, '0')}m` : `${m}m`;
}

/** yyyy-mm-dd of a calendar date (what the API expects for journey dates). */
export function apiDate(d: Date) {
  const p = (n: number) => n.toString().padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/** Today in India, also when the device is set to another time zone. */
export const today = () => new Date().toLocaleDateString('en-CA', { timeZone: IST });

/** Operator rating, or "New" while nobody has rated it. */
export const rating = (avg: unknown, count: unknown) => (Number(count) > 0 ? `${Number(avg ?? 0).toFixed(1)} (${count})` : 'New');

/** Date of birth check, same rule as the server: a past date, not more than 120 years ago. */
export function validBirthDate(iso: string, now = today()): boolean {
  return /^\d{4}-\d{2}-\d{2}$/.test(iso) && iso < now && iso >= `${Number(now.slice(0, 4)) - 120}${now.slice(4)}`;
}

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
  /** Set when the seat is next to a seat booked by someone else: FEMALE or MALE only, or NONE (a woman on one side, a man on the other). */
  genderOnly?: string | null;
}

export const MAX_SEATS = 6;

export const seatSelectable = (s: Seat) => s.genderOnly !== 'NONE' && (s.status === 'AVAILABLE' || (s.status === 'LOCKED' && s.lockedByMe));

export type SeatPick = 'added' | 'removed' | 'limit' | 'unavailable';

export function toggleSeat(selected: string[], s: Seat): { next: string[]; result: SeatPick } {
  if (selected.includes(s.seatNumber)) return { next: selected.filter((x) => x !== s.seatNumber), result: 'removed' };
  if (!seatSelectable(s)) return { next: selected, result: 'unavailable' };
  if (selected.length >= MAX_SEATS) return { next: selected, result: 'limit' };
  return { next: [...selected, s.seatNumber], result: 'added' };
}

export const seatTotal = (seats: Seat[], selected: string[]) =>
  seats.filter((s) => selected.includes(s.seatNumber)).reduce((a, s) => a + Number(s.price), 0);

/** Seats next to another customer's seat whose passenger gender does not match (a lady sits next to a lady, a man next to a man). */
export function neighbourViolations(gender: Record<string, string | undefined>, only: Record<string, string | null | undefined>) {
  return Object.keys(gender).filter((n) => {
    const need = only[n];
    if (!need || !gender[n]) return false;
    return need === 'NONE' || gender[n] !== need;
  });
}

/** Seats reserved for women that have a passenger who is not FEMALE. */
export function ladiesViolations(gender: Record<string, string | undefined>, ladies: Record<string, boolean>) {
  return Object.keys(gender).filter((n) => ladies[n] && gender[n] && gender[n] !== 'FEMALE');
}

/** Link that the ticket QR and the WhatsApp message carry: the server's QR link, or this site's /t/<token> page. */
export function ticketLink(qrContent: string | null | undefined, token: string, origin: string): string {
  if (qrContent && /^https?:\/\//.test(qrContent)) return qrContent;
  return `${origin.replace(/\/$/, '')}/t/${encodeURIComponent(token)}`;
}

/** Booking ticket page (all seats, one QR): the server's QR link when it is a web link, otherwise this site's /b/<token>. */
export function bookingTicketLink(qrContent: string | null | undefined, token: string, origin: string): string {
  if (qrContent && /^https?:\/\//.test(qrContent)) return qrContent;
  return `${origin.replace(/\/$/, '')}/b/${encodeURIComponent(token)}`;
}

/** WhatsApp link for the whole booking: all seats, one page, one PDF, one QR. */
export function whatsappBookingUrl(o: { from: string; to: string; when: string; seats: string[]; bookingRef: string; link: string; pdf: string }): string {
  const n = o.seats.length;
  const text = `RideBooking bus tickets ${o.bookingRef} (${n} ${n === 1 ? 'seat' : 'seats'})\n${o.from} to ${o.to}, ${o.when}, seats ${o.seats.join(', ')}\nAll tickets (one QR): ${o.link}\nPDF: ${o.pdf}`;
  return 'https://wa.me/?text=' + encodeURIComponent(text);
}

/** WhatsApp "send to a chat" link with the ticket text, its page and its PDF. */
export function whatsappTicketUrl(o: { from: string; to: string; when: string; seat: string; ticketNo?: string; link: string; pdf: string }): string {
  const text = `RideBooking bus ticket ${o.ticketNo ?? ''}\n${o.from} to ${o.to}, ${o.when}, seat ${o.seat}\nTicket: ${o.link}\nPDF: ${o.pdf}`;
  return 'https://wa.me/?text=' + encodeURIComponent(text);
}
