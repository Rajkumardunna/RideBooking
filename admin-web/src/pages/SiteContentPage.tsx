import { Fragment, ReactNode, useMemo, useState } from 'react';
import {
  Block, CONTENT_TOKENS, ContentField, FaqTopic, Inline, SITE_CONTENT, parseBlocks, parseFaq, parseInline, parseItems, parseLines,
} from '../../../customer-web/src/content/siteContent';
import { useAuth, useCan } from '../lib/auth';
import { SUPER } from '../nav';
import { ActionButton } from '../ui/resource';
import type { Setting } from './SystemPages';
import { BoolBadge, ErrorState, LoadingState, PageHeader, ReasonDialog, SelectField, TextArea, TextField, dateTime, useAsync, useToast } from '../ui/components';

/**
 * Admin > Website content (Super Admin only): the texts of the customer website's home page, footer and the
 * About, Contact, FAQ, Terms, Privacy, Cancellation & Refund and Service Delivery pages.
 * The default texts and the list of editable texts come from the website itself
 * (customer-web/src/content/siteContent.ts), so this page always shows what the site shows today.
 * Only changed texts are saved (GET/PUT /api/admin/site-content, reason required, audit-logged).
 */
interface Stored { body: string; updatedAt?: string; updatedBy?: number }
interface AdminContent { lang: string; items: Record<string, Stored>; english: Record<string, Stored>; languages: { code: string; name: string; enabled: boolean }[] }

const GROUPS = Array.from(new Set(SITE_CONTENT.map((f) => f.group)));

const TOKEN_LABEL: Record<string, string> = Object.fromEntries(CONTENT_TOKENS.map((t) => [t.name, t.label.replace(/\s*\(.*\)$/, '')]));

export function SiteContentPage() {
  const { api } = useAuth();
  const canEdit = useCan(SUPER);
  const [lang, setLang] = useState('en');
  const [group, setGroup] = useState(GROUPS[0]);
  const [editing, setEditing] = useState<string | null>(null);
  const { data, error, loading, reload } = useAsync(() => api.get<AdminContent>(`/api/admin/site-content?lang=${encodeURIComponent(lang)}`), [lang]);
  const languages = (data?.languages ?? []).filter((l) => l.enabled || l.code === lang);
  const langOptions = [{ value: 'en', label: 'English' }, ...languages.filter((l) => l.code !== 'en').map((l) => ({ value: l.code, label: l.name }))];
  const fields = SITE_CONTENT.filter((f) => f.group === group);
  const changedIn = (g: string) => SITE_CONTENT.filter((f) => f.group === g && data?.items[f.key]).length;

  if (!canEdit) {
    return <><PageHeader title="Website content" /><div className="card card-pad">Only Super Admin can change website content.</div></>;
  }
  return (
    <>
      <PageHeader title="Website content"
        subtitle="Change the customer website's texts without a new build: home page, footer, Promote my business and the About, Contact, FAQ, Terms, Privacy, Refund and Delivery pages. Every change needs a reason and is audited. The site shows a change within about a minute." />
      <div className="card">
        <div className="card-head filters">
          <SelectField label="Language" value={lang} onChange={(v) => { setLang(v); setEditing(null); }} options={langOptions}
            hint={lang === 'en' ? 'English is shown when a language has no text of its own.' : 'Texts not changed for this language show in English.'} />
          <SelectField label="Section" value={group} onChange={(v) => { setGroup(v); setEditing(null); }}
            options={GROUPS.map((g) => ({ value: g, label: changedIn(g) ? `${g} (${changedIn(g)} changed)` : g }))} />
        </div>
      </div>
      {loading && !data ? <LoadingState /> : error ? <ErrorState error={error} onRetry={reload} /> : data && (
        <div className="stack mt">
          {group === 'Footer' && <DeveloperCreditCard />}
          {fields.map((f) => (
            <ContentCard key={f.key + lang} field={f} lang={lang} stored={data.items[f.key]} english={data.english[f.key]}
              open={editing === f.key} onOpen={() => setEditing(editing === f.key ? null : f.key)} onSaved={() => { setEditing(null); reload(); }} />
          ))}
        </div>
      )}
    </>
  );
}

const CREDIT_KEY = 'branding.developer_credit';

/**
 * The "Developed by" line. One text for the website footer, the app's About box and the staff portals, so it is a
 * setting (GET /api/public/app-config developerCredit) and not a website-only text.
 */
function DeveloperCreditCard() {
  const { api } = useAuth();
  const toast = useToast();
  const { data, error, loading, reload } = useAsync(() => api.get<Setting[]>('/api/admin/settings?category=BRANDING'), []);
  const [value, setValue] = useState<string | null>(null);
  const [ask, setAsk] = useState(false);
  if (error) return <ErrorState error={error} onRetry={reload} />;
  const saved = data?.find((s) => s.key === CREDIT_KEY);
  if (!saved) return loading ? <LoadingState /> : null;
  const on = data?.find((s) => s.key === `${CREDIT_KEY}.enabled`)?.value !== 'false';
  const text = value ?? saved.value;
  const clean = text.trim();
  const problem = !clean || clean === '-' ? 'Write the text. To hide the line, use the Turn off button.'
    : clean.length > 120 ? 'Text is too long (max 120 letters)'
    : /[<>]/.test(clean) ? 'Do not use < or >' : null;
  return (
    <section className="card" aria-label="Developed by line">
      <div className="card-head">
        <div><strong>"Developed by" line</strong> <BoolBadge value={on} yes="ON" no="OFF" />
          <div className="small muted">{on
            ? 'Shows in the website footer, the app (Profile > About) and the Admin and Operator portals. Same text in every language.'
            : 'Hidden on the website, the app and the portals.'}</div></div>
        <ActionButton danger={on} label={on ? 'Turn off' : 'Turn on'}
          description={on ? 'Hides the line on the website, the app and the portals. The text is kept.' : 'Shows the line again on the website, the app and the portals.'}
          run={(reason) => api.put(`/api/admin/settings/${CREDIT_KEY}.enabled`, { value: String(!on), reason })} onDone={reload} />
      </div>
      <div className="card-pad stack">
        <TextField label="Developed by text" value={text} onChange={setValue} error={problem ?? undefined} />
        <div><button className="btn btn-primary" disabled={!!problem || clean === saved.value} onClick={() => setAsk(true)}>Save text</button></div>
      </div>
      {ask && (
        <ReasonDialog title="Save &quot;Developed by&quot; line" description="The website, app and portals show it the next time they are opened or refreshed."
          onCancel={() => setAsk(false)}
          onConfirm={async (reason) => { await api.put(`/api/admin/settings/${CREDIT_KEY}`, { value: clean, reason }); toast('Developed by line saved'); setAsk(false); setValue(null); reload(); }} />
      )}
    </section>
  );
}

function ContentCard({ field, lang, stored, english, open, onOpen, onSaved }: {
  field: ContentField; lang: string; stored?: Stored; english?: Stored; open: boolean; onOpen: () => void; onSaved: () => void;
}) {
  const shown = stored?.body ?? (lang !== 'en' ? english?.body : undefined) ?? field.default;
  const status = stored ? <span className="badge badge-ok">Changed {dateTime(stored.updatedAt)}</span>
    : lang !== 'en' ? <span className="badge">Shows English{english ? ' (changed)' : ''}</span>
    : <span className="badge">Built-in text</span>;
  return (
    <section className="card" aria-label={field.label}>
      <div className="card-head">
        <div><strong>{field.label}</strong><div className="small muted mono">{field.key}</div></div>
        <div className="row">{status}<button className="btn btn-sm" onClick={onOpen} aria-expanded={open}>{open ? 'Close' : 'Edit'}</button></div>
      </div>
      {open ? <Editor field={field} lang={lang} start={shown} changed={!!stored} onSaved={onSaved} />
        : <div className="card-pad content-preview"><Preview field={field} value={shown} compact /></div>}
    </section>
  );
}

function Editor({ field, lang, start, changed, onSaved }: { field: ContentField; lang: string; start: string; changed: boolean; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [value, setValue] = useState(start);
  const [ask, setAsk] = useState<'save' | 'reset' | null>(null);
  const problem = check(field, value);
  const path = `/api/admin/site-content/${encodeURIComponent(field.key)}?lang=${encodeURIComponent(lang)}`;
  return (
    <div className="card-pad stack">
      {field.hint && <div className="small muted">{field.hint}</div>}
      <div className="grid grid-2">
        <div className="stack">
          {field.kind === 'faq' ? <FaqEditor value={value} onChange={setValue} />
            : field.kind === 'text' ? <TextField label="Text" value={value} onChange={setValue} error={problem ?? undefined} />
            : <TextArea label={field.kind === 'items' ? 'One per line: title | text' : field.kind === 'lines' ? 'One per line' : 'Text'}
                value={value} onChange={setValue} rows={field.kind === 'markdown' ? 18 : Math.max(3, (field.count ?? 3) + 1)} error={problem ?? undefined} />}
          {field.kind !== 'faq' && <FormatHelp kind={field.kind} />}
        </div>
        <div>
          <div className="small muted">Preview</div>
          <div className="content-preview preview-box"><Preview field={field} value={value} /></div>
        </div>
      </div>
      <div className="row">
        <button className="btn btn-primary" disabled={!!problem || value.trim() === start.trim()} onClick={() => setAsk('save')}>Save change</button>
        <button className="btn" onClick={() => setValue(field.default)} disabled={value === field.default}>Put built-in text in the box</button>
        {changed && <button className="btn btn-danger" onClick={() => setAsk('reset')}>Back to default</button>}
        {problem && <span className="small error-text">{problem}</span>}
      </div>
      {ask === 'save' && (
        <ReasonDialog title={`Save "${field.label}"`} description={`Language: ${lang}. The website shows it within about a minute.`}
          onCancel={() => setAsk(null)}
          onConfirm={async (reason) => { await api.put(path, { body: value, reason }); toast('Website text saved'); setAsk(null); onSaved(); }} />
      )}
      {ask === 'reset' && (
        <ReasonDialog title={`Back to default: "${field.label}"`} danger confirmLabel="Use default"
          description={lang === 'en' ? 'The website shows the built-in text again.' : 'The website shows the English text again for this language.'}
          onCancel={() => setAsk(null)}
          onConfirm={async (reason) => { await api.post(`/api/admin/site-content/${encodeURIComponent(field.key)}/reset?lang=${encodeURIComponent(lang)}`, { reason }); toast('Back to default'); setAsk(null); onSaved(); }} />
      )}
    </div>
  );
}

/** Same limits as the server, so mistakes show before saving. */
export function check(field: ContentField, value: string): string | null {
  if (!value.trim()) return 'Text is empty. Use "Back to default" to show the built-in text.';
  if (value.length > 30000) return 'Text is too long (max 30000 letters)';
  if (field.kind === 'faq') {
    const t = parseFaq(value);
    if (!t) return 'FAQ is not in the right format';
    if (t.some((x) => !/^[a-z0-9_-]{1,30}$/.test(x.key) || !x.title.trim())) return 'Each topic needs a code (a-z, 0-9) and a title';
    if (t.some((x) => x.items.some((q) => !q.q.trim() || !q.a.trim()))) return 'Each question needs a question and an answer';
  }
  if (field.kind === 'items' && field.count && parseItems(value).length > field.count) return `Only ${field.count} line(s) are used here`;
  if (field.kind === 'lines' && field.count && value.split('\n').filter((l) => l.trim()).length > field.count) return `Only ${field.count} line(s) are used here`;
  return null;
}

function FormatHelp({ kind }: { kind: ContentField['kind'] }) {
  return (
    <details className="small muted">
      <summary>How to write (bold, links, values from Settings)</summary>
      <ul>
        <li><span className="mono">**bold**</span> · <span className="mono">[link text](/refund-policy)</span> or a full https:// link</li>
        {kind === 'markdown' && <>
          <li><span className="mono">## Heading</span> (add <span className="mono">{'{#id}'}</span> at the end to link to it) · <span className="mono">### Small heading</span></li>
          <li><span className="mono">- item</span> for a list · <span className="mono">1. item</span> for a numbered list · empty line = new paragraph</li>
          <li><span className="mono">&gt; text</span> highlighted box · <span className="mono">^ text</span> small grey note</li>
          <li><span className="mono">{'{{toc}}'}</span> "On this page" links · <span className="mono">{'{{refund_table}}'}</span> live refund table</li>
        </>}
        <li>Values from Admin &gt; System Configuration: {CONTENT_TOKENS.map((t) => <Fragment key={t.name}><span className="mono">{`{{${t.name}}}`}</span> {TOKEN_LABEL[t.name]}; </Fragment>)}</li>
      </ul>
    </details>
  );
}

// ------------------------------------------------------------------ preview

function Inlines({ c }: { c: Inline[] }) {
  return <>{c.map((i, k) => i.t === 'text' ? <Fragment key={k}>{i.v}</Fragment>
    : i.t === 'token' ? <mark key={k} className="ph" title={`From Settings: {{${i.name}}}`}>{TOKEN_LABEL[i.name] ?? i.name}</mark>
    : i.t === 'b' ? <b key={k}><Inlines c={i.c} /></b>
    : <a key={k} href={i.href} onClick={(e) => e.preventDefault()} title={i.href}><Inlines c={i.c} /></a>)}</>;
}

function BlocksPreview({ blocks }: { blocks: Block[] }) {
  return <>{blocks.map((b, k): ReactNode => {
    switch (b.t) {
      case 'h2': return <h2 key={k}><Inlines c={b.c} /></h2>;
      case 'h3': return <h3 key={k}><Inlines c={b.c} /></h3>;
      case 'p': return <p key={k}><Inlines c={b.c} /></p>;
      case 'note': return <p key={k} className="small muted"><Inlines c={b.c} /></p>;
      case 'callout': return <div key={k} className="preview-callout"><Inlines c={b.c} /></div>;
      case 'ul': return <ul key={k}>{b.items.map((it, j) => <li key={j}><Inlines c={it} /></li>)}</ul>;
      case 'ol': return <ol key={k}>{b.items.map((it, j) => <li key={j}><Inlines c={it} /></li>)}</ol>;
      case 'toc': return <div key={k} className="preview-callout small"><b>On this page: </b>{b.links.map((l) => l.text).join(' · ') || '(no headings with {#id})'}</div>;
      case 'refund_table': return <div key={k} className="preview-callout small">[Live refund table from the cancellation rules]</div>;
      default: return null;
    }
  })}</>;
}

export function Preview({ field, value, compact }: { field: ContentField; value: string; compact?: boolean }) {
  const blocks = useMemo(() => (field.kind === 'markdown' ? parseBlocks(value) : []), [field.kind, value]);
  if (field.kind === 'markdown') return <BlocksPreview blocks={compact ? blocks.slice(0, 3) : blocks} />;
  if (field.kind === 'text') return <p><Inlines c={parseInline(value)} /></p>;
  if (field.kind === 'items') return <ul>{parseItems(value, field).map((it, i) => <li key={i}><b>{it.title}</b>{it.text && <> — <Inlines c={parseInline(it.text)} /></>}</li>)}</ul>;
  if (field.kind === 'lines') return <ul>{parseLines(value, field).map((l, i) => <li key={i}><Inlines c={parseInline(l)} /></li>)}</ul>;
  const topics = parseFaq(value);
  if (!topics) return <p className="error-text">FAQ is not in the right format</p>;
  return <>{topics.map((t) => (
    <div key={t.key}><h3>{t.title} <span className="small muted mono">({t.key})</span></h3>
      {!compact && <ul>{t.items.map((q, i) => <li key={i}><b>{q.q}</b><div className="small">{q.a}</div></li>)}</ul>}
      {compact && <div className="small muted">{t.items.length} questions</div>}
    </div>
  ))}</>;
}

// ------------------------------------------------------------------ FAQ editor

function FaqEditor({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const topics: FaqTopic[] = parseFaq(value) ?? [];
  const set = (t: FaqTopic[]) => onChange(JSON.stringify(t));
  const upd = (i: number, t: Partial<FaqTopic>) => set(topics.map((x, j) => (j === i ? { ...x, ...t } : x)));
  const move = <T,>(list: T[], i: number, d: number) => { const l = [...list]; const [x] = l.splice(i, 1); l.splice(Math.max(0, Math.min(l.length, i + d)), 0, x); return l; };
  return (
    <div className="stack">
      {topics.map((t, i) => (
        <fieldset key={i} className="faq-topic">
          <legend>Topic {i + 1}</legend>
          <div className="row">
            <TextField label="Title" value={t.title} onChange={(v) => upd(i, { title: v })} />
            <TextField label="Code" value={t.key} onChange={(v) => upd(i, { key: v.toLowerCase() })} hint="bus, friendly, local hide with their service" />
            <button className="btn btn-sm" aria-label={`Move topic ${i + 1} up`} disabled={i === 0} onClick={() => set(move(topics, i, -1))}>↑</button>
            <button className="btn btn-sm btn-danger" onClick={() => set(topics.filter((_, j) => j !== i))}>Remove topic</button>
          </div>
          {t.items.map((q, k) => (
            <div key={k} className="faq-q">
              <TextField label={`Question ${k + 1}`} value={q.q} onChange={(v) => upd(i, { items: t.items.map((x, j) => (j === k ? { ...x, q: v } : x)) })} />
              <TextArea label="Answer" rows={2} value={q.a} onChange={(v) => upd(i, { items: t.items.map((x, j) => (j === k ? { ...x, a: v } : x)) })} />
              <div className="row">
                <button className="btn btn-sm" aria-label={`Move question ${k + 1} up`} disabled={k === 0} onClick={() => upd(i, { items: move(t.items, k, -1) })}>↑</button>
                <button className="btn btn-sm" onClick={() => upd(i, { items: t.items.filter((_, j) => j !== k) })}>Remove question</button>
              </div>
            </div>
          ))}
          <button className="btn btn-sm" onClick={() => upd(i, { items: [...t.items, { q: '', a: '' }] })}>Add question</button>
        </fieldset>
      ))}
      <button className="btn" onClick={() => set([...topics, { key: `topic${topics.length + 1}`, title: '', items: [{ q: '', a: '' }] }])}>Add topic</button>
    </div>
  );
}
