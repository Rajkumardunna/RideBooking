import { act, fireEvent, render, screen } from '@testing-library/react';
import { OffersCarousel } from '../pages/HomePage';

const offers = ['FIRST10', 'NIGHT50', 'WEEKEND'].map((code) => ({ code, title: 'Offer ' + code, discountType: 'PERCENT', discountValue: 10 }));

describe('offers carousel', () => {
  it('slides to the next offer by itself and back to the first after the last', () => {
    vi.useFakeTimers();
    try {
      render(<OffersCarousel offers={offers} every={4000} />);
      const current = () => screen.getByRole('button', { current: true }).getAttribute('aria-label');
      expect(current()).toBe('Show offer 1');
      act(() => { vi.advanceTimersByTime(4000); });
      expect(current()).toBe('Show offer 2');
      act(() => { vi.advanceTimersByTime(4000); });
      expect(current()).toBe('Show offer 3');
      act(() => { vi.advanceTimersByTime(4000); });
      expect(current()).toBe('Show offer 1');
      fireEvent.click(screen.getByLabelText('Previous offer'));
      expect(current()).toBe('Show offer 3');
      // Pauses while the pointer is over it.
      fireEvent.mouseEnter(screen.getByLabelText('Offers'));
      act(() => { vi.advanceTimersByTime(12000); });
      expect(current()).toBe('Show offer 3');
    } finally {
      vi.useRealTimers();
    }
  });
});
