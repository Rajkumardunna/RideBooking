import { render, screen } from '@testing-library/react';
import { useState } from 'react';
import { BANNER_VIDEO, bannerPayload } from '../pages/BannersPage';
import { videoKind } from '../pages/AdsPages';
import { FormFields, FormValues, youtubeId, validate } from '../ui/resource';

describe('video ads (admin)', () => {
  it('knows YouTube links and uploaded videos', () => {
    expect(youtubeId('https://youtu.be/dQw4w9WgXcQ?si=1')).toBe('dQw4w9WgXcQ');
    expect(youtubeId('https://www.youtube.com/watch?v=dQw4w9WgXcQ')).toBe('dQw4w9WgXcQ');
    expect(youtubeId('https://youtube.com/shorts/dQw4w9WgXcQ')).toBe('dQw4w9WgXcQ');
    expect(youtubeId('https://evil.com/watch?v=dQw4w9WgXcQ')).toBeNull();
    expect(BANNER_VIDEO.test('/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4')).toBe(true);
    expect(BANNER_VIDEO.test('https://youtu.be/dQw4w9WgXcQ')).toBe(true);
    expect(BANNER_VIDEO.test('https://vimeo.com/1')).toBe(false);
    expect(videoKind('https://youtu.be/dQw4w9WgXcQ')).toBe('YouTube');
    expect(videoKind('/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4')).toBe('Video file');
    expect(videoKind(null)).toBeNull();
  });

  it('payload sends an empty video to remove it', () => {
    expect(bannerPayload({ title: 'x' }, 'r').videoUrl).toBe('');
    expect(bannerPayload({ videoUrl: 'https://youtu.be/dQw4w9WgXcQ' }, 'r').videoUrl).toBe('https://youtu.be/dQw4w9WgXcQ');
  });

  it('video box: upload button, YouTube preview, remove, and bad links are refused', () => {
    const field = { name: 'videoUrl', label: 'Video (optional)', type: 'video' as const, pattern: BANNER_VIDEO, upload: async () => 'x', preview: (u: string) => u };
    function Host() {
      const [v, setV] = useState<FormValues>({ videoUrl: 'https://youtu.be/dQw4w9WgXcQ' });
      return <FormFields fields={[field]} values={v} setValues={setV} errors={{}} />;
    }
    render(<Host />);
    expect(screen.getByText('Upload video (MP4)')).toBeInTheDocument();
    expect(screen.getByAltText('YouTube video')).toHaveAttribute('src', 'https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg');
    screen.getByText('Remove video').click();
    expect(validate([field], { videoUrl: 'https://vimeo.com/1' }).videoUrl).toBeTruthy();
    expect(validate([field], { videoUrl: '' }).videoUrl).toBeUndefined();
  });
});
