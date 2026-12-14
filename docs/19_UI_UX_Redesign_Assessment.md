# 19 — UI/UX Redesign: Current vs Proposed (12-Dec-2026)

Scope: Flutter mobile app (Customer + Driver), Operator web portal, Admin web portal (Super, City, Support).
Source of truth: the code in this repository. (The screenshots mentioned in the request were not available
to the assistant; the login, server settings, home and navigation screens were assessed from their source.)

## 1. What exists today (inventory)

**Mobile app** — 35 Dart files, ~6,900 lines. Material 3, `provider`, `flutter_map` (OpenStreetMap), `geolocator`,
English/Telugu/Hindi.

| Area | Screens | Notes |
|---|---|---|
| Entry | Splash, daily intro, Login (password / OTP segmented), Forgot password, Register, Server settings | Login is mandatory: no guest entry. |
| Navigation | Bottom bar: Home, Trips, Alerts, Profile (customer); Drive, Alerts, Profile (driver mode) | Driver mode is a manual switch any user can flip; it is not chosen from the user's role. |
| Customer home | Greeting row + 3 gradient service cards + safety card | Large cards, no search, no location, no map, no active trip, no upcoming trips, no offers. |
| BookTheBus | Search (from/to/date, recent, popular, offers), results, seat map, passengers, payment, my bookings, saved passengers, reward points | Complete flow; return date and operator comparison not in the app. |
| FriendlyRide | Search, trip detail, request seat, my requests; driver: offer trip, requests | Complete flow. |
| LocalRide | Map pick pickup/drop, estimate per vehicle, book, live status, rate | Complete flow. |
| Driver | Onboarding + documents, online/offline, offers accept/reject, current trip, earnings, subscriptions, FriendlyRide trips | Functional; visual hierarchy is plain lists. |
| Account | Profile, language, theme, accent colour, devices, payments history, support tickets, chatbot, SOS | Complete. |

**Web portals** — React + Vite; Admin has 25 sections filtered by role (Super/City/Support), Operator has fleet,
trips, pricing, passengers/boarding, staff, reports. Both use plain glyph icons (◧ ☺ ⛟) and a basic layout.

**Backend role security** — `/api/admin/**` admin roles only, `/api/operator/**` operator + Super Admin, method-level
`@PreAuthorize`, City Admin scoped by city, public registration creates CUSTOMER only. Verified by 71 passing tests.

## 2. Main problems found

1. **No guest access.** A new user must register before seeing anything (mandatory requirement not met).
2. **Home screen does not lead to an action.** Three big cards and empty space; no destination search, no pickup,
   no map, nothing about the user's current or upcoming trip.
3. **Driver mode is a manual toggle** shown to every customer, not driven by the DRIVER role.
4. **Login screen** is functional but plain: segmented control, no OTP timer, OTP and password mixed on one form,
   server settings icon competes with branding.
5. **Inconsistent states.** Some lists have empty/error states, others show bare text.
6. **Web portals** look like internal tools: glyph icons, little hierarchy, no portal identity per role.

## 3. Proposed design (what will be built)

**Visual identity.** Deep ink navy + one accent (user-selectable, default teal), warm off-white surfaces, 8-pt spacing,
16–24 px radii, soft layered shadows, bold geometric headings. A real logo mark (route line with two stops) on splash,
login and portal headers. Light and dark themes.

**Entry flow.** Splash → Welcome/Login:
- Brand header, short promise, mobile number field.
- *Continue with OTP* (primary) and *Use password instead*; separate OTP verification screen with 6 boxes,
  30-second resend timer, test-OTP hint in the Testing build.
- Forgot password, Create account (validated), and a clearly visible **Explore as guest**.
- Server address moves to a small "Server settings" link at the bottom (local builds only; hidden when an HTTPS server is built in).

**Guest mode.** No account is created. Guests get Home, all three services (search, fares, seat maps, carpool listings,
offers, popular routes) using public read-only endpoints. Booking, payment, My Trips, Alerts and account actions open a
**sign-in sheet**; after signing in the user returns to the same screen to continue (pending action kept).
New backend endpoints: `GET /api/public/friendlyride/search`, `POST /api/public/localride/estimate` (read-only, no
personal data, rate-limited like the rest).

**Role routing.** After login the backend roles decide: DRIVER → Driver dashboard (with a "Ride as customer" switch);
everyone else → Customer home. Operators and admins are pointed to their web portals; the customer app never offers
role choices. Non-drivers see "Become a driver" (existing onboarding) instead of a driver switch.

**Customer home.**
- Header: greeting, notification bell (badge), profile avatar.
- Map hero (OpenStreetMap) with current location; **"Where are you going?"** search card with pickup line.
- Service switcher: LocalRide (Bike/Auto/Cab), BookTheBus, FriendlyRide — compact tiles, not giant cards.
- Active ride / next trip card (when present), recent bus searches, popular routes, offers, safety + support row.

**My Trips / Alerts / Profile.** Consistent headers, filter chips, empty states with an action, pull-to-refresh.
Profile groups: account (personal info, saved passengers, payments, reward points), preferences (language, theme,
accent), help (support, safety), about, logout.

**Driver dashboard.** Large online/offline control, today's earnings strip, incoming request card with big
Accept/Reject, current trip stepper, quick links (earnings, documents, FriendlyRide, support).

**Web portals.** Shared refresh of both portals: SVG icon set, portal identity in the header ("Admin Portal — Super
Admin / City Admin: Hyderabad / Support"), clearer KPI tiles, consistent tables, filters and status badges.
All existing pages and permissions stay.

## 4. Delivery stages

| Stage | Content | Verification |
|---|---|---|
| A | Design system v2, logo, login/OTP/register/guest, role routing, public endpoints | Backend tests; Flutter analyze/test/APK (cloud) |
| B | New Customer home, My Trips, Alerts, Profile, sign-in sheet for protected actions | same |
| C | Driver dashboard redesign | same |
| D | Operator + Admin portal refresh | vitest + build |
| E | Smoke test on phone, docs, final APK | evidence in builds/reports |

Not in scope without approval: paid map tiles or SDKs (OpenStreetMap stays), real payment gateways, production
deployment.

## 5. Progress (12-Dec-2026)

| Stage | Status | Evidence |
|---|---|---|
| A | Code done. Public guest endpoints `GET /api/public/friendlyride/search`, `POST /api/public/localride/estimate`; guest mode (no account is created), sign-in sheet that returns to the same screen; role decides the start screen; new logo + splash; login with password/OTP tabs; OTP screen with 30 s resend; 2-step register with confirm password. | `PublicGuestAccessIT` passed on PostgreSQL 18 (public = 200, protected = 401 without token). Flutter widget tests added (guest flow, role routing). |
| B | Code done. Customer home (map hero, "Where are you going?", services, your trips, recent searches, popular routes, offers, help), guest prompts on My Trips / Alerts, alerts badge, regrouped Profile. | Flutter analyze/test/APK run in GitHub Actions (cannot run Flutter on this PC: Smart App Control). |
| C | Code done. Driver dashboard: big online/offline button, today strip (earnings, rides, rating), request card with countdown ring and 56 px Accept/Reject, trip stepper, 8 quick links incl. support. Same APIs as before. | same as B |
| D | Done. Both portals: SVG icon set (no new dependency), new logo, portal name by role (Super Admin / City Admin / Support Portal, Operator Portal), visual refresh, reduced-motion support. No page or permission removed. | admin vitest 29/29, operator 24/24, `tsc` clean, `vite build` OK. |
| E | Pending: cloud APK result, phone smoke test, final docs. | — |

Translations: all new strings in English, Telugu and Hindi.

### Web (12-Dec-2026)
| Surface | Who | Status |
|---|---|---|
| Customer website (`customer-web`) | Guests and customers | Built. 17 automated tests; booking flow checked live. |
| Driver | Drivers | Mobile app only (driver dashboard, stage C). The website sends drivers to the app. |
| Operator Portal (`operator-web`) | Bus operators | Existing portal, now fits phones and tablets. |
| Super Admin / City Admin / Support Portal (`admin-web`) | Admin roles | One portal; its name and menu follow the signed-in role. Fits phones and tablets. |

All four web apps and the mobile app use the same backend, database and login.
