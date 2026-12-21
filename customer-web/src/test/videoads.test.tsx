import { act, render } from '@testing-library/react';
import { AdMedia, adVideo, youtubeEmbed, youtubeId } from '../ui/AdMedia';
import { checkAdForm, emptyAdForm, editFormFromAd, videoProblem, MyAd, VideoRules } from '../pages/PromotePages';

const abs = (u: string) => (u.startsWith('/') ? 'https://api.x' + u : u);
const FILE = '/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4';
const rules: VideoRules = { enabled: true, upload: true, youtube: true, maxMb: 2, maxSeconds: 15 };

/** Fake IntersectionObserver: the test decides when the ad is on screen. */
let fire: (on: boolean) => void = () => undefined;
class FakeIO {
  constructor(cb: (e: { isIntersecting: boolean; intersectionRatio: number }[]) => void) { fire = (on) => cb([{ isIntersecting: on, intersectionRatio: on ? 1 : 0 }]); }
  observe() {}
  disconnect() {}
}

describe('video ads (website)', () => {
  beforeEach(() => { (globalThis as unknown as { IntersectionObserver: unknown }).IntersectionObserver = FakeIO; });
  afterEach(() => { delete (globalThis as unknown as { IntersectionObserver?: unknown }).IntersectionObserver; });

  it('reads YouTube links and builds a muted looping player address', () => {
    expect(youtubeId('https://youtu.be/dQw4w9WgXcQ?si=1')).toBe('dQw4w9WgXcQ');
    expect(youtubeId('https://evil.com/watch?v=dQw4w9WgXcQ')).toBeNull();
    const e = youtubeEmbed('dQw4w9WgXcQ');
    expect(e).toContain('youtube-nocookie.com/embed/dQw4w9WgXcQ');
    expect(e).toContain('mute=1');
    expect(e).toContain('loop=1&playlist=dQw4w9WgXcQ');
    expect(adVideo({ imageUrl: 'a', videoType: 'FILE', videoUrl: FILE })).toEqual({ kind: 'FILE', src: FILE });
    expect(adVideo({ imageUrl: 'a', videoType: 'YOUTUBE', videoUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', youtubeId: 'dQw4w9WgXcQ' })?.kind).toBe('YOUTUBE');
    expect(adVideo({ imageUrl: 'a', videoUrl: null })).toBeNull();
  });

  it('photo first; the video loads only when the ad is on screen', () => {
    const { container } = render(<AdMedia ad={{ imageUrl: '/p.jpg', videoType: 'FILE', videoUrl: FILE }} abs={abs} alt="Shop" />);
    expect(container.querySelector('img')?.getAttribute('src')).toBe('https://api.x/p.jpg');
    expect(container.querySelector('video')).toBeNull();
    act(() => fire(true));
    const v = container.querySelector('video')!;
    expect(v.getAttribute('src')).toBe('https://api.x' + FILE);
    expect(v.muted).toBe(true);
    expect(v.hasAttribute('loop')).toBe(true);
    expect(v.getAttribute('preload')).toBe('none');
  });

  it('YouTube shows only while on screen, under a cover so taps open the ad', () => {
    const { container } = render(<AdMedia ad={{ imageUrl: '/p.jpg', videoType: 'YOUTUBE', videoUrl: 'https://www.youtube.com/watch?v=dQw4w9WgXcQ', youtubeId: 'dQw4w9WgXcQ' }} abs={abs} />);
    expect(container.querySelector('iframe')).toBeNull();
    act(() => fire(true));
    expect(container.querySelector('iframe')?.getAttribute('src')).toContain('dQw4w9WgXcQ');
    act(() => fire(false));
    expect(container.querySelector('iframe')).toBeNull();
  });

  it('form: bad video links are refused; switches and plan rule explain why', () => {
    const f = { ...emptyAdForm('9876543210'), imageUrl: 'https://x/a.jpg', businessName: 'Shop', title: 'Shop', planId: '1' };
    expect(checkAdForm({ ...f, videoUrl: 'https://vimeo.com/1' }).videoUrl).toBeTruthy();
    expect(checkAdForm({ ...f, videoUrl: FILE }).videoUrl).toBeUndefined();
    expect(checkAdForm({ ...f, videoUrl: 'https://youtu.be/dQw4w9WgXcQ' }).videoUrl).toBeUndefined();
    expect(videoProblem('', rules, null)).toBeNull();
    expect(videoProblem(FILE, rules, { name: 'Weekly', videoAllowed: false })).toContain('photo only');
    expect(videoProblem(FILE, { ...rules, enabled: false }, null)).toContain('turned off');
    expect(videoProblem(FILE, { ...rules, upload: false }, null)).toContain('upload is turned off');
    expect(videoProblem('https://youtu.be/dQw4w9WgXcQ', { ...rules, youtube: false }, null)).toContain('YouTube');
    // A video the ad already has may stay
    expect(videoProblem(FILE, { ...rules, upload: false }, null, FILE)).toBeNull();
  });

  it('edit form keeps the ad video (or the waiting one)', () => {
    const a = { id: 1, ref: 'AD-1', status: 'LIVE', businessName: 'B', contactPhone: '9', title: 'T', imageUrl: 'https://x/a.jpg', videoUrl: FILE,
      linkType: 'NONE', planName: 'Weekly', days: 7, startDate: '2026-12-21', endDate: '2026-12-27', price: 1, gstAmount: 0, total: 1, paymentStatus: 'CONFIRMED',
      views: 0, taps: 0 } as MyAd;
    expect(editFormFromAd(a).videoUrl).toBe(FILE);
    expect(editFormFromAd({ ...a, pendingEdit: { title: 'T', imageUrl: 'https://x/a.jpg', linkType: 'NONE', videoUrl: 'https://youtu.be/dQw4w9WgXcQ' } }).videoUrl).toBe('https://youtu.be/dQw4w9WgXcQ');
  });
});
