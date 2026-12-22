import { useSyncExternalStore } from 'react';

/**
 * Sound of video ads. Browsers only start a video by itself when it is muted, so every ad starts silent and the visitor
 * turns sound on with the speaker button. The choice is remembered until the page is closed or reloaded.
 * Only ONE ad is heard at a time: the one whose speaker was tapped or, once it has left the screen, the ad now playing
 * in the same place (the next slide of the top banner). The same ad can be in the top banner and in "Offers near you",
 * so an ad is known by place + id.
 */
export interface AdSpot { place: string; id: number }

let chosen: AdSpot | null = null;        // null = sound off
let playing: AdSpot[] = [];              // ads whose video is on screen now
let refused: string[] = [];              // the browser did not allow sound for these; they stay muted until tapped again
const listeners = new Set<() => void>();

const key = (s: AdSpot) => `${s.place}:${s.id}`;
const changed = () => listeners.forEach((l) => l());
const subscribe = (l: () => void) => { listeners.add(l); return () => { listeners.delete(l); }; };

function isPlaying(s: AdSpot): boolean { return playing.some((p) => key(p) === key(s)); }

function isHeard(s: AdSpot): boolean {
  if (!chosen || refused.includes(key(s)) || !isPlaying(s)) return false;
  const heard = isPlaying(chosen) ? chosen : playing.find((p) => p.place === chosen!.place);
  return !!heard && key(heard) === key(s);
}

export const adSound = {
  /** The ad's video came on screen (true) or left it (false). */
  setPlaying(s: AdSpot, on: boolean) {
    if (on === isPlaying(s)) return;
    playing = on ? [...playing, s] : playing.filter((p) => key(p) !== key(s));
    if (!on) refused = refused.filter((k) => k !== key(s));
    changed();
  },
  /** Speaker button. */
  toggle(s: AdSpot) {
    const off = isHeard(s);
    refused = refused.filter((k) => k !== key(s));
    chosen = off ? null : s;
    changed();
  },
  /** The browser refused to play this ad with sound (no tap on the page yet): show it as muted. */
  refuse(s: AdSpot) {
    if (refused.includes(key(s))) return;
    refused = [...refused, key(s)];
    changed();
  },
  reset() { chosen = null; playing = []; refused = []; changed(); },
};

export function useAdHeard(s?: AdSpot): boolean { return useSyncExternalStore(subscribe, () => !!s && isHeard(s)); }
function useAdPlaying(s: AdSpot): boolean { return useSyncExternalStore(subscribe, () => isPlaying(s)); }

/** Speaker button of a video ad. It sits next to the ad's link, not inside it, so a tap never opens the ad. */
export function AdSoundButton({ spot, title }: { spot: AdSpot; title: string }) {
  const playingNow = useAdPlaying(spot);
  const heard = useAdHeard(spot);
  if (!playingNow) return null;
  const label = `${heard ? 'Turn sound off' : 'Turn sound on'}: ${title}`;
  return (
    <button type="button" className="ad-sound" aria-label={label} title={heard ? 'Turn sound off' : 'Turn sound on'} onClick={() => adSound.toggle(spot)}>
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <path d="M11 5 6 9H3v6h3l5 4z" fill="currentColor" />
        {heard ? <path d="M15 9.5a3.5 3.5 0 0 1 0 5M17.8 7a7 7 0 0 1 0 10" /> : <path d="m16 9.5 5 5m0-5-5 5" />}
      </svg>
    </button>
  );
}
