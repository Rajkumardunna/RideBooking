import { render, screen } from '@testing-library/react';
import { ApiClient } from '../lib/api';
import { resetEnvironmentCache, useAmenityName } from '../ui/EnvBadge';

function Names({ api }: { api: ApiClient }) {
  const name = useAmenityName(api);
  return <p>{['READING_LIGHT', 'WIFI', 'WATER'].map(name).join(' · ')}</p>;
}

describe('bus facility names', () => {
  beforeEach(resetEnvironmentCache);
  const api = (body: unknown) => new ApiClient({ base: 'http://x', storageKey: 't', storage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
    fetchFn: (async () => new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })) as unknown as typeof fetch });

  it('shows the Super Admin names, and plain words for a code without one', async () => {
    render(<Names api={api({ amenityLabels: { READING_LIGHT: 'Night lamp', WIFI: 'Wi-Fi' } })} />);
    expect(await screen.findByText('Night lamp · Wi-Fi · Water')).toBeInTheDocument();
  });

  it('never shows the raw code when the server sends no names', async () => {
    render(<Names api={api({})} />);
    expect(await screen.findByText('Reading light · Wifi · Water')).toBeInTheDocument();
  });
});
