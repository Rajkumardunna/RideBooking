import { useCallback, useEffect, useRef, useState } from 'react';
import { AdSpot, adSound, useAdHeard } from './adSound';

/** What an ad needs to show its picture and (optional) video. Server fields: videoType FILE | YOUTUBE, videoUrl, youtubeId. */
export interface AdMediaInfo { imageUrl: string; videoType?: string | null; videoUrl?: string | null; youtubeId?: string | null }

const YT_ORIGIN = 'https://www.youtube-nocookie.com';

/** YouTube video id from a youtube.com / youtu.be link, or null (same rule as the server). */
export function youtubeId(url?: string | null): string | null {
  const m = /^https?:\/\/(?:www\.|m\.|music\.)?(?:youtube\.com\/(?:watch\?(?:[^\s#]*&)?v=|shorts\/|embed\/|live\/)|youtube-nocookie\.com\/embed\/|youtu\.be\/)([A-Za-z0-9_-]{11})(?:[?&#/]\S*)?$/i.exec((url ?? '').trim());
  return m ? m[1] : null;
}

/** Muted, looping YouTube player without controls (privacy-enhanced youtube-nocookie address). enablejsapi lets the speaker button turn its sound on. */
export function youtubeEmbed(id: string): string {
  return `${YT_ORIGIN}/embed/${id}?autoplay=1&mute=1&loop=1&playlist=${id}&controls=0&playsinline=1&rel=0&modestbranding=1&disablekb=1&fs=0&iv_load_policy=3&enablejsapi=1&origin=${encodeURIComponent(window.location.origin)}`;
}

/** Video kind for an ad from the server fields (or from a link typed in the form). */
export function adVideo(a: AdMediaInfo): { kind: 'FILE' | 'YOUTUBE'; src: string } | null {
  if (!a.videoUrl) return null;
  const yt = a.youtubeId || youtubeId(a.videoUrl);
  if ((a.videoType === 'YOUTUBE' || !a.videoType) && yt) return { kind: 'YOUTUBE', src: yt };
  if ((a.videoType === 'FILE' || !a.videoType) && /\.mp4$/i.test(a.videoUrl)) return { kind: 'FILE', src: a.videoUrl };
  return null;
}

/** The person asked for less data or less movement: show only the photo. */
function photoOnly(): boolean {
  if (typeof window === 'undefined') return true;
  const conn = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection;
  if (conn?.saveData) return true;
  return !!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
}

/**
 * Ad picture with its video on top. The photo always shows first (and stays when the video cannot play).
 * The video loads only when at least half of the ad is on screen, starts without sound, loops, and pauses when the ad
 * scrolls or slides away or the visitor goes to another tab. With a `spot`, its AdSoundButton turns the sound on and off. Uploaded files are cached by the browser for 7 days. YouTube is shown under a cover so a
 * tap still opens the ad's own link.
 */
export function AdMedia({ ad, abs, alt = '', eager = false, spot }: { ad: AdMediaInfo; abs: (path: string) => string; alt?: string; eager?: boolean; spot?: AdSpot }) {
  const box = useRef<HTMLSpanElement>(null);
  const vid = useRef<HTMLVideoElement>(null);
  const frame = useRef<HTMLIFrameElement>(null);
  const [onScreen, setOnScreen] = useState(false);
  const [tabShown, setTabShown] = useState(() => !document.hidden);
  const [started, setStarted] = useState(false);
  const [failed, setFailed] = useState(false);
  const video = failed ? null : adVideo(ad);
  const visible = onScreen && tabShown;
  const heard = useAdHeard(spot);
  const place = spot?.place;
  const spotId = spot?.id;

  useEffect(() => {
    if (!video || photoOnly() || typeof IntersectionObserver === 'undefined' || !box.current) return;
    const io = new IntersectionObserver((entries) => {
      const on = entries.some((e) => e.isIntersecting && e.intersectionRatio >= 0.5);
      setOnScreen(on);
      if (on) setStarted(true);
    }, { threshold: [0, 0.5, 1] });
    io.observe(box.current);
    return () => io.disconnect();
  }, [video?.kind, video?.src]);

  // Another tab or app is in front (e.g. the ad's own link was opened): stop, so no sound plays behind it
  useEffect(() => {
    const onChange = () => setTabShown(!document.hidden);
    document.addEventListener('visibilitychange', onChange);
    return () => document.removeEventListener('visibilitychange', onChange);
  }, []);

  const playable = !!video && started && visible;
  useEffect(() => {
    if (!playable || place === undefined || spotId === undefined) return;
    const s = { place, id: spotId };
    adSound.setPlaying(s, true);
    return () => adSound.setPlaying(s, false);
  }, [playable, place, spotId]);

  useEffect(() => {
    const v = vid.current;
    if (!v) return;
    v.muted = !heard;
    if (!visible) { v.pause?.(); return; }
    void v.play?.()?.catch((e: unknown) => {
      // The browser wants a tap before sound: keep the video running without it
      if (!heard || (e as DOMException)?.name !== 'NotAllowedError') return;
      v.muted = true;
      if (place !== undefined && spotId !== undefined) adSound.refuse({ place, id: spotId });
    });
  }, [visible, started, heard, place, spotId]);

  // YouTube: the sound is switched with messages to its player (https://developers.google.com/youtube/iframe_api_reference)
  const tellYouTube = useCallback((func: string, args: unknown[] = []) => {
    frame.current?.contentWindow?.postMessage(JSON.stringify({ event: 'command', func, args }), YT_ORIGIN);
  }, []);
  const youtubeOn = video?.kind === 'YOUTUBE' && started && visible;
  useEffect(() => {
    if (!youtubeOn) return;
    const apply = () => {
      if (heard) { tellYouTube('unMute'); tellYouTube('setVolume', [100]); tellYouTube('playVideo'); } else tellYouTube('mute');
    };
    apply();
    const onMessage = (e: MessageEvent) => {
      if (e.origin !== YT_ORIGIN || !frame.current || e.source !== frame.current.contentWindow) return;
      let m: { event?: string; info?: { playerState?: number } | null };
      try { m = JSON.parse(String(e.data)); } catch { return; }
      if (m.event === 'onReady') apply();
      // Paused by the browser because of the sound (nobody can press pause here): go on without it
      if (heard && m.event === 'infoDelivery' && m.info?.playerState === 2) {
        tellYouTube('mute');
        tellYouTube('playVideo');
        if (place !== undefined && spotId !== undefined) adSound.refuse({ place, id: spotId });
      }
    };
    window.addEventListener('message', onMessage);
    return () => window.removeEventListener('message', onMessage);
  }, [youtubeOn, heard, place, spotId, tellYouTube]);

  return (
    <span className={'ad-media' + (video ? ' has-video' : '')} ref={box}>
      <img src={abs(ad.imageUrl)} alt={alt} loading={eager ? 'eager' : 'lazy'} />
      {video?.kind === 'FILE' && started && (
        <video ref={vid} className="ad-video" src={abs(video.src)} poster={abs(ad.imageUrl)} muted loop playsInline autoPlay preload="none"
          aria-hidden="true" tabIndex={-1} onError={() => setFailed(true)} />
      )}
      {youtubeOn && (
        <iframe ref={frame} className="ad-video" src={youtubeEmbed(video.src)}
          onLoad={() => frame.current?.contentWindow?.postMessage(JSON.stringify({ event: 'listening' }), YT_ORIGIN)} title={alt || 'Ad video'} tabIndex={-1} aria-hidden="true"
          allow="autoplay; encrypted-media; picture-in-picture" referrerPolicy="strict-origin-when-cross-origin" loading="lazy" />
      )}
      {video && !(spot && playable) && <span className="ad-video-badge" aria-hidden="true">▶</span>}
    </span>
  );
}
