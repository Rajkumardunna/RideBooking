import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { visibleNav } from '../nav';
import { RingtonePage, ringtoneSound } from '../pages/RingtonePage';
import { ToastProvider } from '../ui/components';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}
// The files that really are in public/ringtones
const files = Object.keys(import.meta.glob('../../public/ringtones/*.mp3'));

describe('driver ringtone page', () => {
  it('only Super Admin sees it; every built-in ringtone has its sound', () => {
    const labels = (r: string) => visibleNav([r]).flatMap((g) => g.items.map((i) => i.label));
    expect(labels('SUPER_ADMIN')).toContain('Driver ringtone');
    expect(labels('CITY_ADMIN')).not.toContain('Driver ringtone');
    for (const tone of ['OLD_PHONE_BELL', 'DIGITAL_RING']) {
      expect(files).toContain('../../public' + ringtoneSound({ tone, name: tone, builtIn: true }, (p) => p));
    }
    expect(ringtoneSound({ tone: 'PHONE', name: '', builtIn: true }, (p) => p)).toBeNull();
  });

  it('upload, listen, use for drivers and delete', async () => {
    const s = memStorage();
    s.setItem('t.user', JSON.stringify({ id: 1, phone: '9000000001', fullName: 'Test', roles: ['SUPER_ADMIN'] }));
    let list = { current: 'OLD_PHONE_BELL', maxMb: 2, items: [
      { tone: 'OLD_PHONE_BELL', name: 'Old Phone Bell', builtIn: true }, { tone: 'DIGITAL_RING', name: 'Digital Ring', builtIn: true }] as object[] };
    const calls: string[] = [];
    const fetchFn = (async (url: string, init?: RequestInit) => {
      const path = String(url).replace('http://x', '');
      const method = init?.method ?? 'GET';
      if (path.startsWith('/api/admin/settings')) return new Response('[]', { status: 200 });
      if (method !== 'GET') calls.push(method + ' ' + path + (typeof init?.body === 'string' ? ' ' + init.body : ''));
      if (method === 'POST') list = { ...list, items: [...list.items, { tone: 'CUSTOM_4', id: 4, name: 'Nissy ring', builtIn: false, url: '/api/public/ringtones/a.mp3' }] };
      if (method === 'PUT') list = { ...list, current: 'CUSTOM_4' };
      return new Response(JSON.stringify(list), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: s, fetchFn });
    render(<ToastProvider><AuthProvider api={api}><RingtonePage /></AuthProvider></ToastProvider>);
    await screen.findByText('Old Phone Bell');
    expect(screen.getByText('Drivers hear this')).toBeInTheDocument();

    const pick = (size: number) => {
      const f = new File(['x'], 'Nissy ring.mp3', { type: 'audio/mpeg' });
      Object.defineProperty(f, 'size', { value: size });
      fireEvent.change(screen.getByLabelText('Upload ringtone', { selector: 'input' }), { target: { files: [f] } });
    };
    pick(3 * 1024 * 1024);
    expect(await screen.findByText(/too large \(max 2 MB\)/)).toBeInTheDocument();
    expect(calls).toHaveLength(0);
    pick(1000);
    expect(await screen.findByLabelText('Listen to Nissy ring')).toHaveAttribute('src', 'http://x/api/public/ringtones/a.mp3');
    expect(calls).toEqual(['POST /api/admin/ringtones?name=Nissy%20ring']);

    const row = screen.getByText('Nissy ring').closest('tr')!;
    fireEvent.click(within(row).getByRole('button', { name: 'Use for drivers' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/reason/i), { target: { value: 'Owner choice' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Use for drivers' }));
    await waitFor(() => expect(within(screen.getByText('Nissy ring').closest('tr')!).getByText('Drivers hear this')).toBeInTheDocument());
    expect(calls[1]).toBe('PUT /api/admin/ringtones/current {"tone":"CUSTOM_4","reason":"Owner choice"}');
    // In use: cannot be deleted
    expect(screen.queryByRole('button', { name: 'Delete' })).toBeNull();
  });
});
