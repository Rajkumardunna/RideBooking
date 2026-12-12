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

/** Visual seat map. Editable: click a seat to select it, then change its details. */
export function SeatMap({ seats, onChange, readOnly, statusOf }: {
  seats: EditorSeat[]; onChange?: (s: EditorSeat[]) => void; readOnly?: boolean;
  statusOf?: (s: EditorSeat) => 'booked' | 'locked' | undefined;
}) {
  const [sel, setSel] = useState<string | null>(null);
  const decks = useMemo(() => Array.from(new Set(seats.map((s) => s.deck))), [seats]);
  const selected = seats.find((s) => s.seatNumber === sel);
  const update = (patch: Partial<EditorSeat>) => {
    if (!selected || !onChange) return;
    onChange(seats.map((s) => (s === selected ? { ...s, ...patch } : s)));
    if (patch.seatNumber) setSel(patch.seatNumber);
  };
  return (
    <div className="row" style={{ alignItems: 'flex-start', gap: 20 }}>
      {decks.map((deck) => {
        const ds = seats.filter((s) => s.deck === deck);
        const rows = Math.max(0, ...ds.map((s) => s.rowNo)) + 1;
        const cols = Math.max(0, ...ds.map((s) => s.colNo)) + 1;
        return (
          <div key={deck}>
            <div className="small muted" style={{ marginBottom: 6 }}>{deck === 'UPPER' ? 'Upper deck' : 'Lower deck'} · {ds.length} seats</div>
            <div className="deck" style={{ gridTemplateColumns: `repeat(${cols}, 38px)` }} role="grid" aria-label={deck + ' deck'}>
              {Array.from({ length: rows * cols }).map((_, i) => {
                const r = Math.floor(i / cols); const c = i % cols;
                const s = ds.find((x) => x.rowNo === r && x.colNo === c);
                if (!s) return <div key={i} className="seat empty" aria-hidden="true" />;
                const st = statusOf?.(s);
                const cls = ['seat', s.seatType !== 'SEATER' ? 'sleeper' : '', s.ladiesOnly ? 'ladies' : '', st ?? '']
                  .filter(Boolean).join(' ');
                return (
                  <button key={i} type="button" className={cls} style={sel === s.seatNumber ? { outline: '2px solid var(--accent)' } : undefined}
                    title={`${s.seatNumber} · ${s.seatType} · ${s.position}${s.ladiesOnly ? ' · ladies' : ''}${st ? ' · ' + st : ''}`}
                    aria-label={`Seat ${s.seatNumber}`} disabled={readOnly && !statusOf} onClick={() => setSel(s.seatNumber)}>
                    {s.seatNumber}
                  </button>
                );
              })}
            </div>
          </div>
        );
      })}
      {!readOnly && selected && onChange && (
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
          <button className="btn btn-danger btn-sm" onClick={() => { onChange(seats.filter((s) => s !== selected)); setSel(null); }}>Remove seat</button>
        </div>
      )}
    </div>
  );
}
