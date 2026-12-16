import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../lib/auth';
import { errorText } from '../ui/components';

/** Send a new position at most this often (the customer's map refreshes every 20 seconds). */
export const SEND_EVERY_MS = 20000;

/** True when a position should be sent now: the first one, or SEND_EVERY_MS after the last one. */
export const shouldSend = (lastSentAt: number | null, now: number, every = SEND_EVERY_MS) => lastSentAt === null || now - lastSentAt >= every;

/**
 * "Share live location" for one trip: the phone or laptop on the bus sends its GPS position while this page stays open.
 * Customers see the bus on a map in the app. Needs the browser's location permission (and HTTPS).
 */
export function LiveLocationButton({ tripId, onSent }: { tripId: number; onSent?: () => void }) {
  const { api } = useAuth();
  const [on, setOn] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const watch = useRef<number | null>(null);
  const last = useRef<number | null>(null);

  const stop = () => {
    if (watch.current !== null) navigator.geolocation?.clearWatch(watch.current);
    watch.current = null;
    last.current = null;
    setOn(false);
  };

  useEffect(() => stop, []); // stop sharing when the page closes

  const start = () => {
    if (!navigator.geolocation) { setMsg('This browser cannot share location.'); return; }
    setOn(true);
    setMsg('Waiting for GPS…');
    watch.current = navigator.geolocation.watchPosition(
      async (pos) => {
        const now = Date.now();
        if (!shouldSend(last.current, now)) return;
        last.current = now;
        try {
          await api.post(`/api/operator/trips/${tripId}/location`, { lat: pos.coords.latitude, lng: pos.coords.longitude });
          setMsg('Sent ' + new Date(now).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' }));
          onSent?.();
        } catch (e) {
          setMsg(errorText(e));
        }
      },
      (err) => { setMsg(err.code === err.PERMISSION_DENIED ? 'Location permission is off. Allow it in the browser.' : 'GPS not available: ' + err.message); stop(); },
      { enableHighAccuracy: true, maximumAge: 10000, timeout: 30000 },
    );
  };

  return (
    <span className="row" style={{ gap: 4, alignItems: 'center' }}>
      <button type="button" className={'btn btn-sm' + (on ? ' btn-primary' : '')} aria-pressed={on}
        title="Send this device's GPS position to customers every 20 seconds while this page is open"
        onClick={() => (on ? stop() : start())}>{on ? 'Stop live location' : 'Share live location'}</button>
      {msg && <span className="small muted" role="status">{msg}</span>}
    </span>
  );
}
