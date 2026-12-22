/**
 * Website texts that Super Admin can change in Admin > Website content (no rebuild needed).
 *
 * This file is the ONE place for the default texts: the customer website shows them until Admin saves a change,
 * and the Admin portal imports this same file (../../../customer-web/src/content/siteContent.ts) to show the
 * default, the editor and the preview. The backend stores only the changed texts (table site_content).
 * Keep this file free of imports so both apps can use it.
 *
 * Text format (simple, safe; no HTML):
 *   ## Heading            (add {#id} at the end for a link target: ## 1. Bus tickets {#bus})
 *   ### Small heading
 *   - list item           1. numbered item
 *   > highlighted box     ^ small grey note
 *   **bold**  [link text](/refund-policy or https://...)  {{token}} (see CONTENT_TOKENS)
 *   {{toc}} alone on a line: "On this page" links to the ## headings that have an {#id}
 *   {{refund_table}} alone on a line: the live cancellation table from Admin > cancellation rules
 * A blank line starts a new paragraph.
 */

export type ContentKind = 'text' | 'markdown' | 'items' | 'lines' | 'faq';

export interface ContentField {
  key: string;
  group: string;
  label: string;
  kind: ContentKind;
  /** Shown under the field in Admin. */
  hint?: string;
  /** For items/lines: how many entries the page uses (fixed positions, e.g. one per icon). */
  count?: number;
  default: string;
}

export interface FaqTopic { key: string; title: string; items: { q: string; a: string }[] }

/** Values filled in from Admin > Settings. Missing company details show as a marked "(to be added)" placeholder. */
export const CONTENT_TOKENS: { name: string; label: string }[] = [
  { name: 'legal_name', label: 'Business legal name (company.legal_name)' },
  { name: 'address', label: 'Registered address (company.address)' },
  { name: 'support_email', label: 'Support email (support.email)' },
  { name: 'support_phone', label: 'Support phone (support.phone)' },
  { name: 'support_hours', label: 'Support hours (support.hours)' },
  { name: 'refund_days', label: 'Refund working days (company.refund_days)' },
  { name: 'grievance_officer', label: 'Grievance officer (company.grievance_officer)' },
  { name: 'emergency_number', label: 'Emergency number (support.emergency_number)' },
];

export const INFO_PAGE_KEYS = ['about', 'contact', 'faq', 'terms', 'privacy', 'refund', 'delivery'] as const;
export type InfoPageKey = (typeof INFO_PAGE_KEYS)[number];

/** Date shown as "Last updated" on a policy page until Admin changes one of its texts. */
export const DEFAULT_UPDATED = '2026-12-21';

const DEFAULT_FAQ: FaqTopic[] = [
  {
    key: 'bus', title: 'Bus booking', items: [
      { q: 'How do I book a bus ticket?', a: 'Enter From, To and the date, pick a bus, choose seats on the seat map, add passenger names and pay. Your ticket with a QR code is in My trips, and you can share it as a PDF or on WhatsApp.' },
      { q: 'Do I need to print the ticket?', a: 'No. Show the QR code on your phone to the bus staff. One QR covers all seats of a booking.' },
      { q: 'Can a woman passenger sit next to another woman?', a: 'Yes. Add the passenger gender when you book; the seat map shows which booked seats are taken by women, so you can pick a seat that suits you.' },
      { q: 'Can I book for my family in one booking?', a: 'Yes. Pick several seats and add each passenger. You get one booking with one QR for all seats.' },
      { q: 'How do I see where my bus is now?', a: 'Open the booking in My trips. When the bus staff share the bus location, you see the bus on the map and can share the live link.' },
    ],
  },
  {
    key: 'refund', title: 'Cancel & refund', items: [
      { q: 'How do I cancel a bus ticket?', a: 'Open the booking in My trips and tap Cancel. You can cancel all seats or only some. The refund amount is shown before you confirm.' },
      { q: 'How much refund will I get?', a: 'It depends on how many hours are left before the bus starts. See the Cancellation & Refund Policy page for the current table.' },
      { q: 'What if the travels cancel the bus?', a: 'Every confirmed ticket gets a 100% refund automatically.' },
      { q: 'When will the money reach me?', a: 'Refunds go back to the same UPI, card or bank account. The policy page shows how many working days it usually takes.' },
    ],
  },
  {
    key: 'pay', title: 'Payments', items: [
      { q: 'Which payment methods can I use?', a: 'The methods shown on the payment screen, such as UPI, cards and net banking.' },
      { q: 'Money was taken but no ticket came. What do I do?', a: 'Wait a few minutes and check My trips. If there is still no ticket, raise a ticket in Help & support with the payment reference. A failed booking is refunded.' },
      { q: 'How do I use a coupon code?', a: 'Copy a code from Offers on the home page and enter it on the payment screen. The discount is shown before you pay.' },
    ],
  },
  {
    key: 'friendly', title: 'FriendlyRide', items: [
      { q: 'What is FriendlyRide?', a: 'Shared car seats between cities. A verified driver going your way offers seats; you book a seat and share the trip.' },
      { q: 'Is it safe?', a: 'Drivers are verified, you can see ratings, share your trip live with family and use SOS in the app.' },
    ],
  },
  {
    key: 'local', title: 'LocalRide', items: [
      { q: 'What is LocalRide?', a: 'Bike, Auto or Cab rides inside your city. You see the fare for all three before you book.' },
      { q: 'Is there a cancellation fee?', a: 'Cancelling is free until a driver accepts, and for a short time after that. Later, a small fee set for your city may apply; it goes to the driver who was on the way.' },
    ],
  },
  {
    key: 'account', title: 'Account', items: [
      { q: 'Do I need an account to search?', a: 'No. You can search and look around freely. Sign in only when you book.' },
      { q: 'Can I use the same account on the app and website?', a: 'Yes. One account works on the website and the Android app; your trips show on both.' },
    ],
  },
];

const lines = (...l: string[]) => l.join('\n');

export const SITE_CONTENT: ContentField[] = [
  // ------------------------------------------------------------------ Home page
  { key: 'home.hero.title', group: 'Home page', label: 'Big heading at the top', kind: 'text', default: 'Where are you going today?' },
  { key: 'home.hero.lead', group: 'Home page', label: 'Line under the heading, one per service (Bus, FriendlyRide, LocalRide)', kind: 'lines', count: 3,
    hint: 'Only the lines of services that are on in Admin > Cities are shown, joined with commas.',
    default: lines('Book intercity buses', 'share a car ride between cities', 'get a Bike, Auto or Cab across town') },
  { key: 'home.hero.guest_note', group: 'Home page', label: 'Extra line for visitors who are not signed in', kind: 'text', default: 'Look around freely — sign in only when you book.' },
  { key: 'home.local.cta', group: 'Home page', label: 'LocalRide tab of the search box (title | text)', kind: 'items', count: 1,
    default: 'Bike · Auto · Cab in your city | Pick your pickup and drop on the map, compare fares for all three, then book.' },
  { key: 'home.trust.items', group: 'Home page', label: 'Trust strip above "Why RideBooking" (title | text, 4 lines)', kind: 'items', count: 4,
    default: lines(
      'Verified travels | Every bus operator is approved before selling',
      'Live bus tracking | See where your bus is now',
      'Easy refunds | Cancel online, money back to source',
      'Help when needed | Support tickets and SOS in the app') },
  { key: 'home.services.text', group: 'Home page', label: 'Small line on the service tiles (Bus, FriendlyRide, LocalRide)', kind: 'lines', count: 3,
    default: lines('Bus tickets', 'Shared car seats', 'Bike · Auto · Cab') },
  { key: 'home.sections.titles', group: 'Home page', label: 'List headings (Recent searches, Popular bus routes, Bus offers)', kind: 'lines', count: 3,
    default: lines('Recent searches', 'Popular bus routes', 'Offers on BookTheBus') },
  { key: 'home.ads.titles', group: 'Home page', label: '"Offers near you" (ads row) heading and the line under it', kind: 'lines', count: 2,
    default: lines('Offers near you', 'Deals from shops and businesses near you') },
  { key: 'home.promote.card', group: 'Home page', label: '"Promote my business" strip (title | text)', kind: 'items', count: 1,
    hint: 'Shown under the ads. The button opens the Promote my business page.',
    default: 'Own a shop or business? Show your ad here. | Weekly or monthly plan. Upload a photo, pay by UPI, your ad goes live after a quick check.' },
  { key: 'home.promote.button', group: 'Home page', label: '"Promote my business" button', kind: 'text', default: 'Promote my business' },
  { key: 'home.help.title', group: 'Home page', label: 'Heading above the help cards (near the end of the page)', kind: 'text', default: 'Need help?' },
  { key: 'home.help.items', group: 'Home page', label: 'Help cards (Safety, Support, App, Create account; title | text)', kind: 'items', count: 4,
    default: lines(
      'Travel safely | Share your trip and use SOS in the mobile app. In an emergency call {{emergency_number}}.',
      'Help & support | Raise a ticket about a booking, payment or refund.',
      'Get the Android app | Free download. Book and track rides on your phone.',
      'Create a free account | Book, pay and see all your trips on web and mobile.') },
  { key: 'home.why.title', group: 'Home page', label: '"Why us" heading', kind: 'text', default: 'Why RideBooking?' },
  { key: 'home.why.subtitle', group: 'Home page', label: '"Why us" line under the heading', kind: 'text', default: 'Built for people travelling between villages, towns and cities' },
  { key: 'home.why.items', group: 'Home page', label: '"Why us" cards (title | text, 4 lines)', kind: 'items', count: 4,
    default: lines(
      'Any village to any city | Boarding points from mandals and villages, not only big bus stands.',
      'One ticket for the whole booking | One QR for all seats. Share it as a PDF or on WhatsApp.',
      'Safer travel for women | Passenger gender on the seat map, trip sharing and SOS in the app.',
      'Bus, car and local ride | Reach the bus stand with LocalRide, go far by bus or FriendlyRide.') },
  { key: 'home.why.operator', group: 'Home page', label: '"Own a bus?" card (title | text)', kind: 'items', count: 1,
    hint: 'Shown only when the operator portal address is set.',
    default: 'Own a bus? | Register your travels and sell seats on RideBooking' },
  { key: 'home.refund.title', group: 'Home page', label: 'Refund promise heading', kind: 'text', default: 'Our refund promise' },
  { key: 'home.refund.text', group: 'Home page', label: 'Refund promise text', kind: 'text',
    default: 'Cancel from **My trips** in two taps. Money goes back to the same UPI, card or bank. If the travels cancel the bus, you get a **100% refund**.' },
  { key: 'home.tracking.title', group: 'Home page', label: 'Live tracking heading', kind: 'text', default: 'Track your bus live' },
  { key: 'home.tracking.text', group: 'Home page', label: 'Live tracking text', kind: 'text', default: 'No more calling the driver. Open your ticket and see the bus moving on the map.' },
  { key: 'home.tracking.points', group: 'Home page', label: 'Live tracking points (one per line)', kind: 'lines',
    default: lines('Bus location shared by the bus staff\'s phone', 'Share the live link with family', 'Know when the bus is near your boarding point') },
  { key: 'home.download.title', group: 'Home page', label: 'Download app heading', kind: 'text', default: 'Get the RideBooking app' },
  { key: 'home.download.text', group: 'Home page', label: 'Download app text', kind: 'text',
    default: 'Book faster, get ride alerts, track your bus and keep tickets on your phone. Scan the QR with your phone camera or tap the button.' },
  { key: 'home.faq.title', group: 'Home page', label: 'FAQ heading on home', kind: 'text', default: 'Questions people ask' },
  { key: 'home.faq.subtitle', group: 'Home page', label: 'FAQ line under the heading', kind: 'text', default: 'Quick answers. Full list on the FAQ page.' },
  { key: 'home.cities.title', group: 'Home page', label: 'Heading of the city links at the bottom', kind: 'text', default: 'Bus tickets from popular cities' },

  // ------------------------------------------------------------------ Footer
  { key: 'footer.blurb', group: 'Footer', label: 'Text under the logo', kind: 'text',
    default: 'Bus tickets, shared car rides (FriendlyRide) and local Bike · Auto · Cab rides (LocalRide). One account on web and mobile.' },
  { key: 'footer.emergency', group: 'Footer', label: 'Emergency line', kind: 'text', default: 'In an emergency call {{emergency_number}}.' },

  // ------------------------------------------------------------------ About
  { key: 'booking.offer_sample', group: 'Bus booking page', label: 'Grey sample text inside the Offer code box', kind: 'text', default: 'Enter offer code' },
  { key: 'booking.points_label', group: 'Bus booking page', label: 'Reward points tick box', kind: 'text', default: 'Use my reward points' },
  { key: 'booking.fare_note', group: 'Bus booking page', label: 'Small note under the pay button', kind: 'text', default: 'Travel insurance is not offered yet.' },

  { key: 'promote.title', group: 'Promote my business', label: 'Page title', kind: 'text', default: 'Promote my business' },
  { key: 'promote.intro', group: 'Promote my business', label: 'Line under the title', kind: 'text',
    default: 'Show your shop to people booking buses and rides near you. Fill this, pay by UPI, and your ad shows on the RideBooking app and website after a quick check.' },
  { key: 'promote.fields', group: 'Promote my business', label: 'Form boxes: name | small help line under it', kind: 'items', count: 12,
    hint: 'Keep this order: photo, photo link, video, business name, contact phone, title, one line, tap, where to show, plan, start date, end date. The grey sample text inside Title and One line, and the example ad with its photo, are in Ad plans > settings (Example ad).',
    default: lines(
      '1. Ad photo | Wide photo of your shop or offer. 1200 × 600 looks best (JPG/PNG, max 2 MB).',
      '…or paste a photo link | Only if the photo is already online (starts with https://).',
      'Video (optional) | Plays without sound on the app and website; your photo shows until it loads.',
      'Business name | Only our team sees this.',
      'Contact phone | We call this number if there is a problem.',
      '2. Title | Big text on the ad. Shop name works best (max 60 letters).',
      '3. One line about your offer | Small text under the title (optional).',
      '4. When someone taps the ad, open',
      '5. Where to show | Only people near this city (50 km around) see your ad. All cities = everywhere.',
      '6. Choose plan',
      'Start date',
      'Ends on') },
  { key: 'promote.taps', group: 'Promote my business', label: 'Tap buttons: name | help line', kind: 'items', count: 5, hint: 'Keep this order: WhatsApp, Call, Website, Google Maps, Nothing.',
    default: lines(
      'WhatsApp | Customer taps the ad → WhatsApp chat with your shop opens.',
      'Call | Customer taps the ad → a phone call to you starts.',
      'Website link | Customer taps the ad → your website opens.',
      'Google Maps | Customer taps the ad → directions to your shop open.',
      'Nothing | The ad is only a picture.') },
  { key: 'promote.samples', group: 'Promote my business', label: 'Grey sample text inside the other boxes', kind: 'lines', count: 6,
    hint: 'Keep this order: photo link, YouTube link, WhatsApp number, call number, website, Google Maps.',
    default: lines('https://…/my-shop-photo.jpg', 'https://youtu.be/…', '10-digit WhatsApp number', '10-digit phone number', 'https://…', 'https://maps.app.goo.gl/…') },
  { key: 'promote.example.title', group: 'Promote my business', label: 'Heading above the example ad', kind: 'text', hint: 'The example ad itself (photo, title, one line) is in Ad plans > settings.', default: 'Example: how a good ad looks' },
  { key: 'promote.example.tips', group: 'Promote my business', label: 'Tips under the example ad (name | text)', kind: 'items', count: 4,
    hint: '{title}, {line} and {tap} are replaced with the example ad from Ad plans > settings.',
    default: lines(
      'Photo | a clear, wide photo of your shop or product (no small text on it).',
      'Title | your shop name and place, like “{title}”.',
      'One line | your offer, like “{line}”.',
      'Tap | {tap}, so customers can message you in one tap.') },
  { key: 'promote.pay_note', group: 'Promote my business', label: 'Note under the pay button', kind: 'text', default: 'Pay by UPI (PhonePe, Google Pay, Paytm…). If we reject the ad, the full money is returned.' },
  { key: 'promote.closed', group: 'Promote my business', label: 'Message when advertising is closed', kind: 'text', default: 'Advertising is closed right now. Please check again later.' },

  { key: 'page.about.title', group: 'About us', label: 'Page title', kind: 'text', default: 'About us' },
  { key: 'page.about.intro', group: 'About us', label: 'Line under the title', kind: 'text', default: 'One app for bus tickets, shared car rides and local rides.' },
  { key: 'page.about.body', group: 'About us', label: 'Page text', kind: 'markdown', default: lines(
    '## Who we are',
    '',
    'RideBooking is run by {{legal_name}}, from Pothavaram, Andhra Pradesh. We started RideBooking so that people in villages and small towns can book travel as easily as people in big cities.',
    '',
    '## What we offer',
    '',
    '- **BookTheBus**: bus tickets from approved private travels, with seat selection, boarding points from villages and mandals, one QR ticket per booking and live bus tracking.',
    '- **FriendlyRide**: shared car seats between cities with verified drivers.',
    '- **LocalRide**: Bike, Auto or Cab inside your city, with the fare shown before you book.',
    '',
    '## How we work',
    '',
    'RideBooking is a booking platform. Bus journeys are run by the bus operators (travels) listed on RideBooking, and rides by independent drivers. We check operators and drivers before they can take bookings, collect payments safely, send tickets and handle cancellations and refunds.',
    '',
    '## Work with us',
    '',
    '- Bus operators can register their travels and sell seats on RideBooking.',
    '- Drivers can join through the RideBooking app.',
    '- Shops and businesses can show offers to travellers.') },

  // ------------------------------------------------------------------ Contact
  { key: 'page.contact.title', group: 'Contact us', label: 'Page title', kind: 'text', default: 'Contact us' },
  { key: 'page.contact.intro', group: 'Contact us', label: 'Line under the title', kind: 'text', default: 'We are here to help with bookings, payments, refunds and safety.' },
  { key: 'page.contact.body', group: 'Contact us', label: 'Text under the contact cards', kind: 'markdown',
    hint: 'The cards (phone, email, office) come from Admin > System Configuration > COMPANY / SUPPORT.',
    default: lines(
      '> In an emergency during a trip, call **{{emergency_number}}** or use SOS in the app.',
      '',
      '## Grievance officer',
      '',
      '{{grievance_officer}}, {{support_email}}. We reply to complaints within 48 hours and try to resolve them within 30 days.') },

  // ------------------------------------------------------------------ FAQ
  { key: 'page.faq.title', group: 'FAQ', label: 'Page title', kind: 'text', default: 'Frequently asked questions' },
  { key: 'page.faq.intro', group: 'FAQ', label: 'Line under the title', kind: 'text', default: 'Quick answers about bookings, refunds, payments and rides.' },
  { key: 'faq.topics', group: 'FAQ', label: 'Topics and questions', kind: 'faq',
    hint: 'Topic codes bus, friendly and local are hidden when that service is off in Admin > Cities. Used on the FAQ page and the home page (first 5 per topic).',
    default: JSON.stringify(DEFAULT_FAQ) },

  // ------------------------------------------------------------------ Terms
  { key: 'page.terms.title', group: 'Terms & Conditions', label: 'Page title', kind: 'text', default: 'Terms & Conditions' },
  { key: 'page.terms.intro', group: 'Terms & Conditions', label: 'Line under the title', kind: 'text', default: 'The rules for using the RideBooking website and app.' },
  { key: 'page.terms.body', group: 'Terms & Conditions', label: 'Page text', kind: 'markdown', default: lines(
    'These terms are an agreement between you and {{legal_name}} ("RideBooking", "we"). By using the website or app you accept them.',
    '',
    '## 1. Our role',
    '',
    'RideBooking is a platform that connects travellers with bus operators (travels) and drivers. The journey is provided by the operator or driver. We are responsible for the booking, payment, ticket and refund process on RideBooking.',
    '',
    '## 2. Your account',
    '',
    '- Give your correct name and mobile number. Keep your password and OTP private.',
    '- You are responsible for bookings made from your account.',
    '- We may block accounts that misuse the service or break the law.',
    '',
    '## 3. Bookings and tickets',
    '',
    '- A booking is confirmed only after payment succeeds and a ticket is issued.',
    '- Passenger names and genders must be correct; staff may check ID at boarding.',
    '- Be at the boarding point on time. Bus times may change because of traffic or other reasons.',
    '',
    '## 4. Prices and payment',
    '',
    'Prices include the fare set by the operator or the fare rules of your city, plus any taxes and fees shown before payment. Payments are handled by our payment partner; we do not store your card details.',
    '',
    '## 5. Cancellations and refunds',
    '',
    'See the [Cancellation & Refund Policy](/refund-policy).',
    '',
    '## 6. Behaviour and safety',
    '',
    'Do not carry illegal or dangerous items. Treat drivers, staff and co-passengers with respect. Use SOS in the app in an emergency.',
    '',
    '## 7. Liability',
    '',
    'We are not liable for delays, accidents, loss of luggage or service problems caused by the operator or driver, but we will help you raise and follow up a complaint. Our liability for a booking is limited to the amount paid for it.',
    '',
    '## 8. Changes and law',
    '',
    'We may update these terms; the date above shows the latest version. These terms follow the laws of India. Disputes go to the courts where our registered office is: {{address}}.') },

  // ------------------------------------------------------------------ Privacy
  { key: 'page.privacy.title', group: 'Privacy Policy', label: 'Page title', kind: 'text', default: 'Privacy Policy' },
  { key: 'page.privacy.intro', group: 'Privacy Policy', label: 'Line under the title', kind: 'text', default: 'What data we collect, why, and the choices you have.' },
  { key: 'page.privacy.body', group: 'Privacy Policy', label: 'Page text', kind: 'markdown', default: lines(
    'This policy explains how {{legal_name}} collects and uses your personal data on the RideBooking website and app, following the Digital Personal Data Protection Act, 2023 and the IT Rules of India.',
    '',
    '## 1. What we collect',
    '',
    '- Account details: name, mobile number, email, gender (for seat rules), date of birth (for birthday offers) and language.',
    '- Trip details: bookings, passengers, pickup and drop places, and your location while you use rides or share a trip.',
    '- Payment details: payment reference and status. Card and UPI details are handled by our payment partner, not stored by us.',
    '- Device details: app version and a notification token, so we can send trip alerts.',
    '',
    '## 2. Why we use it',
    '',
    '- To make and manage bookings, tickets, rides and refunds.',
    '- To keep you safe: trip sharing, SOS and checking drivers and operators.',
    '- To send trip updates and, if you agree, offers.',
    '- To prevent fraud and follow the law.',
    '',
    '## 3. Who we share it with',
    '',
    '- The bus operator or driver of your trip (name, seat, pickup and contact needed for the trip).',
    '- Our payment partner, SMS and notification services, and cloud hosting.',
    '- Government authorities when the law requires it.',
    '',
    'We do not sell your personal data.',
    '',
    '## 4. How long we keep it',
    '',
    'We keep data while your account is active and as long as tax, accounting and legal rules require. Live location is used only during a trip.',
    '',
    '## 5. Your rights',
    '',
    'You can see and correct your details in My account, ask for a copy, withdraw consent for offers, or ask us to delete your account, by raising a ticket in Help & support.',
    '',
    '## 6. Security',
    '',
    'Data is sent over secure connections (HTTPS), passwords are stored hashed (nobody can read them), and staff see only what their role needs.',
    '',
    '## 7. Grievance officer',
    '',
    '{{grievance_officer}} · {{support_email}} · {{address}}') },

  // ------------------------------------------------------------------ Refund
  { key: 'page.refund.title', group: 'Cancellation & Refund', label: 'Page title', kind: 'text', default: 'Cancellation & Refund Policy' },
  { key: 'page.refund.intro', group: 'Cancellation & Refund', label: 'Line under the title', kind: 'text', default: 'How to cancel, how much you get back, and when the money reaches you.' },
  { key: 'page.refund.body', group: 'Cancellation & Refund', label: 'Page text', kind: 'markdown',
    hint: 'Keep {{refund_table}}: it shows the live refund % table from the cancellation rules.',
    default: lines(
      '{{toc}}',
      '',
      '## 1. Bus tickets {#bus}',
      '',
      'You can cancel a full booking or only some seats from **My trips** on the website or app. The refund depends on how many hours are left before the bus starts. A travels may set its own rules; if so, they are shown on the bus before you pay and they apply to that bus.',
      '',
      '{{refund_table}}',
      '',
      '^ The exact refund is shown before you confirm a cancellation. No-show (not boarding the bus) gets no refund.',
      '',
      '## 2. If the travels cancel the bus {#operator}',
      '',
      '> If the bus operator cancels the trip, every confirmed ticket gets a **100% refund** automatically, and you get a notification.',
      '',
      '## 3. FriendlyRide (shared car) {#friendly}',
      '',
      'Right now FriendlyRide seats are paid to the driver directly at the trip, so nothing is charged online and there is no refund to process. You can cancel your seat request from My trips before the trip. If the driver cancels, you get a notification.',
      '',
      '## 4. LocalRide (bike / auto / cab) {#local}',
      '',
      'Cancelling is free until a driver accepts, and for a short time after that. After the free time, a small fee set for your city may apply; it goes to the driver who was on the way and is added to your next ride.',
      '',
      '## 5. When will I get my money? {#time}',
      '',
      'Refunds go back to the same UPI, card or bank account you paid from, within **{{refund_days}} working days** after the cancellation. Your bank may take a little longer to show it.',
      '',
      '## 6. Failed payments',
      '',
      'If money was taken but the booking failed, the full amount is refunded automatically. If you do not see it, raise a ticket with the payment reference.') },

  // ------------------------------------------------------------------ Delivery
  { key: 'page.delivery.title', group: 'Service Delivery', label: 'Page title', kind: 'text', default: 'Service Delivery Policy' },
  { key: 'page.delivery.intro', group: 'Service Delivery', label: 'Line under the title', kind: 'text',
    default: 'RideBooking sells travel services, not physical goods. Here is how you receive what you book.' },
  { key: 'page.delivery.body', group: 'Service Delivery', label: 'Page text', kind: 'markdown', default: lines(
    '## 1. No physical shipping',
    '',
    'We do not ship any physical product. Everything you buy on RideBooking is a travel service delivered digitally.',
    '',
    '## 2. Bus tickets',
    '',
    'Your e-ticket with a QR code is issued right after payment succeeds. It appears in **My trips** on the website and app, and you can download it as a PDF or share it on WhatsApp. Show the QR to the bus staff when boarding.',
    '',
    '## 3. FriendlyRide and LocalRide',
    '',
    'The ride is confirmed in the app as soon as the driver accepts. You see the driver, vehicle and live location until the trip ends, and the receipt is in My trips.',
    '',
    '## 4. If you do not receive your ticket',
    '',
    'Check My trips after a few minutes. If there is still no ticket, raise a ticket in Help & support. If a booking failed after payment, the amount is refunded within {{refund_days}} working days.') },
];

export const CONTENT_BY_KEY: Record<string, ContentField> = Object.fromEntries(SITE_CONTENT.map((f) => [f.key, f]));

/** Keys whose change moves a page's "Last updated" date. */
export function pageKeys(page: InfoPageKey): string[] {
  return SITE_CONTENT.filter((f) => f.key.startsWith(`page.${page}.`) || (page === 'faq' && f.key === 'faq.topics')).map((f) => f.key);
}

// ======================================================================== lists

/** "title | text" lines. Fixed-count lists fall back to the default line for a missing or empty position. */
export function parseItems(value: string, field?: ContentField): { title: string; text: string }[] {
  const parse = (v: string) => v.split('\n').map((l) => l.trim()).filter(Boolean).map((l) => {
    const i = l.indexOf('|');
    return i < 0 ? { title: l, text: '' } : { title: l.slice(0, i).trim(), text: l.slice(i + 1).trim() };
  });
  const got = parse(value);
  if (!field?.count) return got;
  const def = parse(field.default);
  return def.slice(0, field.count).map((d, i) => (got[i] && got[i].title ? got[i] : d));
}

export function parseLines(value: string, field?: ContentField): string[] {
  const got = value.split('\n').map((l) => l.trim());
  if (!field?.count) return got.filter(Boolean);
  const def = field.default.split('\n').map((l) => l.trim());
  return def.slice(0, field.count).map((d, i) => got[i] || d);
}

/** FAQ topics from the stored JSON. Returns null (and the caller uses the default) when the text is not valid. */
export function parseFaq(value: string): FaqTopic[] | null {
  try {
    const data = JSON.parse(value) as unknown;
    if (!Array.isArray(data)) return null;
    const topics: FaqTopic[] = [];
    for (const t of data) {
      if (!t || typeof t !== 'object') return null;
      const o = t as Record<string, unknown>;
      if (typeof o.key !== 'string' || typeof o.title !== 'string' || !Array.isArray(o.items)) return null;
      const items = o.items.filter((it): it is { q: string; a: string } =>
        !!it && typeof (it as Record<string, unknown>).q === 'string' && typeof (it as Record<string, unknown>).a === 'string' && !!(it as { q: string }).q.trim());
      topics.push({ key: o.key, title: o.title, items });
    }
    return topics;
  } catch {
    return null;
  }
}

// ======================================================================== text format

export type Inline =
  | { t: 'text'; v: string }
  | { t: 'b'; c: Inline[] }
  | { t: 'link'; href: string; c: Inline[] }
  | { t: 'token'; name: string };

export type Block =
  | { t: 'h2'; id?: string; c: Inline[] }
  | { t: 'h3'; c: Inline[] }
  | { t: 'p'; c: Inline[] }
  | { t: 'note'; c: Inline[] }
  | { t: 'callout'; c: Inline[] }
  | { t: 'ul'; items: Inline[][] }
  | { t: 'ol'; items: Inline[][] }
  | { t: 'toc'; links: { id: string; text: string }[] }
  | { t: 'refund_table' };

/** Links may only go to a page of this site, a part of this page, the web (http/https), mail or phone. */
export function safeHref(href: string): string | null {
  const h = href.trim();
  if (/^\/(?!\/)/.test(h) || h.startsWith('#') || /^https?:\/\/[^\s]+$/i.test(h) || /^mailto:[^\s]+$/i.test(h) || /^tel:[+0-9 -]+$/i.test(h)) return h;
  return null;
}

/** **bold**, [text](link) and {{token}}. Anything else is plain text (no HTML is ever produced from the text). */
export function parseInline(src: string, allowBold = true): Inline[] {
  const out: Inline[] = [];
  const re = allowBold ? /\*\*(.+?)\*\*|\[([^\]]+)\]\(([^)\s]+)\)|\{\{\s*([a-z_]+)\s*\}\}/g : /\[([^\]]+)\]\(([^)\s]+)\)|\{\{\s*([a-z_]+)\s*\}\}/g;
  let last = 0;
  let m: RegExpExecArray | null;
  const push = (v: string) => { if (v) out.push({ t: 'text', v }); };
  while ((m = re.exec(src))) {
    push(src.slice(last, m.index));
    last = m.index + m[0].length;
    const [bold, linkText, href, token] = allowBold ? [m[1], m[2], m[3], m[4]] : [undefined, m[1], m[2], m[3]];
    if (bold !== undefined) out.push({ t: 'b', c: parseInline(bold, false) });
    else if (linkText !== undefined) {
      const safe = safeHref(href!);
      out.push(safe ? { t: 'link', href: safe, c: parseInline(linkText, false) } : { t: 'text', v: linkText });
    } else if (token !== undefined) {
      out.push(CONTENT_TOKENS.some((x) => x.name === token) ? { t: 'token', name: token } : { t: 'text', v: m[0] });
    }
  }
  push(src.slice(last));
  return out;
}

export function inlineText(c: Inline[]): string {
  return c.map((i) => (i.t === 'text' ? i.v : i.t === 'token' ? `{{${i.name}}}` : inlineText(i.c))).join('');
}

/** Parses the simple text format described at the top of this file into blocks. */
export function parseBlocks(src: string): Block[] {
  const blocks: Block[] = [];
  let para: string[] = [];
  let list: { t: 'ul' | 'ol'; items: Inline[][] } | null = null;
  const flush = () => {
    if (para.length) blocks.push({ t: 'p', c: parseInline(para.join(' ')) });
    para = [];
    if (list) blocks.push(list);
    list = null;
  };
  for (const raw of src.replace(/\r\n?/g, '\n').split('\n')) {
    const line = raw.trim();
    let m: RegExpMatchArray | null;
    if (!line) { flush(); continue; }
    if ((m = line.match(/^(-|\*|\d+\.)\s+(.*)$/))) {
      const kind = m[1] === '-' || m[1] === '*' ? 'ul' : 'ol';
      if (para.length || (list && list.t !== kind)) flush();
      if (!list) list = { t: kind, items: [] };
      list.items.push(parseInline(m[2]));
      continue;
    }
    const plain = !/^(#{2,3}\s|>|\^|\{\{\s*(toc|refund_table)\s*\}\}$)/.test(line);
    if (plain) {
      if (list) { blocks.push(list); list = null; }
      para.push(line);
      continue;
    }
    flush();
    if ((m = line.match(/^###\s+(.*)$/))) blocks.push({ t: 'h3', c: parseInline(m[1]) });
    else if ((m = line.match(/^##\s+(.*?)(?:\s*\{#([a-z0-9-]{1,40})\})?$/))) blocks.push(m[2] ? { t: 'h2', id: m[2], c: parseInline(m[1]) } : { t: 'h2', c: parseInline(m[1]) });
    else if ((m = line.match(/^>\s?(.*)$/))) blocks.push({ t: 'callout', c: parseInline(m[1]) });
    else if ((m = line.match(/^\^\s?(.*)$/))) blocks.push({ t: 'note', c: parseInline(m[1]) });
    else if (/^\{\{\s*toc\s*\}\}$/.test(line)) blocks.push({ t: 'toc', links: [] });
    else if (/^\{\{\s*refund_table\s*\}\}$/.test(line)) blocks.push({ t: 'refund_table' });
    else para.push(line);
  }
  flush();
  const links = blocks.flatMap((b) => (b.t === 'h2' && b.id ? [{ id: b.id, text: inlineText(b.c).replace(/^\d+\.\s*/, '') }] : []));
  return blocks.map((b) => (b.t === 'toc' ? { t: 'toc', links } : b));
}
