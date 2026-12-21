import { createContext, Fragment, ReactNode, useContext, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Block, CONTENT_BY_KEY, DEFAULT_UPDATED, FaqTopic, Inline, InfoPageKey, pageKeys, parseBlocks, parseFaq, parseInline, parseItems, parseLines,
} from '../content/siteContent';
import { useAuth } from './auth';
import { CompanyField, companyFrom, tierRows } from './company';
import { Icon } from '../ui/Icon';

/**
 * Website texts changed by Super Admin (Admin > Website content), read from GET /api/public/site-content.
 * Until that answers, or for any text Admin has not changed, the default text from content/siteContent.ts is shown,
 * so the site never waits for or depends on this call.
 */
interface Stored { body: string; updatedAt?: string }
interface ContentState { items: Record<string, Stored> }

const Ctx = createContext<ContentState>({ items: {} });

export function SiteContentProvider({ children }: { children: ReactNode }) {
  const { api, user } = useAuth();
  const lang = (user?.preferredLanguage || 'en').toLowerCase();
  const [items, setItems] = useState<Record<string, Stored>>({});
  useEffect(() => {
    let live = true;
    api.pub<{ items?: Record<string, Stored> }>('GET', `/api/public/site-content?lang=${encodeURIComponent(lang)}`)
      .then((r) => { if (live && r && typeof r === 'object' && r.items && typeof r.items === 'object' && !Array.isArray(r.items)) setItems(r.items); })
      .catch(() => { /* defaults stay */ });
    return () => { live = false; };
  }, [api, lang]);
  return <Ctx.Provider value={{ items }}>{children}</Ctx.Provider>;
}

export interface SiteContent {
  /** The changed text, or the default. */
  text: (key: string) => string;
  items: (key: string) => { title: string; text: string }[];
  lines: (key: string) => string[];
  faq: () => FaqTopic[];
  /** Newest change date (YYYY-MM-DD) of a page's texts, or the date of the built-in text. */
  updated: (page: InfoPageKey) => string;
}

export function useSiteContent(): SiteContent {
  const { items } = useContext(Ctx);
  return useMemo(() => {
    const text = (key: string) => {
      const v = items[key]?.body;
      return typeof v === 'string' && v.trim() ? v : CONTENT_BY_KEY[key]?.default ?? '';
    };
    return {
      text,
      items: (key) => parseItems(text(key), CONTENT_BY_KEY[key]),
      lines: (key) => parseLines(text(key), CONTENT_BY_KEY[key]),
      faq: () => parseFaq(text('faq.topics')) ?? parseFaq(CONTENT_BY_KEY['faq.topics'].default)!,
      updated: (page) => pageKeys(page).map((k) => items[k]?.updatedAt?.slice(0, 10)).filter((d): d is string => !!d)
        .reduce((a, b) => (b > a ? b : a), DEFAULT_UPDATED),
    };
  }, [items]);
}

/** "2026-12-21" -> "21 Dec 2026". */
export function displayDate(iso: string): string {
  const d = new Date(iso + 'T00:00:00');
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** A business detail, or a highlighted placeholder when Admin has not set it yet. */
export function Detail({ f }: { f: CompanyField }) {
  return f.missing ? <mark className="ph" title="Set this in Admin > Settings">{f.value}</mark> : <>{f.value}</>;
}

function useTokens(): (name: string) => ReactNode {
  const { config } = useAuth();
  const c = companyFrom(config);
  return (name) => {
    switch (name) {
      case 'legal_name': return <Detail f={c.legalName} />;
      case 'address': return <Detail f={c.address} />;
      case 'support_email': return <Detail f={c.email} />;
      case 'support_phone': return <Detail f={c.phone} />;
      case 'support_hours': return <Detail f={c.hours} />;
      case 'grievance_officer': return <Detail f={c.grievanceOfficer} />;
      case 'refund_days': return c.refundDays;
      case 'emergency_number': return config.emergencyNumber ?? '112';
      default: return null;
    }
  };
}

function Inlines({ c, token }: { c: Inline[]; token: (n: string) => ReactNode }) {
  return (
    <>
      {c.map((i, k) => {
        if (i.t === 'text') return <Fragment key={k}>{i.v}</Fragment>;
        if (i.t === 'token') return <Fragment key={k}>{token(i.name)}</Fragment>;
        if (i.t === 'b') return <b key={k}><Inlines c={i.c} token={token} /></b>;
        const inner = <Inlines c={i.c} token={token} />;
        return i.href.startsWith('/') ? <Link key={k} to={i.href}>{inner}</Link>
          : i.href.startsWith('#') ? <a key={k} href={i.href}>{inner}</a>
          : <a key={k} href={i.href} rel="noopener noreferrer" target={i.href.startsWith('http') ? '_blank' : undefined}>{inner}</a>;
      })}
    </>
  );
}

/** One line of text with **bold**, links and {{tokens}} (no blocks). */
export function RichText({ text }: { text: string }) {
  const token = useTokens();
  return <Inlines c={parseInline(text)} token={token} />;
}

/** A page body in the simple text format. refundTable is drawn where {{refund_table}} stands. */
export function RichBlocks({ text, refundTable }: { text: string; refundTable?: ReactNode }) {
  const token = useTokens();
  const blocks: Block[] = parseBlocks(text);
  return (
    <>
      {blocks.map((b, k) => {
        switch (b.t) {
          case 'h2': return <h2 key={k} id={b.id}><Inlines c={b.c} token={token} /></h2>;
          case 'h3': return <h3 key={k}><Inlines c={b.c} token={token} /></h3>;
          case 'p': return <p key={k}><Inlines c={b.c} token={token} /></p>;
          case 'note': return <p key={k} className="muted small"><Inlines c={b.c} token={token} /></p>;
          case 'callout': return <div key={k} className="callout"><Icon name="shield" size={18} /><span><Inlines c={b.c} token={token} /></span></div>;
          case 'ul': return <ul key={k}>{b.items.map((it, j) => <li key={j}><Inlines c={it} token={token} /></li>)}</ul>;
          case 'ol': return <ol key={k}>{b.items.map((it, j) => <li key={j}><Inlines c={it} token={token} /></li>)}</ol>;
          case 'toc': return b.links.length ? <div key={k} className="toc"><b>On this page</b>{b.links.map((l) => <a key={l.id} href={`#${l.id}`}>{l.text}</a>)}</div> : null;
          case 'refund_table': return <Fragment key={k}>{refundTable ?? null}</Fragment>;
          default: return null;
        }
      })}
    </>
  );
}

/** The live cancellation table (Admin > cancellation rules), used by {{refund_table}}. */
export function RefundTable({ tiers }: { tiers: Parameters<typeof tierRows>[0] }) {
  const rows = tierRows(tiers);
  return (
    <table className="info-table">
      <thead><tr><th>Time before departure</th><th>Refund</th><th>Cancellation charge</th></tr></thead>
      <tbody>{rows.map((r) => <tr key={r.label}><td>{r.label}</td><td><b>{r.refundPercent}%</b></td><td>{100 - r.refundPercent}%</td></tr>)}</tbody>
    </table>
  );
}
