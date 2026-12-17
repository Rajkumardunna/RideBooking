import { useMemo, useState } from 'react';

export type Deck = 'LOWER' | 'UPPER';
export type SeatKind = 'SEATER' | 'SLEEPER' | 'SEMI_SLEEPER';
export interface EditorSeat {
  seatNumber: string; deck: Deck; rowNo: number; colNo: number; seatType: SeatKind;
  position: 'WINDOW' | 'AISLE' | 'MIDDLE'; ladiesOnly: boolean;
}

/** Window = first or last column; aisle = next to an empty column; else middle. */
export function positionFor(col: number, cols: number, aisleCols: number[]): EditorSeat['position'] {
  if (col === 0 || col === cols - 1) return 'WINDOW';
  if (aisleCols.includes(col - 1) || aisleCols.includes(col + 1)) return 'AISLE';
  return 'MIDDLE';
}

/** Builds a standard layout: rows x cols with one aisle column. */
export function generateLayout(opts: { rows: number; cols: number; aisleCol: number; decks: Deck[]; kind: SeatKind }): EditorSeat[] {
  const seats: EditorSeat[] = [];
  for (const deck of opts.decks) {
    let n = 1;
    for (let r = 0; r < opts.rows; r++) {
      for (let c = 0; c < opts.cols; c++) {
        if (c === opts.aisleCol) continue;
        const prefix = deck === 'UPPER' ? 'U' : opts.decks.length > 1 ? 'L' : '';
        seats.push({
          seatNumber: prefix + n++, deck, rowNo: r, colNo: c, seatType: opts.kind,
          position: positionFor(c, opts.cols, [opts.aisleCol]), ladiesOnly: false,
        });
      }
    }
  }
  return seats;
}

/** One deck of a bus: seats on the left of the walkway, seats on the right, and the seat type on each side. */
export interface DeckPlan { deck: Deck; left: number; right: number; leftKind: SeatKind; rightKind: SeatKind }

/**
 * A whole bus. `length` is the length of a deck in seat rows (a seater row); a sleeper berth is two seat rows long,
 * so a side with sleepers has length / 2 berths. `backRow` puts one more seat in the walkway on the last row
 * (the long back bench of a seater bus) when both sides of that deck are seats.
 */
export interface BusPlan { decks: DeckPlan[]; length: number; backRow: boolean }

const isBerth = (k: SeatKind) => k === 'SLEEPER';

/** Ready-made bus types. The operator can still change any seat afterwards. */
export const BUS_TYPES: { id: string; label: string; plan: BusPlan }[] = [
  { id: 'SEATER_2_2', label: '2+2 Seater (single deck)', plan: { length: 10, backRow: true,
    decks: [{ deck: 'LOWER', left: 2, right: 2, leftKind: 'SEATER', rightKind: 'SEATER' }] } },
  { id: 'SEMI_2_2', label: '2+2 Semi-sleeper / pushback (single deck)', plan: { length: 9, backRow: true,
    decks: [{ deck: 'LOWER', left: 2, right: 2, leftKind: 'SEMI_SLEEPER', rightKind: 'SEMI_SLEEPER' }] } },
  { id: 'SEATER_SLEEPER_2_1', label: '2+1 Seater / Sleeper (seats below, berths above)', plan: { length: 12, backRow: false,
    decks: [{ deck: 'LOWER', left: 1, right: 2, leftKind: 'SLEEPER', rightKind: 'SEATER' },
            { deck: 'UPPER', left: 1, right: 2, leftKind: 'SLEEPER', rightKind: 'SLEEPER' }] } },
  { id: 'SLEEPER_2_1', label: '2+1 Sleeper (berths on both decks)', plan: { length: 12, backRow: false,
    decks: [{ deck: 'LOWER', left: 1, right: 2, leftKind: 'SLEEPER', rightKind: 'SLEEPER' },
            { deck: 'UPPER', left: 1, right: 2, leftKind: 'SLEEPER', rightKind: 'SLEEPER' }] } },
  { id: 'SEATER_2_1', label: '2+1 Seater (single deck)', plan: { length: 12, backRow: false,
    decks: [{ deck: 'LOWER', left: 1, right: 2, leftKind: 'SEATER', rightKind: 'SEATER' }] } },
];

/**
 * Builds the seats of a bus plan. Columns: left seats, the walkway, right seats. Sleepers take two seat rows.
 * Names: L1, L2… on the lower deck and U1, U2… on the upper deck of a double-decker; 1, 2… on a single deck;
 * counted row by row from the front, left to right, so the names read the same way on every screen.
 */
export function buildBusLayout(plan: BusPlan): EditorSeat[] {
  const seats: EditorSeat[] = [];
  const twoDecks = plan.decks.length > 1;
  for (const d of plan.decks) {
    const aisle = d.left;
    const cols = d.left + 1 + d.right;
    const cells: { r: number; c: number; kind: SeatKind }[] = [];
    for (let c = 0; c < cols; c++) {
      if (c === aisle) continue;
      const kind = c < aisle ? d.leftKind : d.rightKind;
      const step = isBerth(kind) ? 2 : 1;
      for (let r = 0; r + step <= plan.length; r += step) cells.push({ r, c, kind });
    }
    const bothSeats = !isBerth(d.leftKind) && !isBerth(d.rightKind);
    if (plan.backRow && bothSeats && plan.length > 0) cells.push({ r: plan.length - 1, c: aisle, kind: d.leftKind });
    cells.sort((a, b) => a.r - b.r || a.c - b.c);
    const prefix = twoDecks ? (d.deck === 'UPPER' ? 'U' : 'L') : '';
    cells.forEach((x, i) => seats.push({
      seatNumber: prefix + (i + 1), deck: d.deck, rowNo: x.r, colNo: x.c, seatType: x.kind,
      position: x.c === aisle ? 'MIDDLE' : positionFor(x.c, cols, [aisle]), ladiesOnly: false,
    }));
  }
  return seats;
}

/** How many seat rows a seat covers on the map: a sleeper covers two when the place below it is free. */
export function seatSpan(s: { deck: string; rowNo: number; colNo: number; seatType: string }, all: { deck: string; rowNo: number; colNo: number }[]): number {
  if (s.seatType !== 'SLEEPER') return 1;
  return all.some((o) => o.deck === s.deck && o.colNo === s.colNo && o.rowNo === s.rowNo + 1) ? 1 : 2;
}

/** Walkway columns of a deck: inner columns with no seat except a back-row seat. */
export function walkwayColumns(ds: { rowNo: number; colNo: number }[]): number[] {
  if (ds.length === 0) return [];
  const cols = Math.max(...ds.map((s) => s.colNo)) + 1;
  const out: number[] = [];
  const lastRow = Math.max(...ds.map((s) => s.rowNo));
  // Empty inner column, or (on a longer bus) one whose only seat is the back-row seat.
  for (let c = 1; c < cols - 1; c++) {
    const inCol = ds.filter((s) => s.colNo === c);
    if (inCol.length === 0 || (lastRow >= 2 && inCol.length === 1 && inCol[0].rowNo === lastRow)) out.push(c);
  }
  return out;
}

/** Checks a layout before saving: unique numbers, no two seats in one cell. */
export function validateLayout(seats: EditorSeat[]): string[] {
  const errs: string[] = [];
  const nums = new Set<string>();
  const cells = new Set<string>();
  for (const s of seats) {
    if (!s.seatNumber.trim()) errs.push('A seat has no number');
    if (nums.has(s.seatNumber)) errs.push('Seat number ' + s.seatNumber + ' is used twice');
    nums.add(s.seatNumber);
    const cell = s.deck + ':' + s.rowNo + ':' + s.colNo;
    if (cells.has(cell)) errs.push('Two seats in the same place (' + cell + ')');
    cells.add(cell);
  }
  if (seats.length === 0) errs.push('The layout has no seats');
  if (seats.length > 80) errs.push('A layout can have at most 80 seats');
  return errs;
}

/** Server request shape (InventoryService.SeatSpec uses row/col). */
export function toSeatSpec(s: EditorSeat) {
  return { seatNumber: s.seatNumber, deck: s.deck, row: s.rowNo, col: s.colNo, seatType: s.seatType, position: s.position, ladiesOnly: s.ladiesOnly };
}

const KIND_LABEL: Record<SeatKind, string> = { SEATER: 'Seater', SEMI_SLEEPER: 'Semi-sleeper', SLEEPER: 'Sleeper' };

/** Steering wheel drawn at the front of the lower deck. */
export function SteeringIcon() {
  return (
    <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-label="Driver" role="img">
      <circle cx="12" cy="12" r="9" /><circle cx="12" cy="12" r="2.5" /><path d="M3.5 10.5h6M14.5 10.5h6M12 14.5V21" />
    </svg>
  );
}

/**
 * Visual seat map: each deck is drawn front (driver) to back, with the walkway, seats as small squares and
 * sleepers as long berths. Editable: click a seat to change it, or click an empty place to add a seat there.
 */
export function SeatMap({ seats, onChange, readOnly, statusOf, onPick }: {
  seats: EditorSeat[]; onChange?: (s: EditorSeat[]) => void; readOnly?: boolean;
  /** Extra look of a seat: booked, locked, kept (operator keeps it), outside (sold outside), picked (chosen now), off (not on RideBooking). */
  statusOf?: (s: EditorSeat) => string | undefined;
  /** Seat pressed (read-only maps that choose seats, for example the seat quota). */
  onPick?: (s: EditorSeat) => void;
}) {
  const [sel, setSel] = useState<string | null>(null);
  const decks = useMemo(() => (['LOWER', 'UPPER'] as Deck[]).filter((d) => seats.some((s) => s.deck === d)), [seats]);
  const selected = seats.find((s) => s.seatNumber === sel);
  const editable = !readOnly && !!onChange;
  const update = (patch: Partial<EditorSeat>) => {
    if (!selected || !onChange) return;
    onChange(seats.map((s) => (s === selected ? { ...s, ...patch } : s)));
    if (patch.seatNumber) setSel(patch.seatNumber);
  };
  const addAt = (deck: Deck, rowNo: number, colNo: number, cols: number, walk: number[]) => {
    if (!onChange) return;
    const prefix = decks.length > 1 ? (deck === 'UPPER' ? 'U' : 'L') : '';
    let n = seats.filter((s) => s.deck === deck).length + 1;
    while (seats.some((s) => s.seatNumber === prefix + n)) n++;
    const seat: EditorSeat = { seatNumber: prefix + n, deck, rowNo, colNo, seatType: 'SEATER', position: positionFor(colNo, cols, walk), ladiesOnly: false };
    onChange([...seats, seat]);
    setSel(seat.seatNumber);
  };
  const UNIT = 40; // one seat row on screen
  return (
    <div className="row" style={{ alignItems: 'flex-start', gap: 20 }}>
      {decks.map((deck) => {
        const ds = seats.filter((s) => s.deck === deck);
        const spans = new Map(ds.map((s) => [s, seatSpan(s, ds)] as const));
        const rows = Math.max(0, ...ds.map((s) => s.rowNo + (spans.get(s) ?? 1)));
        const cols = Math.max(0, ...ds.map((s) => s.colNo)) + 1;
        const walk = walkwayColumns(ds);
        const taken = new Set<string>();
        ds.forEach((s) => { for (let k = 0; k < (spans.get(s) ?? 1); k++) taken.add((s.rowNo + k) + ':' + s.colNo); });
        return (
          <div key={deck} className="deck-card">
            <div className="deck-head">
              <b>{deck === 'UPPER' ? 'Upper deck' : decks.length > 1 ? 'Lower deck' : 'Seats'}</b>
              <span className="small muted">{ds.length} seats</span>
              {deck === 'LOWER' && <span className="deck-wheel"><SteeringIcon /></span>}
            </div>
            <div className="deck" style={{ gridTemplateColumns: `repeat(${cols}, 44px)`, gridAutoRows: `${UNIT}px` }} role="grid" aria-label={deck + ' deck'}>
              {walk.map((c) => (
                <div key={'w' + c} className="walkway" style={{ gridColumn: c + 1, gridRow: `1 / ${rows + 1}` }} aria-hidden="true"><span>WALKWAY</span></div>
              ))}
              {editable && Array.from({ length: rows * cols }).map((_, i) => {
                const r = Math.floor(i / cols); const c = i % cols;
                if (taken.has(r + ':' + c) || walk.includes(c)) return null;
                return <button key={'e' + i} type="button" className="seat-add" style={{ gridColumn: c + 1, gridRow: r + 1 }}
                  title="Add a seat here" aria-label={`Add seat at row ${r + 1}, column ${c + 1}`} onClick={() => addAt(deck, r, c, cols, walk)}>+</button>;
              })}
              {ds.map((s) => {
                const st = statusOf?.(s);
                const span = spans.get(s) ?? 1;
                const cls = ['seat', span > 1 ? 'sleeper' : '', s.seatType === 'SEMI_SLEEPER' ? 'semi' : '', s.ladiesOnly ? 'ladies' : '', st ?? '']
                  .filter(Boolean).join(' ');
                return (
                  <button key={s.seatNumber} type="button" className={cls}
                    style={{ gridColumn: s.colNo + 1, gridRow: `${s.rowNo + 1} / span ${span}`, ...(sel === s.seatNumber ? { outline: '2px solid var(--accent)' } : {}) }}
                    title={`${s.seatNumber} · ${KIND_LABEL[s.seatType] ?? s.seatType} · ${s.position}${s.ladiesOnly ? ' · ladies' : ''}${st ? ' · ' + st : ''}`}
                    aria-label={`Seat ${s.seatNumber}${st ? ', ' + st : ''}`} aria-pressed={onPick ? st === 'picked' : undefined}
                    disabled={readOnly && !statusOf && !onPick} onClick={() => (onPick ? onPick(s) : setSel(s.seatNumber))}>
                    {s.seatNumber}
                  </button>
                );
              })}
            </div>
          </div>
        );
      })}
      {editable && selected && (
        <div className="card card-pad stack" style={{ minWidth: 240 }}>
          <h3>Seat {selected.seatNumber}</h3>
          <label className="field"><span>Seat number</span>
            <input className="input" value={selected.seatNumber} onChange={(e) => update({ seatNumber: e.target.value.toUpperCase().slice(0, 6) })} /></label>
          <label className="field"><span>Type</span>
            <select className="input" value={selected.seatType} onChange={(e) => update({ seatType: e.target.value as SeatKind })}>
              <option value="SEATER">Seater</option><option value="SEMI_SLEEPER">Semi-sleeper</option><option value="SLEEPER">Sleeper</option>
            </select></label>
          <label className="field"><span>Position</span>
            <select className="input" value={selected.position} onChange={(e) => update({ position: e.target.value as EditorSeat['position'] })}>
              <option value="WINDOW">Window</option><option value="AISLE">Aisle</option><option value="MIDDLE">Middle</option>
            </select></label>
          <label className="check"><input type="checkbox" checked={selected.ladiesOnly} onChange={(e) => update({ ladiesOnly: e.target.checked })} />Reserved for ladies</label>
          <button className="btn btn-danger btn-sm" onClick={() => { onChange!(seats.filter((s) => s !== selected)); setSel(null); }}>Remove seat</button>
        </div>
      )}
    </div>
  );
}
