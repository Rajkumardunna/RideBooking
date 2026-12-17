import { useEffect, useState } from 'react';
import { ApiClient } from './api';

export interface City { id: number; name: string; state?: string; code?: string; latitude: number; longitude: number; busEnabled?: boolean; friendlyRideEnabled?: boolean; localRideEnabled?: boolean }

let citiesCache: Promise<City[]> | null = null;

/** Active cities (public). Loaded once per page load. */
export function loadCities(api: ApiClient): Promise<City[]> {
  if (!citiesCache) {
    citiesCache = api.pub<City[]>('GET', '/api/public/cities')
      .then((l) => [...l].sort((a, b) => a.name.localeCompare(b.name)))
      .catch((e) => { citiesCache = null; throw e; });
  }
  return citiesCache;
}

/** Services shown on the site. The site does not know where the visitor is, so a service shows while at least
 *  one active city has it on in Admin > Cities. Until the list loads (or when it fails, or is empty) all show. */
export interface Services { bus: boolean; carpool: boolean; local: boolean }
export const ALL_SERVICES: Services = { bus: true, carpool: true, local: true };

export function servicesOf(cities: City[]): Services {
  if (cities.length === 0) return ALL_SERVICES;
  return {
    bus: cities.some((c) => c.busEnabled !== false),
    carpool: cities.some((c) => c.friendlyRideEnabled !== false),
    local: cities.some((c) => c.localRideEnabled !== false),
  };
}

export function useServices(api: ApiClient): Services {
  const [s, setS] = useState<Services>(ALL_SERVICES);
  useEffect(() => { loadCities(api).then((l) => setS(servicesOf(l))).catch(() => undefined); }, [api]);
  return s;
}

export function useCities(api: ApiClient) {
  const [cities, setCities] = useState<City[]>([]);
  const [error, setError] = useState<unknown>(null);
  useEffect(() => { loadCities(api).then(setCities).catch(setError); }, [api]);
  return { cities, error };
}

/** Recent searches saved in this browser only (guests too). The server keeps its own list for signed-in users. */
export interface RecentSearch { kind: 'bus' | 'carpool'; from: number; to: number; fromName: string; toName: string; date: string }

export function recentSearches(): RecentSearch[] {
  try { return JSON.parse(localStorage.getItem('rb.web.recent') ?? '[]') as RecentSearch[]; } catch { return []; }
}

export function rememberSearch(s: RecentSearch) {
  const list = [s, ...recentSearches().filter((x) => !(x.kind === s.kind && x.from === s.from && x.to === s.to))].slice(0, 5);
  localStorage.setItem('rb.web.recent', JSON.stringify(list));
}
