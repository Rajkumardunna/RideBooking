import { render } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { BarChart } from '../ui/components';

describe('BarChart', () => {
  afterEach(() => vi.restoreAllMocks());

  it('draws two bars with the same label (two routes Hyderabad→Vijayawada) without a duplicate-key warning', () => {
    const errors = vi.spyOn(console, 'error').mockImplementation(() => {});
    const { container } = render(
      <BarChart data={[{ label: 'Hyderabad→Vijayawada', value: 100 }, { label: 'Hyderabad→Vijayawada', value: 50 }]} />,
    );
    expect(container.querySelectorAll('g')).toHaveLength(2);
    expect(errors.mock.calls.some((c) => String(c[0]).includes('same key'))).toBe(false);
  });
});
