import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { CityLinks } from '../pages/HomeSections';

const show = (names: string[]) => render(
  <MemoryRouter><CityLinks routes={names.map((fromCity, i) => ({ fromCityId: i + 1, fromCity }))} /></MemoryRouter>,
);

describe('City links at the bottom of the home page', () => {
  it('are hidden when there is only one city (it would be one link in an empty row)', () => {
    const { container } = show(['Hyderabad']);
    expect(container).toBeEmptyDOMElement();
  });
  it('show from two cities', () => {
    show(['Hyderabad', 'Vijayawada']);
    expect(screen.getByRole('link', { name: 'Hyderabad bus tickets' })).toHaveAttribute('href', '/bus/search?from=1');
    expect(screen.getByRole('link', { name: 'Vijayawada bus tickets' })).toBeInTheDocument();
  });
});
