import { useEffect, useRef, useState, type PointerEvent as RPE } from 'react';

// Small OpenStreetMap tile map (pan, zoom, click to pick a point). No map library needed.
// Same free OSM tiles as the mobile app; attribution is shown as the OSM licence asks.

export interface LatLng { lat: number; lng: number }
/** The way to draw: along the roads (solid), or a straight dashed line when the road is not known. */
export interface RoadLine { points: LatLng[]; road: boolean }
export interface Marker extends LatLng { kind: 'pickup' | 'drop' | 'driver'; label: string }

const TILE = 256;

export function project(p: LatLng, z: number) {
  const s = TILE * 2 ** z;
  const sin = Math.sin((p.lat * Math.PI) / 180);
  return { x: ((p.lng + 180) / 360) * s, y: (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * s };
}

export function unproject(x: number, y: number, z: number): LatLng {
  const s = TILE * 2 ** z;
  const lng = (x / s) * 360 - 180;
  const n = Math.PI - (2 * Math.PI * y) / s;
  return { lat: (180 / Math.PI) * Math.atan(0.5 * (Math.exp(n) - Math.exp(-n))), lng };
}

export function TileMap({ center, zoom: z0 = 13, markers = [], line, onPick, height = 380, label }: {
  center: LatLng; zoom?: number; markers?: Marker[]; line?: RoadLine | null; onPick?: (p: LatLng) => void; height?: number; label: string;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [w, setW] = useState(600);
  const [zoom, setZoom] = useState(z0);
  const [c, setC] = useState(center);
  const drag = useRef<{ x: number; y: number; moved: boolean; start: LatLng } | null>(null);

  useEffect(() => { setC(center); }, [center.lat, center.lng]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    const el = box.current;
    if (!el) return;
    const ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(() => setW(el.clientWidth || 600)) : null;
    ro?.observe(el);
    setW(el.clientWidth || 600);
    return () => ro?.disconnect();
  }, []);

  const cp = project(c, zoom);
  const left = cp.x - w / 2;
  const top = cp.y - height / 2;
  const max = 2 ** zoom;
  const tiles: { x: number; y: number; key: string; src: string }[] = [];
  for (let tx = Math.floor(left / TILE); tx <= Math.floor((left + w) / TILE); tx++) {
    for (let ty = Math.floor(top / TILE); ty <= Math.floor((top + height) / TILE); ty++) {
      if (ty < 0 || ty >= max) continue;
      const wx = ((tx % max) + max) % max;
      tiles.push({ x: tx * TILE - left, y: ty * TILE - top, key: `${zoom}/${tx}/${ty}`, src: `https://tile.openstreetmap.org/${zoom}/${wx}/${ty}.png` });
    }
  }

  const down = (e: RPE) => {
    drag.current = { x: e.clientX, y: e.clientY, moved: false, start: c };
    (e.target as Element).setPointerCapture?.(e.pointerId);
  };
  const move = (e: RPE) => {
    const d = drag.current;
    if (!d) return;
    const dx = e.clientX - d.x;
    const dy = e.clientY - d.y;
    if (Math.abs(dx) + Math.abs(dy) > 4) d.moved = true;
    if (!d.moved) return;
    const sp = project(d.start, zoom);
    setC(unproject(sp.x - dx, sp.y - dy, zoom));
  };
  const up = (e: RPE) => {
    const d = drag.current;
    drag.current = null;
    if (!d || d.moved || !onPick || !box.current) return;
    const r = box.current.getBoundingClientRect();
    onPick(unproject(left + (e.clientX - r.left), top + (e.clientY - r.top), zoom));
  };

  return (
    <div className="map" ref={box} style={{ height }} role="application" aria-label={label}
      onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={() => { drag.current = null; }}>
      {tiles.map((t) => <img key={t.key} src={t.src} alt="" draggable={false} className="map-tile" style={{ left: t.x, top: t.y }} />)}
      {line && line.points.length > 1 && (
        <svg className="map-line" aria-hidden="true">
          <polyline className={line.road ? undefined : 'straight'}
            points={line.points.map((q) => { const p = project(q, zoom); return `${(p.x - left).toFixed(1)},${(p.y - top).toFixed(1)}`; }).join(' ')} />
        </svg>
      )}
      {markers.map((m) => {
        const p = project(m, zoom);
        return <div key={m.kind} className={'map-pin pin-' + m.kind} style={{ left: p.x - left, top: p.y - top }} title={m.label}><span>{m.label}</span></div>;
      })}
      <div className="map-zoom" onPointerDown={(e) => e.stopPropagation()} onPointerUp={(e) => e.stopPropagation()}>
        <button type="button" aria-label="Zoom in" onClick={() => setZoom((z) => Math.min(18, z + 1))}>+</button>
        <button type="button" aria-label="Zoom out" onClick={() => setZoom((z) => Math.max(4, z - 1))}>−</button>
      </div>
      <div className="map-attr">© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noreferrer">OpenStreetMap</a> contributors · <a href="https://www.openstreetmap.org/fixthemap" target="_blank" rel="noreferrer">Fix the map</a></div>
    </div>
  );
}
