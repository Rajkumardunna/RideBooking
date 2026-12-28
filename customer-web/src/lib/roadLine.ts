import { useEffect, useState } from 'react';
import type { LatLng, RoadLine } from '../ui/TileMap';
import { useAuth } from './auth';

/** Line between two points for the map: along the roads when the server knows them, else straight. Fares do not use it. */
export function useRoadLine(from?: LatLng | null, to?: LatLng | null): RoadLine | null {
  const { api } = useAuth();
  const key = from && to ? `fromLat=${from.lat}&fromLng=${from.lng}&toLat=${to.lat}&toLng=${to.lng}` : '';
  const [found, setFound] = useState<{ key: string; points: LatLng[] } | null>(null);
  useEffect(() => {
    if (!key) return;
    let alive = true;
    api.pub<{ points?: [number, number][] }>('GET', '/api/public/places/route?' + key)
      .then((r) => { if (alive && (r.points?.length ?? 0) > 1) setFound({ key, points: r.points!.map(([lat, lng]) => ({ lat, lng })) }); })
      .catch(() => { /* the straight line stays */ });
    return () => { alive = false; };
  }, [api, key]);
  if (!from || !to) return null;
  return found?.key === key ? { points: found.points, road: true } : { points: [from, to], road: false };
}
