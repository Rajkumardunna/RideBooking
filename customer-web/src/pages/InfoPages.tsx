import { ReactNode, useState } from 'react';
import { Link, NavLink } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { Company, CompanyField, companyFrom, tierRows } from '../lib/company';
import { useServices } from '../lib/data';
import { Icon } from '../ui/Icon';
import { FaqList, faqFor, useRefundTiers } from './HomeSections';

/**
 * Company and policy pages linked from the footer: About, Contact, FAQ, Terms, Privacy, Cancellation & Refund,
 * Service delivery. Payment gateways check that these exist. Business details come from Admin > Settings
 * (see lib/company.ts); a detail that is not set yet shows as a marked placeholder.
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

const UPDATED = '21 Dec 2026';

function useCompany(): Company {
  const { config } = useAuth();
  return companyFrom(config);
}

/** A business detail, or a highlighted placeholder when Admin has not set it yet. */
export function Detail({ f }: { f: CompanyField }) {
  return f.missing ? <mark className="ph" title="Set this in Admin > Settings">{f.value}</mark> : <>{f.value}</>;
}

function InfoLayout({ title, intro, children, updated = true }: { title: string; intro: string; children: ReactNode; updated?: boolean }) {
  return (
    <div className="container page info-page">
      <nav className="crumb" aria-label="Breadcrumb"><Link to="/">Home</Link> › <span>{title}</span></nav>
      <header className="info-hero">
        <h1>{title}</h1>
        <p>{intro}</p>
        {updated && <p className="small info-updated">Last updated: {UPDATED}</p>}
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
  const c = useCompany();
  return (
    <InfoLayout title="About us" intro="One app for bus tickets, shared car rides and local rides." updated={false}>
      <h2>Who we are</h2>
      <p>RideBooking is run by <Detail f={c.legalName} />, from Pothavaram, Andhra Pradesh. We started RideBooking so that people in villages and small towns can book travel as easily as people in big cities.</p>
      <h2>What we offer</h2>
      <ul>
        <li><b>BookTheBus</b>: bus tickets from approved private travels, with seat selection, boarding points from villages and mandals, one QR ticket per booking and live bus tracking.</li>
        <li><b>FriendlyRide</b>: shared car seats between cities with verified drivers.</li>
        <li><b>LocalRide</b>: Bike, Auto or Cab inside your city, with the fare shown before you book.</li>
      </ul>
      <h2>How we work</h2>
      <p>RideBooking is a booking platform. Bus journeys are run by the bus operators (travels) listed on RideBooking, and rides by independent drivers. We check operators and drivers before they can take bookings, collect payments safely, send tickets and handle cancellations and refunds.</p>
      <h2>Work with us</h2>
      <ul>
        <li>Bus operators can register their travels and sell seats on RideBooking.</li>
        <li>Drivers can join through the RideBooking app.</li>
        <li>Shops and businesses can show offers to travellers.</li>
      </ul>
      <HelpBox title="Questions?" text="Write to us from Help & support, or see the Contact us page." />
    </InfoLayout>
  );
}

export function ContactPage() {
  const c = useCompany();
  const { config } = useAuth();
  return (
    <InfoLayout title="Contact us" intro="We are here to help with bookings, payments, refunds and safety." updated={false}>
      <div className="contact-grid">
        <div className="contact-card"><Icon name="chat" size={22} /><b>Help & support</b><p className="muted small">Fastest way: raise a ticket about a booking, payment or refund. You get replies in the app and on the website.</p></div>
        <div className="contact-card"><Icon name="phone" size={22} /><b>Phone</b><p><Detail f={c.phone} /></p><p className="muted small"><Detail f={c.hours} /></p></div>
        <div className="contact-card"><Icon name="mail" size={22} /><b>Email</b><p>{c.email.missing ? <Detail f={c.email} /> : <a href={`mailto:${c.email.value}`}>{c.email.value}</a>}</p></div>
        <div className="contact-card"><Icon name="building" size={22} /><b>Registered office</b><p><Detail f={c.legalName} /></p><p className="muted small"><Detail f={c.address} /></p></div>
      </div>
      <div className="callout"><Icon name="alert" size={18} /><span>In an emergency during a trip, call <b>{config.emergencyNumber ?? '112'}</b> or use SOS in the app.</span></div>
      <h2>Grievance officer</h2>
      <p><Detail f={c.grievanceOfficer} />, <Detail f={c.email} />. We reply to complaints within 48 hours and try to resolve them within 30 days.</p>
      <HelpBox />
    </InfoLayout>
  );
}

export function FaqPage() {
  const [open, setOpen] = useState<Record<string, number>>({});
  const { api } = useAuth();
  const FAQ = faqFor(useServices(api));
  return (
    <InfoLayout title="Frequently asked questions" intro="Quick answers about bookings, refunds, payments and rides." updated={false}>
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
  const c = useCompany();
  const rows = tierRows(useRefundTiers());
  return (
    <InfoLayout title="Cancellation & Refund Policy" intro="How to cancel, how much you get back, and when the money reaches you.">
      <div className="toc"><b>On this page</b><a href="#bus">Bus tickets</a><a href="#operator">If travels cancel</a><a href="#friendly">FriendlyRide</a><a href="#local">LocalRide</a><a href="#time">Refund time</a></div>
      <h2 id="bus">1. Bus tickets</h2>
      <p>You can cancel a full booking or only some seats from <b>My trips</b> on the website or app. The refund depends on how many hours are left before the bus starts. A travels may set its own rules; if so, they are shown on the bus before you pay and they apply to that bus.</p>
      <table className="info-table">
        <thead><tr><th>Time before departure</th><th>Refund</th><th>Cancellation charge</th></tr></thead>
        <tbody>{rows.map((r) => <tr key={r.label}><td>{r.label}</td><td><b>{r.refundPercent}%</b></td><td>{100 - r.refundPercent}%</td></tr>)}</tbody>
      </table>
      <p className="muted small">The exact refund is shown before you confirm a cancellation. No-show (not boarding the bus) gets no refund.</p>
      <h2 id="operator">2. If the travels cancel the bus</h2>
      <div className="callout"><Icon name="shield" size={18} /><span>If the bus operator cancels the trip, every confirmed ticket gets a <b>100% refund</b> automatically, and you get a notification.</span></div>
      <h2 id="friendly">3. FriendlyRide (shared car)</h2>
      <p>Right now FriendlyRide seats are paid to the driver directly at the trip, so nothing is charged online and there is no refund to process. You can cancel your seat request from My trips before the trip. If the driver cancels, you get a notification.</p>
      <h2 id="local">4. LocalRide (bike / auto / cab)</h2>
      <p>Cancelling is free until a driver accepts, and for a short time after that. After the free time, a small fee set for your city may apply; it goes to the driver who was on the way and is added to your next ride.</p>
      <h2 id="time">5. When will I get my money?</h2>
      <p>Refunds go back to the same UPI, card or bank account you paid from, within <b>{c.refundDays} working days</b> after the cancellation. Your bank may take a little longer to show it.</p>
      <h2>6. Failed payments</h2>
      <p>If money was taken but the booking failed, the full amount is refunded automatically. If you do not see it, raise a ticket with the payment reference.</p>
      <HelpBox title="Refund not received?" />
    </InfoLayout>
  );
}

export function TermsPage() {
  const c = useCompany();
  return (
    <InfoLayout title="Terms & Conditions" intro="The rules for using the RideBooking website and app.">
      <p>These terms are an agreement between you and <Detail f={c.legalName} /> ("RideBooking", "we"). By using the website or app you accept them.</p>
      <h2>1. Our role</h2>
      <p>RideBooking is a platform that connects travellers with bus operators (travels) and drivers. The journey is provided by the operator or driver. We are responsible for the booking, payment, ticket and refund process on RideBooking.</p>
      <h2>2. Your account</h2>
      <ul><li>Give your correct name and mobile number. Keep your password and OTP private.</li><li>You are responsible for bookings made from your account.</li><li>We may block accounts that misuse the service or break the law.</li></ul>
      <h2>3. Bookings and tickets</h2>
      <ul><li>A booking is confirmed only after payment succeeds and a ticket is issued.</li><li>Passenger names and genders must be correct; staff may check ID at boarding.</li><li>Be at the boarding point on time. Bus times may change because of traffic or other reasons.</li></ul>
      <h2>4. Prices and payment</h2>
      <p>Prices include the fare set by the operator or the fare rules of your city, plus any taxes and fees shown before payment. Payments are handled by our payment partner; we do not store your card details.</p>
      <h2>5. Cancellations and refunds</h2>
      <p>See the <Link to="/refund-policy">Cancellation & Refund Policy</Link>.</p>
      <h2>6. Behaviour and safety</h2>
      <p>Do not carry illegal or dangerous items. Treat drivers, staff and co-passengers with respect. Use SOS in the app in an emergency.</p>
      <h2>7. Liability</h2>
      <p>We are not liable for delays, accidents, loss of luggage or service problems caused by the operator or driver, but we will help you raise and follow up a complaint. Our liability for a booking is limited to the amount paid for it.</p>
      <h2>8. Changes and law</h2>
      <p>We may update these terms; the date above shows the latest version. These terms follow the laws of India. Disputes go to the courts where our registered office is: <Detail f={c.address} />.</p>
      <HelpBox title="Questions about these terms?" />
    </InfoLayout>
  );
}

export function PrivacyPage() {
  const c = useCompany();
  return (
    <InfoLayout title="Privacy Policy" intro="What data we collect, why, and the choices you have.">
      <p>This policy explains how <Detail f={c.legalName} /> collects and uses your personal data on the RideBooking website and app, following the Digital Personal Data Protection Act, 2023 and the IT Rules of India.</p>
      <h2>1. What we collect</h2>
      <ul>
        <li>Account details: name, mobile number, email, gender (for seat rules) and language.</li>
        <li>Trip details: bookings, passengers, pickup and drop places, and your location while you use rides or share a trip.</li>
        <li>Payment details: payment reference and status. Card and UPI details are handled by our payment partner, not stored by us.</li>
        <li>Device details: app version and a notification token, so we can send trip alerts.</li>
      </ul>
      <h2>2. Why we use it</h2>
      <ul><li>To make and manage bookings, tickets, rides and refunds.</li><li>To keep you safe: trip sharing, SOS and checking drivers and operators.</li><li>To send trip updates and, if you agree, offers.</li><li>To prevent fraud and follow the law.</li></ul>
      <h2>3. Who we share it with</h2>
      <ul><li>The bus operator or driver of your trip (name, seat, pickup and contact needed for the trip).</li><li>Our payment partner, SMS and notification services, and cloud hosting.</li><li>Government authorities when the law requires it.</li></ul>
      <p>We do not sell your personal data.</p>
      <h2>4. How long we keep it</h2>
      <p>We keep data while your account is active and as long as tax, accounting and legal rules require. Live location is used only during a trip.</p>
      <h2>5. Your rights</h2>
      <p>You can see and correct your details in My account, ask for a copy, withdraw consent for offers, or ask us to delete your account, by raising a ticket in Help & support.</p>
      <h2>6. Security</h2>
      <p>Data is sent over secure connections (HTTPS), passwords are stored hashed (nobody can read them), and staff see only what their role needs.</p>
      <h2>7. Grievance officer</h2>
      <p><Detail f={c.grievanceOfficer} /> · <Detail f={c.email} /> · <Detail f={c.address} /></p>
      <HelpBox title="Privacy question?" />
    </InfoLayout>
  );
}

export function DeliveryPolicyPage() {
  const c = useCompany();
  return (
    <InfoLayout title="Service Delivery Policy" intro="RideBooking sells travel services, not physical goods. Here is how you receive what you book.">
      <h2>1. No physical shipping</h2>
      <p>We do not ship any physical product. Everything you buy on RideBooking is a travel service delivered digitally.</p>
      <h2>2. Bus tickets</h2>
      <p>Your e-ticket with a QR code is issued right after payment succeeds. It appears in <b>My trips</b> on the website and app, and you can download it as a PDF or share it on WhatsApp. Show the QR to the bus staff when boarding.</p>
      <h2>3. FriendlyRide and LocalRide</h2>
      <p>The ride is confirmed in the app as soon as the driver accepts. You see the driver, vehicle and live location until the trip ends, and the receipt is in My trips.</p>
      <h2>4. If you do not receive your ticket</h2>
      <p>Check My trips after a few minutes. If there is still no ticket, raise a ticket in Help & support. If a booking failed after payment, the amount is refunded within {c.refundDays} working days.</p>
      <HelpBox />
    </InfoLayout>
  );
}
