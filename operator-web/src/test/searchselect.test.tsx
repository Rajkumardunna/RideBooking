import { useState } from 'react';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SearchSelect } from '../ui/components';

const CITIES = ['Hyderabad', 'Vijayawada', 'Warangal', 'Visakhapatnam', 'Karimnagar'].map((n, i) => ({ value: String(i + 1), label: n }));

function Harness({ onPick }: { onPick: (v: string) => void }) {
  const [v, setV] = useState('');
  return <SearchSelect label="City *" value={v} onChange={(x) => { setV(x); onPick(x); }} options={[{ value: '', label: '— choose —' }, ...CITIES]} clearable />;
}

describe('SearchSelect (type to search dropdown)', () => {
  it('filters as you type, names starting with the text first, and picks with the mouse', async () => {
    const user = userEvent.setup();
    const picked: string[] = [];
    render(<Harness onPick={(x) => picked.push(x)} />);
    const box = screen.getByRole('combobox', { name: /City/ });
    expect(box).toHaveAttribute('placeholder', '— choose —');
    await user.click(box);
    expect(within(screen.getByRole('listbox')).getAllByRole('option')).toHaveLength(5);
    await user.type(box, 'wa');
    expect(within(screen.getByRole('listbox')).getAllByRole('option').map((o) => o.textContent)).toEqual(['Warangal', 'Vijayawada']);
    await user.click(screen.getByRole('option', { name: 'Warangal' }));
    expect(picked).toEqual(['3']);
    expect(box).toHaveValue('Warangal');
    expect(screen.queryByRole('listbox')).toBeNull();
  });

  it('works with the keyboard, says when nothing matches, and can be cleared', async () => {
    const user = userEvent.setup();
    const picked: string[] = [];
    render(<Harness onPick={(x) => picked.push(x)} />);
    const box = screen.getByRole('combobox', { name: /City/ });
    await user.click(box);
    await user.type(box, 'vi');
    await user.keyboard('{ArrowDown}{Enter}');
    expect(picked).toEqual(['4']);
    expect(box).toHaveValue('Visakhapatnam');
    await user.click(box);
    await user.type(box, 'zzz');
    expect(screen.getByText(/No match/)).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(box).toHaveValue('Visakhapatnam');
    await user.click(screen.getByRole('button', { name: 'Clear City' }));
    expect(picked).toEqual(['4', '']);
  });
});
