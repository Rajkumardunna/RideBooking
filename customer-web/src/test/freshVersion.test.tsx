import { act, fireEvent, render, screen } from '@testing-library/react';
import { Link, MemoryRouter } from 'react-router-dom';
import { mainScript, useFreshVersion } from '../lib/freshVersion';

const page = (name: string) => `<html><head><script type="module" crossorigin src="/assets/${name}.js"></script></head></html>`;

function Site({ fetchFn, reload }: { fetchFn: typeof fetch; reload: () => void }) {
  useFreshVersion(fetchFn, reload);
  return <><Link to="/register">Create account</Link><Link to="/">Home</Link></>;
}

describe('a tab left open during a release', () => {
  let script: HTMLScriptElement;
  let now = 1_000_000;
  beforeEach(() => {
    sessionStorage.clear();
    script = document.createElement('script');
    script.type = 'text/plain';
    script.setAttribute('src', '/assets/index-old.js');
    document.head.appendChild(script);
    vi.spyOn(Date, 'now').mockImplementation(() => now);
  });
  afterEach(() => { script.remove(); vi.restoreAllMocks(); });

  const open = (answer: () => Promise<Response>) => {
    const reload = vi.fn();
    const fetchFn = vi.fn(answer) as unknown as typeof fetch;
    const { unmount } = render(<MemoryRouter><Site fetchFn={fetchFn} reload={reload} /></MemoryRouter>);
    return { reload, fetchFn, unmount };
  };
  const comeBack = async () => { now += 120_000; await act(async () => { fireEvent.focus(window); }); };

  it('reads the main script name', () => {
    expect(mainScript(page('index-abc'))).toBe('/assets/index-abc.js');
    expect(mainScript('<script type="module" src="/src/main.tsx"></script>')).toBeNull();
  });

  it('loads the new version on the next page, not while the customer is on a page, and only once', async () => {
    const { reload } = open(async () => new Response(page('index-new')));
    await comeBack();
    expect(reload).not.toHaveBeenCalled();
    fireEvent.click(screen.getByText('Create account'));
    expect(reload).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByText('Home'));
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('does nothing for the same version, a server error or no network', async () => {
    for (const answer of [async () => new Response(page('index-old')), async () => new Response('x', { status: 503 }), async () => { throw new Error('offline'); }]) {
      const { reload, fetchFn, unmount } = open(answer);
      await comeBack();
      expect(fetchFn).toHaveBeenCalledTimes(1);
      fireEvent.click(screen.getByText('Create account'));
      expect(reload).not.toHaveBeenCalled();
      unmount();
    }
  });
});
