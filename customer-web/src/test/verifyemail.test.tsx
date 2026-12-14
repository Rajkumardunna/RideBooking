import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ApiClient, Storage } from '../lib/api';
import { AuthProvider } from '../lib/auth';
import { VerifyEmailPage } from '../pages/AccountPages';

function memStorage(): Storage {
  const m = new Map<string, string>();
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: (k) => void m.delete(k) };
}

describe('email verification link page', () => {
  it('sends the token from the link to the server and confirms', async () => {
    const calls: { url: string; body?: string }[] = [];
    const fetchFn = (async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body as string | undefined });
      return new Response(JSON.stringify(url.includes('/email/verify') ? { ok: true } : {}), { status: 200, headers: { 'Content-Type': 'application/json' } });
    }) as unknown as typeof fetch;
    const api = new ApiClient({ base: 'http://x', storageKey: 't', storage: memStorage(), fetchFn });
    render(<AuthProvider api={api}><MemoryRouter initialEntries={['/verify-email?token=tok123']}>
      <Routes><Route path="/verify-email" element={<VerifyEmailPage />} /></Routes></MemoryRouter></AuthProvider>);
    await userEvent.click(screen.getByRole('button', { name: 'Confirm my email' }));
    await waitFor(() => expect(screen.getByText(/Your email is verified/)).toBeInTheDocument());
    const v = calls.find((c) => c.url.endsWith('/api/auth/email/verify'))!;
    expect(JSON.parse(v.body!)).toEqual({ token: 'tok123' });
  });
});
