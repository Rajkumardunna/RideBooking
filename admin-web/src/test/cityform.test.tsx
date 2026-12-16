import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, vi } from 'vitest';
import { CityFormModal, validateCity } from '../pages/CityForm';
import { citiesOf, districtsOf, loadLocations, loadVillages, mandalsOf, stateCode, villagesOf } from '../lib/locations';
import { ToastProvider } from '../ui/components';

// The Mandal / Village files are static assets (public/geo/in/<code>.json): serve them from disk in tests.
const villageFiles = import.meta.glob('../../public/geo/in/*.json', { import: 'default' });
beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    const m = /geo\/in\/(\d+)\.json$/.exec(String(url));
    const load = m ? villageFiles['../../public/geo/in/' + m[1] + '.json'] : undefined;
    if (!load) return { ok: false, json: async () => null } as unknown as Response;
    const body = await load();
    return { ok: true, json: async () => body } as Response;
  }));
});
afterEach(() => vi.unstubAllGlobals());

function open(city?: Parameters<typeof CityFormModal>[0]['city']) {
  const sent: { payload: Record<string, unknown>; reason: string }[] = [];
  render(<ToastProvider><CityFormModal title="City" city={city} onClose={() => {}} onSubmit={async (payload, reason) => { sent.push({ payload, reason }); }} /></ToastProvider>);
  return sent;
}
const box = (label: RegExp) => screen.getByRole('combobox', { name: label }) as HTMLInputElement;
/** Types into a searchable dropdown and picks the option with that exact text. */
async function pick(user: ReturnType<typeof userEvent.setup>, label: RegExp, typed: string, option: string | RegExp) {
  await user.click(box(label));
  await user.type(box(label), typed);
  await user.click(within(screen.getByRole('listbox')).getByRole('option', { name: option }));
}

describe('location lists', () => {
  it('has Indian states, districts and cities with coordinates', async () => {
    const d = await loadLocations();
    expect(d.states.length).toBe(36);
    expect(stateCode(d, 'telangana')).toBe('TG');
    expect(districtsOf(d, 'Telangana').map(([n]) => n)).toContain('Hyderabad');
    expect(districtsOf(d, 'Andhra Pradesh').map(([n]) => n)).toContain('NTR');
    const vja = citiesOf(d, 'Andhra Pradesh').find(([n]) => n === 'Vijayawada');
    expect(vja?.[1]).toBeCloseTo(16.5, 1);
    expect(d.countries.find(([c]) => c === 'IN')?.[1]).toBe('India');
  });

  it('has the official mandal and village list of a district, loaded on demand', async () => {
    const d = await loadLocations();
    const code = districtsOf(d, 'Telangana').find(([n]) => n === 'Hanumakonda')?.[3];
    expect(code).toMatch(/^\d+$/);
    const v = await loadVillages(code);
    expect(v?.district).toBe('Hanumakonda');
    expect(mandalsOf(v).length).toBeGreaterThan(5);
    const all = villagesOf(v, '');
    expect(all.length).toBeGreaterThan(100);
    const m = mandalsOf(v)[0];
    expect(villagesOf(v, m).every((x) => x.mandal === m)).toBe(true);
    expect(await loadVillages(undefined)).toBeNull();
    expect(await loadVillages('999999')).toBeNull();
  });
});

describe('Add / Edit city form', () => {
  it('picks Country > State > District > City from lists and fills the map point', async () => {
    const user = userEvent.setup();
    const sent = open();
    await waitFor(() => expect(box(/State \/ UT/)).toBeInTheDocument());
    expect(box(/^Country/).value).toBe('India');
    expect(box(/^District/)).toBeDisabled();
    await pick(user, /State \/ UT/, 'telan', 'Telangana');
    await pick(user, /^District/, 'hanu', 'Hanumakonda');
    await pick(user, /^City name/, 'Waran', 'Warangal');
    expect((screen.getByLabelText(/^Latitude/) as HTMLInputElement).value).not.toBe('');
    expect((screen.getByLabelText(/^Code/) as HTMLInputElement).value).toBe('WAR');
    await user.type(screen.getByLabelText(/Reason/), 'new pilot city');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0].payload).toMatchObject({ country: 'India', state: 'Telangana', district: 'Hanumakonda', name: 'Warangal', code: 'WAR', active: true, busEnabled: true });
    expect(sent[0].payload.latitude).toBeCloseTo(18, 0);
  });

  it('loads an existing city (HYD) and fills its district', async () => {
    const user = userEvent.setup();
    const sent = open({ name: 'Hyderabad', state: 'Telangana', code: 'HYD', latitude: 17.385, longitude: 78.4867, defaultLanguage: 'te', active: true, localRideEnabled: true });
    await waitFor(() => expect(box(/^District/).value).toBe('Hyderabad'));
    expect(box(/State \/ UT/).value).toBe('Telangana');
    expect(box(/^City name/).value).toBe('Hyderabad');
    await user.type(screen.getByLabelText(/Reason/), 'add district');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0].payload).toMatchObject({ name: 'Hyderabad', code: 'HYD', latitude: 17.385, longitude: 78.4867, defaultLanguage: 'te', localRideEnabled: true, district: 'Hyderabad' });
  });

  it('keeps saved values that are not in the lists', async () => {
    open({ name: 'Old Town', state: 'Telangana State', code: 'OLD', latitude: 17, longitude: 78 });
    await waitFor(() => expect(box(/State \/ UT/).value).toBe('Telangana State (saved value)'));
    expect(box(/^City name/).value).toBe('Old Town (saved value)');
  });

  it('allows typing a city that is not listed, and other countries are typed', async () => {
    const user = userEvent.setup();
    open();
    await waitFor(() => expect(box(/State \/ UT/)).toBeInTheDocument());
    await pick(user, /State \/ UT/, 'Telangana', 'Telangana');
    await pick(user, /^City name/, 'other', /^Other/);
    expect(screen.getByRole('textbox', { name: /City name/ })).toBeInTheDocument();
    await pick(user, /^Country/, 'nep', 'Nepal');
    expect(screen.getByRole('textbox', { name: /^State/ })).toBeInTheDocument();
  });

  it('picks Mandal and Village after the District (searchable) and saves them', async () => {
    const user = userEvent.setup();
    const sent = open();
    await waitFor(() => expect(box(/State \/ UT/)).toBeInTheDocument());
    await pick(user, /State \/ UT/, 'Telangana', 'Telangana');
    expect(box(/^Mandal/)).toBeDisabled();
    await pick(user, /^District/, 'Hanumakonda', 'Hanumakonda');
    await waitFor(() => expect(box(/^Mandal/)).not.toBeDisabled());
    const d = await loadLocations();
    const v = await loadVillages(districtsOf(d, 'Telangana').find(([n]) => n === 'Hanumakonda')?.[3]);
    const [mandal, villages] = v!.mandals[0];
    await pick(user, /^Mandal/, mandal.slice(0, 4), mandal);
    // Only that mandal's villages are offered; typing filters them.
    await user.click(box(/^Village/));
    expect(within(screen.getByRole('listbox')).getAllByRole('option')).toHaveLength(Math.min(villages.length, 100));
    await user.type(box(/^Village/), villages[0]);
    await user.click(within(screen.getByRole('listbox')).getAllByRole('option', { name: villages[0] })[0]);
    expect(box(/^Village/).value).toBe(villages[0]);
    expect(box(/^City name/).value).toBe(villages[0] + ' (village)');
    await user.clear(screen.getByLabelText(/^Latitude/)); await user.type(screen.getByLabelText(/^Latitude/), '18');
    await user.clear(screen.getByLabelText(/^Longitude/)); await user.type(screen.getByLabelText(/^Longitude/), '79.5');
    await user.type(screen.getByLabelText(/Reason/), 'village service point');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0].payload).toMatchObject({ district: 'Hanumakonda', subDistrict: mandal, village: villages[0], name: villages[0] });
  });

  it('village without a mandal fills the mandal; changing the district clears both', async () => {
    const user = userEvent.setup();
    open();
    await waitFor(() => expect(box(/State \/ UT/)).toBeInTheDocument());
    await pick(user, /State \/ UT/, 'Telangana', 'Telangana');
    await pick(user, /^District/, 'Hanumakonda', 'Hanumakonda');
    await waitFor(() => expect(box(/^Village/)).not.toBeDisabled());
    const d = await loadLocations();
    const v = await loadVillages(districtsOf(d, 'Telangana').find(([n]) => n === 'Hanumakonda')?.[3]);
    const [mandal, villages] = v!.mandals[1];
    await pick(user, /^Village/, villages[0], `${villages[0]} (${mandal})`);
    expect(box(/^Mandal/).value).toBe(mandal);
    await pick(user, /^District/, 'Warangal', 'Warangal');
    expect(box(/^Mandal/).value).toBe('');
    expect(box(/^Village/).value).toBe('');
  });

  it('requires a district only when adding an Indian city', () => {
    const base = { country: 'India', state: 'Telangana', district: '', name: 'X', code: 'XX', latitude: '17', longitude: '78' };
    expect(validateCity(base, true, 'why').district).toBeTruthy();
    expect(validateCity(base, false, 'why').district).toBeUndefined();
    expect(validateCity({ ...base, country: 'Nepal' }, true, 'why').district).toBeUndefined();
    expect(validateCity(base, false, '').__reason).toBeTruthy();
  });
});
