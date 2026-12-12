import { render, screen } from '@testing-library/react';
import { SeatMap, generateLayout, positionFor, validateLayout } from '../ui/SeatEditor';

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
    expect(screen.getByLabelText('Seat 1').className).toContain('booked');
    expect(screen.getByLabelText('Seat 2').className).not.toContain('booked');
  });
});
