/**
 * Country > State > District > City lists for location inputs (bundled, works offline, no API key).
 * Data: countries-states-cities-database by dr5hn, ODbL-1.0 (see src/data/LOCATIONS-LICENSE.md).
 * Only India has state / district / city lists; other countries fall back to typed names.
 */
export type Place = [name: string, lat: number | null, lng: number | null];

export interface LocationData {
  source: string;
  countries: [iso2: string, name: string][];
  states: [code: string, name: string, kind: 'STATE' | 'UT'][];
  districts: Record<string, Place[]>;
  cities: Record<string, Place[]>;
}

export const INDIA = 'India';

let cache: Promise<LocationData> | null = null;

/** Loads the lists once (a separate file, so the portal's first load stays small). */
export function loadLocations(): Promise<LocationData> {
  if (!cache) cache = import('../data/locations.json').then((m) => (m.default ?? m) as unknown as LocationData);
  return cache;
}

export interface Option { value: string; label: string }

const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** Countries, India first. */
export function countryOptions(d: LocationData): Option[] {
  const rest = d.countries.filter(([, n]) => n !== INDIA).map(([, n]) => ({ value: n, label: n }));
  return [{ value: INDIA, label: INDIA }, ...rest];
}

export function stateCode(d: LocationData, stateName: string): string | undefined {
  return d.states.find(([, n]) => same(n, stateName))?.[0];
}

export function stateOptions(d: LocationData): Option[] {
  return d.states.map(([, n, k]) => ({ value: n, label: k === 'UT' ? n + ' (UT)' : n }));
}

export function districtsOf(d: LocationData, stateName: string): Place[] {
  const c = stateCode(d, stateName);
  return c ? d.districts[c] ?? [] : [];
}

export function citiesOf(d: LocationData, stateName: string): Place[] {
  const c = stateCode(d, stateName);
  return c ? d.cities[c] ?? [] : [];
}

/** Finds a place by name in a list (case-insensitive). */
export function findPlace(list: Place[], name: string): Place | undefined {
  return name ? list.find(([n]) => same(n, name)) : undefined;
}

/** Options for a list; a saved value that is not in the list is kept and marked, so old records still load and save. */
export function withCurrent(options: Option[], current: string): Option[] {
  if (!current || options.some((o) => same(o.value, current))) return options;
  return [{ value: current, label: current + ' (saved value)' }, ...options];
}

/** Suggests a short city code: first three letters of the name. */
export function suggestCode(name: string): string {
  return name.replace(/[^A-Za-z]/g, '').slice(0, 3).toUpperCase();
}
