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
