import { fireEvent, render, screen } from '@testing-library/react';
import { BUS_TYPES, SeatMap, buildBusLayout, generateLayout, positionFor, seatSpan, validateLayout, walkwayColumns } from '../ui/SeatEditor';

describe('seat layout editor', () => {
  it('generates a 2+2 seater layout with window and aisle seats', () => {
    const seats = generateLayout({ rows: 10, cols: 5, aisleCol: 2, decks: ['LOWER'], kind: 'SEATER' });
    expect(seats).toHaveLength(40);
    expect(seats[0]).toMatchObject({ seatNumber: '1', position: 'WINDOW' });
    expect(seats[1]).toMatchObject({ position: 'AISLE' });
    expect(new Set(seats.map((s) => s.seatNumber)).size).toBe(40);
    expect(validateLayout(seats)).toEqual([]);
  });
  it('names sleeper decks L/U', () => {
    const seats = generateLayout({ rows: 6, cols: 4, aisleCol: 1, decks: ['LOWER', 'UPPER'], kind: 'SLEEPER' });
    expect(seats.filter((s) => s.deck === 'UPPER')[0].seatNumber).toBe('U1');
    expect(seats.filter((s) => s.deck === 'LOWER')[0].seatNumber).toBe('L1');
  });
  it('finds duplicate numbers and places', () => {
    const seats = generateLayout({ rows: 1, cols: 3, aisleCol: 1, decks: ['LOWER'], kind: 'SEATER' });
    seats[1] = { ...seats[1], seatNumber: '1', colNo: 0 };
    const errs = validateLayout(seats);
    expect(errs.some((e) => e.includes('used twice'))).toBe(true);
    expect(errs.some((e) => e.includes('same place'))).toBe(true);
    expect(validateLayout([])).toContain('The layout has no seats');
  });
  it('position rule', () => {
    expect(positionFor(0, 5, [2])).toBe('WINDOW');
    expect(positionFor(3, 5, [2])).toBe('AISLE');
    expect(positionFor(4, 5, [2])).toBe('WINDOW');
  });
  it('renders seats with booked status', () => {
    const seats = generateLayout({ rows: 1, cols: 3, aisleCol: 1, decks: ['LOWER'], kind: 'SEATER' });
    render(<SeatMap seats={seats} readOnly statusOf={(s) => (s.seatNumber === '1' ? 'booked' : undefined)} />);
    expect(screen.getByLabelText('Seat 1, booked').className).toContain('booked');
    expect(screen.getByLabelText('Seat 2').className).not.toContain('booked');
  });

  it('ready-made bus types build valid layouts with clear names', () => {
    for (const t of BUS_TYPES) {
      const seats = buildBusLayout(t.plan);
      expect(validateLayout(seats)).toEqual([]);
      expect(seats.length).toBeGreaterThan(10);
    }
  });

  it('2+2 seater: 4 seats a row, walkway in the middle, full back row of 5', () => {
    const seats = buildBusLayout(BUS_TYPES.find((t) => t.id === 'SEATER_2_2')!.plan);
    expect(seats).toHaveLength(10 * 4 + 1);
    expect(seats.map((s) => s.seatNumber).slice(0, 4)).toEqual(['1', '2', '3', '4']);
    expect(seats.filter((s) => s.rowNo === 9)).toHaveLength(5);
    expect(walkwayColumns(seats)).toEqual([2]);
  });

  it('2+1 seater/sleeper: berths on the left and seats on the right below, berths above; L and U names', () => {
    const seats = buildBusLayout(BUS_TYPES.find((t) => t.id === 'SEATER_SLEEPER_2_1')!.plan);
    const lower = seats.filter((s) => s.deck === 'LOWER');
    const upper = seats.filter((s) => s.deck === 'UPPER');
    expect(lower.filter((s) => s.colNo === 0).every((s) => s.seatType === 'SLEEPER')).toBe(true);
    expect(lower.filter((s) => s.colNo > 1).every((s) => s.seatType === 'SEATER')).toBe(true);
    expect(lower).toHaveLength(6 + 24);
    expect(upper).toHaveLength(18);
    expect(upper.every((s) => s.seatType === 'SLEEPER' && s.seatNumber.startsWith('U'))).toBe(true);
    expect(lower.every((s) => s.seatNumber.startsWith('L'))).toBe(true);
    // A berth is two seat rows long on the map.
    expect(seatSpan(lower[0], lower)).toBe(2);
    expect(seatSpan(lower.find((s) => s.colNo === 2)!, lower)).toBe(1);
  });

  it('an older sleeper layout with berths on every row is still drawn one row each', () => {
    const seats = generateLayout({ rows: 3, cols: 3, aisleCol: 1, decks: ['LOWER'], kind: 'SLEEPER' });
    expect(seatSpan(seats[0], seats)).toBe(1);
  });

  it('editor: clicking an empty place adds a seat there', () => {
    const seats = buildBusLayout({ length: 2, backRow: false, decks: [{ deck: 'LOWER', left: 1, right: 1, leftKind: 'SEATER', rightKind: 'SEATER' }] });
    let changed: typeof seats = [];
    render(<SeatMap seats={seats.slice(1)} onChange={(s) => { changed = s; }} />);
    fireEvent.click(screen.getByLabelText('Add seat at row 1, column 1'));
    expect(changed).toHaveLength(seats.length);
    expect(changed[changed.length - 1]).toMatchObject({ rowNo: 0, colNo: 0, seatType: 'SEATER' });
  });
});
