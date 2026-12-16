import { fireEvent, render, screen } from '@testing-library/react';
import { Seat } from '../lib/format';
import { SeatMap, priceGroups, seatRows, walkways } from '../pages/BusPages';

const seat = (n: string, row: number, col: number, extra: Partial<Seat> = {}): Seat => ({
  seatNumber: n, deck: 'LOWER', row, col, seatType: 'SEATER', ladiesOnly: false, status: 'AVAILABLE', lockedByMe: false, price: 690, ...extra,
});

// 2+1 seater/sleeper: lower = berth | walkway | 2 seats; upper = berth | walkway | 2 berths
const bus: Seat[] = [
  seat('L1', 0, 0, { seatType: 'SLEEPER', price: 1149 }), seat('L2', 0, 2), seat('L3', 0, 3), seat('L4', 1, 2, { status: 'BOOKED', bookedGender: 'FEMALE' }), seat('L5', 1, 3, { ladiesOnly: true }),
  seat('U1', 0, 0, { deck: 'UPPER', seatType: 'SLEEPER', price: 1049 }), seat('U2', 0, 2, { deck: 'UPPER', seatType: 'SLEEPER', price: 949, status: 'BOOKED' }),
  seat('U3', 0, 3, { deck: 'UPPER', seatType: 'SLEEPER', price: 949 }),
];

describe('customer seat map', () => {
  it('draws berths two rows long, finds the walkway and groups prices', () => {
    const lower = bus.filter((s) => s.deck === 'LOWER');
    expect(seatRows(lower[0], lower)).toBe(2);
    expect(seatRows(lower[1], lower)).toBe(1);
    expect(walkways(lower)).toEqual([1]);
    expect(priceGroups(bus)).toEqual([{ price: 690, free: 3 }, { price: 949, free: 1 }, { price: 1049, free: 1 }, { price: 1149, free: 1 }]);
  });

  it('shows Lower and Upper decks, prices on seats, sold out seats and the price filter', () => {
    const tapped: string[] = [];
    render(<SeatMap seats={bus} selected={['L2']} onTap={(s) => tapped.push(s.seatNumber)} />);
    expect(screen.getByText('Lower')).toBeInTheDocument();
    expect(screen.getByText('Upper')).toBeInTheDocument();
    expect(screen.getByLabelText('Driver')).toBeInTheDocument();
    expect(screen.getByLabelText('Seat L4, booked by a woman')).toBeDisabled();
    expect(screen.getByLabelText('Seat L4, booked by a woman').className).toContain('by-woman');
    expect(screen.getAllByText('Sold out')).toHaveLength(2);
    expect(screen.getByLabelText('Seat L5, women only, ₹690')).toBeEnabled();
    expect(screen.getByLabelText('Seat L2, selected')).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(screen.getByLabelText('Seat L3, ₹690'));
    expect(tapped).toEqual(['L3']);
    // Price filter: other prices fade.
    fireEvent.click(screen.getByRole('group', { name: 'Filter seats by price' }).querySelectorAll('button')[4]);
    expect(screen.getByLabelText('Seat L3, ₹690').className).toContain('dim');
    expect(screen.getByLabelText('Seat L1, ₹1,149').className).not.toContain('dim');
    fireEvent.click(screen.getByRole('button', { name: 'All' }));
    expect(screen.getByLabelText('Seat L3, ₹690').className).not.toContain('dim');
  });
});
