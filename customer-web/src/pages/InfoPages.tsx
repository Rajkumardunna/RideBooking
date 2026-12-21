import { ReactNode, useState } from 'react';
import { Link, NavLink } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { Company, companyFrom } from '../lib/company';
import { useServices } from '../lib/data';
import { Detail, RefundTable, RichBlocks, displayDate, useSiteContent } from '../lib/siteContent';
import type { InfoPageKey } from '../content/siteContent';
import { Icon } from '../ui/Icon';
import { FaqList, faqFor, useRefundTiers } from './HomeSections';

/**
 * Company and policy pages linked from the footer: About, Contact, FAQ, Terms, Privacy, Cancellation & Refund,
 * Service delivery. Payment gateways check that these exist. Titles and texts come from Admin > Website content
 * (defaults in content/siteContent.ts); business details from Admin > Settings (see lib/company.ts). A detail
 * that is not set yet shows as a marked placeholder.
 */
export const INFO_PAGES = [
  { to: '/about', label: 'About us', group: 'Company' },
  { to: '/contact', label: 'Contact us', group: 'Company' },
  { to: '/faq', label: 'FAQ', group: 'Company' },
  { to: '/terms', label: 'Terms & Conditions', group: 'Policies' },
  { to: '/privacy', label: 'Privacy Policy', group: 'Policies' },
  { to: '/refund-policy', label: 'Cancellation & Refund', group: 'Policies' },
  { to: '/delivery-policy', label: 'Service Delivery', group: 'Policies' },
] as const;

function useCompany(): Company {
  const { config } = useAuth();
  return companyFrom(config);
}

export { Detail };

/** Page frame with the title, intro and (for policies) the "Last updated" date, all from Website content. */
function InfoLayout({ page, children, updated = true }: { page: InfoPageKey; children: ReactNode; updated?: boolean }) {
  const content = useSiteContent();
  const title = content.text(`page.${page}.title`);
  const intro = content.text(`page.${page}.intro`);
  return (
    <div className="container page info-page">
      <nav className="crumb" aria-label="Breadcrumb"><Link to="/">Home</Link> › <span>{title}</span></nav>
      <header className="info-hero">
        <h1>{title}</h1>
        <p>{intro}</p>
        {updated && <p className="small info-updated">Last updated: {displayDate(content.updated(page))}</p>}
      </header>
      <div className="info-grid">
        <nav className="info-side" aria-label="Company and policy pages">
          {(['Company', 'Policies'] as const).map((g) => (
            <div key={g} className="info-group">
              <div className="info-group-label">{g}</div>
              {INFO_PAGES.filter((p) => p.group === g).map((p) => <NavLink key={p.to} to={p.to}>{p.label}</NavLink>)}
            </div>
          ))}
        </nav>
        <article className="info-doc">{children}</article>
      </div>
    </div>
  );
}

function HelpBox({ text = 'Raise a ticket from Help & support with your booking number.', title = 'Need help?' }: { text?: string; title?: string }) {
  const { user } = useAuth();
  return (
    <div className="info-help">
      <div><b>{title}</b><div className="muted small">{text}</div></div>
      <Link className="btn btn-primary" to={user ? '/support' : '/login?next=%2Fsupport'}>Contact support</Link>
    </div>
  );
}

export function AboutPage() {
  const content = useSiteContent();
  return (
    <InfoLayout page="about" updated={false}>
      <RichBlocks text={content.text('page.about.body')} />
      <HelpBox title="Questions?" text="Write to us from Help & support, or see the Contact us page." />
    </InfoLayout>
  );
}

export function ContactPage() {
  const c = useCompany();
  const content = useSiteContent();
  return (
    <InfoLayout page="contact" updated={false}>
      <div className="contact-grid">
        <div className="contact-card"><Icon name="chat" size={22} /><b>Help & support</b><p className="muted small">Fastest way: raise a ticket about a booking, payment or refund. You get replies in the app and on the website.</p></div>
        <div className="contact-card"><Icon name="phone" size={22} /><b>Phone</b><p><Detail f={c.phone} /></p><p className="muted small"><Detail f={c.hours} /></p></div>
        <div className="contact-card"><Icon name="mail" size={22} /><b>Email</b><p>{c.email.missing ? <Detail f={c.email} /> : <a href={`mailto:${c.email.value}`}>{c.email.value}</a>}</p></div>
        <div className="contact-card"><Icon name="building" size={22} /><b>Registered office</b><p><Detail f={c.legalName} /></p><p className="muted small"><Detail f={c.address} /></p></div>
      </div>
      <RichBlocks text={content.text('page.contact.body')} />
      <HelpBox />
    </InfoLayout>
  );
}

export function FaqPage() {
  const [open, setOpen] = useState<Record<string, number>>({});
  const { api } = useAuth();
  const content = useSiteContent();
  const FAQ = faqFor(useServices(api), content.faq());
  return (
    <InfoLayout page="faq" updated={false}>
      <div className="toc"><b>Topics</b>{FAQ.map((f) => <a key={f.key} href={`#faq-${f.key}`}>{f.title}</a>)}</div>
      {FAQ.map((f) => (
        <section key={f.key} id={`faq-${f.key}`}>
          <h2>{f.title}</h2>
          <FaqList items={f.items} open={open[f.key] ?? -1} onOpen={(i) => setOpen({ ...open, [f.key]: i })} />
        </section>
      ))}
      <HelpBox title="Did not find your answer?" />
    </InfoLayout>
  );
}

export function RefundPolicyPage() {
  const tiers = useRefundTiers();
  const content = useSiteContent();
  return (
    <InfoLayout page="refund">
      <RichBlocks text={content.text('page.refund.body')} refundTable={<RefundTable tiers={tiers} />} />
      <HelpBox title="Refund not received?" />
    </InfoLayout>
  );
}

export function TermsPage() {
  const content = useSiteContent();
  return (
    <InfoLayout page="terms">
      <RichBlocks text={content.text('page.terms.body')} />
      <HelpBox title="Questions about these terms?" />
    </InfoLayout>
  );
}

export function PrivacyPage() {
  const content = useSiteContent();
  return (
    <InfoLayout page="privacy">
      <RichBlocks text={content.text('page.privacy.body')} />
      <HelpBox title="Privacy question?" />
    </InfoLayout>
  );
}

export function DeliveryPolicyPage() {
  const content = useSiteContent();
  return (
    <InfoLayout page="delivery">
      <RichBlocks text={content.text('page.delivery.body')} />
      <HelpBox />
    </InfoLayout>
  );
}
