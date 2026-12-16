import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CityFormModal, validateCity } from '../pages/CityForm';
import { citiesOf, districtsOf, loadLocations, stateCode } from '../lib/locations';
import { ToastProvider } from '../ui/components';

function open(city?: Parameters<typeof CityFormModal>[0]['city']) {
  const sent: { payload: Record<string, unknown>; reason: string }[] = [];
  render(<ToastProvider><CityFormModal title="City" city={city} onClose={() => {}} onSubmit={async (payload, reason) => { sent.push({ payload, reason }); }} /></ToastProvider>);
  return sent;
}
const select = (label: RegExp) => screen.getByLabelText(label) as HTMLSelectElement;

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
});

describe('Add / Edit city form', () => {
  it('picks Country > State > District > City from lists and fills the map point', async () => {
    const user = userEvent.setup();
    const sent = open();
    await waitFor(() => expect(select(/State \/ UT/)).toBeInTheDocument());
    expect(select(/^Country/).value).toBe('India');
    expect(select(/^District/)).toBeDisabled();
    await user.selectOptions(select(/State \/ UT/), 'Telangana');
    await user.selectOptions(select(/^District/), 'Hanumakonda');
    await user.selectOptions(select(/^City name/), 'Warangal');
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
    await waitFor(() => expect(select(/^District/).value).toBe('Hyderabad'));
    expect(select(/State \/ UT/).value).toBe('Telangana');
    expect(select(/^City name/).value).toBe('Hyderabad');
    await user.type(screen.getByLabelText(/Reason/), 'add district');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0].payload).toMatchObject({ name: 'Hyderabad', code: 'HYD', latitude: 17.385, longitude: 78.4867, defaultLanguage: 'te', localRideEnabled: true, district: 'Hyderabad' });
  });

  it('keeps saved values that are not in the lists', async () => {
    open({ name: 'Old Town', state: 'Telangana State', code: 'OLD', latitude: 17, longitude: 78 });
    await waitFor(() => expect(select(/State \/ UT/).value).toBe('Telangana State'));
    expect(screen.getByRole('option', { name: 'Telangana State (saved value)' })).toBeInTheDocument();
    expect(select(/^City name/).value).toBe('Old Town');
  });

  it('allows typing a city that is not listed, and other countries are typed', async () => {
    const user = userEvent.setup();
    open();
    await waitFor(() => expect(select(/State \/ UT/)).toBeInTheDocument());
    await user.selectOptions(select(/State \/ UT/), 'Telangana');
    await user.selectOptions(select(/^City name/), '__other__');
    expect(screen.getByRole('textbox', { name: /City name/ })).toBeInTheDocument();
    await user.selectOptions(select(/^Country/), 'Nepal');
    expect(screen.getByRole('textbox', { name: /^State/ })).toBeInTheDocument();
  });

  it('requires a district only when adding an Indian city', () => {
    const base = { country: 'India', state: 'Telangana', district: '', name: 'X', code: 'XX', latitude: '17', longitude: '78' };
    expect(validateCity(base, true, 'why').district).toBeTruthy();
    expect(validateCity(base, false, 'why').district).toBeUndefined();
    expect(validateCity({ ...base, country: 'Nepal' }, true, 'why').district).toBeUndefined();
    expect(validateCity(base, false, '').__reason).toBeTruthy();
  });
});
