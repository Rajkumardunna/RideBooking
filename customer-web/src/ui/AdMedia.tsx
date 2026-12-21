import { useEffect, useRef, useState } from 'react';

/** What an ad needs to show its picture and (optional) video. Server fields: videoType FILE | YOUTUBE, videoUrl, youtubeId. */
export interface AdMediaInfo { imageUrl: string; videoType?: string | null; videoUrl?: string | null; youtubeId?: string | null }

/** YouTube video id from a youtube.com / youtu.be link, or null (same rule as the server). */
export function youtubeId(url?: string | null): string | null {
  const m = /^https?:\/\/(?:www\.|m\.|music\.)?(?:youtube\.com\/(?:watch\?(?:[^\s#]*&)?v=|shorts\/|embed\/|live\/)|youtube-nocookie\.com\/embed\/|youtu\.be\/)([A-Za-z0-9_-]{11})(?:[?&#/]\S*)?$/i.exec((url ?? '').trim());
  return m ? m[1] : null;
}

/** Muted, looping YouTube player without controls (privacy-enhanced youtube-nocookie address). */
export function youtubeEmbed(id: string): string {
  return `https://www.youtube-nocookie.com/embed/${id}?autoplay=1&mute=1&loop=1&playlist=${id}&controls=0&playsinline=1&rel=0&modestbranding=1&disablekb=1&fs=0&iv_load_policy=3`;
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
 * The video loads only when at least half of the ad is on screen, plays without sound, loops, and pauses when the ad
 * scrolls or slides away. Uploaded files are cached by the browser for 7 days. YouTube is shown under a cover so a
 * tap still opens the ad's own link.
 */
export function AdMedia({ ad, abs, alt = '', eager = false }: { ad: AdMediaInfo; abs: (path: string) => string; alt?: string; eager?: boolean }) {
  const box = useRef<HTMLSpanElement>(null);
  const vid = useRef<HTMLVideoElement>(null);
  const [visible, setVisible] = useState(false);
  const [started, setStarted] = useState(false);
  const [failed, setFailed] = useState(false);
  const video = failed ? null : adVideo(ad);

  useEffect(() => {
    if (!video || photoOnly() || typeof IntersectionObserver === 'undefined' || !box.current) return;
    const io = new IntersectionObserver((entries) => {
      const on = entries.some((e) => e.isIntersecting && e.intersectionRatio >= 0.5);
      setVisible(on);
      if (on) setStarted(true);
    }, { threshold: [0, 0.5, 1] });
    io.observe(box.current);
    return () => io.disconnect();
  }, [video?.kind, video?.src]);

  useEffect(() => {
    const v = vid.current;
    if (!v) return;
    if (visible) void v.play?.()?.catch(() => undefined);
    else v.pause?.();
  }, [visible, started]);

  return (
    <span className={'ad-media' + (video ? ' has-video' : '')} ref={box}>
      <img src={abs(ad.imageUrl)} alt={alt} loading={eager ? 'eager' : 'lazy'} />
      {video?.kind === 'FILE' && started && (
        <video ref={vid} className="ad-video" src={abs(video.src)} poster={abs(ad.imageUrl)} muted loop playsInline autoPlay preload="none"
          aria-hidden="true" tabIndex={-1} onError={() => setFailed(true)} />
      )}
      {video?.kind === 'YOUTUBE' && started && visible && (
        <iframe className="ad-video" src={youtubeEmbed(video.src)} title={alt || 'Ad video'} tabIndex={-1} aria-hidden="true"
          allow="autoplay; encrypted-media; picture-in-picture" referrerPolicy="strict-origin-when-cross-origin" loading="lazy" />
      )}
      {video && <span className="ad-video-badge" aria-hidden="true">▶</span>}
    </span>
  );
}
