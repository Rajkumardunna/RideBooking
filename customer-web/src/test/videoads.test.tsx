import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ApiClient } from '../lib/api';
import { BannerAds, HomeBanner, OffersRow } from '../ui/BannerAds';
import { adSound } from '../ui/adSound';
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

describe('speaker button on video ads', () => {
  const ios: { el: Element; cb: (e: unknown[]) => void }[] = [];
  class IO {
    constructor(private cb: (e: unknown[]) => void) {}
    observe(el: Element) { ios.push({ el, cb: this.cb }); }
    disconnect() {}
  }
  const show = (el: Element, on: boolean) => act(() => ios.filter((i) => i.el === el).forEach((i) => i.cb([{ isIntersecting: on, intersectionRatio: on ? 1 : 0 }])));
  const pub = vi.fn(async () => ({}));
  const api = { abs, pub } as unknown as ApiClient;
  const file = (id: number): HomeBanner => ({ id, title: `Ad ${id}`, imageUrl: '/p.jpg', service: 'ALL', linkUrl: 'https://shop.example/', videoType: 'FILE', videoUrl: FILE });
  const play = vi.spyOn(HTMLMediaElement.prototype, 'play');
  vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined);

  beforeEach(() => {
    ios.length = 0;
    pub.mockClear();
    adSound.reset();
    play.mockReset().mockResolvedValue(undefined);
    (globalThis as unknown as { IntersectionObserver: unknown }).IntersectionObserver = IO;
  });
  afterEach(() => { delete (globalThis as unknown as { IntersectionObserver?: unknown }).IntersectionObserver; });

  const page = (list: HomeBanner[]) => render(
    <MemoryRouter><div data-testid="top"><BannerAds api={api} banners={list} /></div><div data-testid="row"><OffersRow api={api} banners={list} /></div></MemoryRouter>);
  const media = (c: HTMLElement, where: string) => [...c.querySelectorAll(`[data-testid=${where}] .ad-media`)];

  it('turns sound on and off without opening the ad; a tap elsewhere opens it', () => {
    const { container } = page([file(1)]);
    expect(screen.queryByRole('button', { name: /sound/ })).toBeNull(); // nothing is playing yet
    const [top] = media(container, 'top');
    show(top, true);
    const video = top.querySelector('video')!;
    expect(video.muted).toBe(true);
    const on = screen.getByRole('button', { name: 'Turn sound on: Ad 1' });
    expect(on.closest('a')).toBeNull();
    fireEvent.click(on);
    expect(video.muted).toBe(false);
    fireEvent.click(screen.getByRole('button', { name: 'Turn sound off: Ad 1' }));
    expect(video.muted).toBe(true);
    expect(pub).not.toHaveBeenCalled();
    const link = top.closest('a')!;
    expect(link.getAttribute('href')).toBe('https://shop.example/');
    fireEvent.click(link);
    expect(pub).toHaveBeenCalledWith('POST', '/api/public/banners/1/click');
  });

  it('one ad is heard at a time; the next slide keeps the sound; silent off screen and behind another tab', () => {
    const { container } = page([file(1), file(2)]);
    const [t1, t2] = media(container, 'top');
    const [o1] = media(container, 'row');
    show(t1, true); show(o1, true);
    const muted = (el: Element) => el.querySelector('video')!.muted;
    fireEvent.click(screen.getAllByRole('button', { name: 'Turn sound on: Ad 1' })[0]);
    expect([muted(t1), muted(o1)]).toEqual([false, true]);
    show(t1, false); show(t2, true);
    expect([muted(t1), muted(t2), muted(o1)]).toEqual([true, false, true]);
    const hidden = vi.spyOn(document, 'hidden', 'get').mockReturnValue(true);
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(muted(t2)).toBe(true);
    hidden.mockRestore();
    act(() => { document.dispatchEvent(new Event('visibilitychange')); });
    expect(muted(t2)).toBe(false);
    show(t2, false);
    expect(muted(o1)).toBe(true); // the sound was chosen for the top banner, not for the offers
  });

  it('the browser refuses sound: the video goes on muted and the button says so', async () => {
    const { container } = page([file(1)]);
    const [top] = media(container, 'top');
    show(top, true);
    play.mockRejectedValueOnce(new DOMException('no tap yet', 'NotAllowedError'));
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Turn sound on: Ad 1' })); });
    expect(top.querySelector('video')!.muted).toBe(true);
    expect(screen.getByRole('button', { name: 'Turn sound on: Ad 1' })).toBeTruthy();
  });

  it('YouTube: the button sends unMute / mute to the player', () => {
    const { container } = page([{ ...file(3), videoType: 'YOUTUBE', videoUrl: 'https://youtu.be/dQw4w9WgXcQ', youtubeId: 'dQw4w9WgXcQ' }]);
    const [top] = media(container, 'top');
    show(top, true);
    const frame = top.querySelector('iframe')!;
    expect(frame.src).toContain('enablejsapi=1');
    const sent: string[] = [];
    vi.spyOn(frame.contentWindow!, 'postMessage').mockImplementation(((m: string, origin: string) => { expect(origin).toBe('https://www.youtube-nocookie.com'); sent.push(JSON.parse(m).func); }) as never);
    fireEvent.click(screen.getByRole('button', { name: 'Turn sound on: Ad 3' }));
    expect(sent).toEqual(['unMute', 'setVolume', 'playVideo']);
    fireEvent.click(screen.getByRole('button', { name: 'Turn sound off: Ad 3' }));
    expect(sent[sent.length - 1]).toBe('mute');
  });
});
