# 03 – Feature Implementation Report

Simple English. Last updated: 12-Dec-2026.

Status words:
- **COMPLETED** – built and proved by an automated test (log in `builds/reports/`).
- **IMPLEMENTED** – built and compiles, but no automated test yet.
- **PENDING** – not built yet.
- **BLOCKED** – cannot be finished without something from outside (account, licence, partner).

Detailed, feature-by-feature tables with the name of the test that proves each line are in the module documents:
`docs/modules/BookTheBus.md`, `Driver.md`, `LocalRide.md`, `FriendlyRide.md`, `Support_Safety_Languages.md`,
and for the apps `MobileApp.md` and `WebDashboards.md`.

## 1. Backend (server)

| Area | Status | Proof / note |
|---|---|---|
| Register, login, OTP, sessions, logout, password reset, account deletion | COMPLETED | AuthFlowIT (6 tests) |
| Six roles and permissions (Customer, Driver, Bus Operator, Super Admin, City Admin, Support Admin) | COMPLETED | PermissionsIT, DriverIT, BusBookingIT (operator isolation), SupportTicketIT, I18nIT |
| City Admin sees only assigned cities | COMPLETED | PermissionsIT, DriverIT, LocalRideIT |
| Admin settings with reason + audit log | COMPLETED | PermissionsIT, LocalRideIT (fare change audited) |
| Payments in testing (sandbox), idempotency, automatic refund | COMPLETED | BusBookingIT (happy path, failure, late payment refund) |
| Real payment provider (Razorpay etc.) | BLOCKED | Needs merchant account + KYC. Code path exists; without a provider the server answers `PAYMENT_PROVIDER_NOT_CONFIGURED` |
| BookTheBus: search, seat map, seat locks, booking, QR tickets, cancellation tiers, operator cancel, resale, waitlist, boarding scan, operator isolation, dynamic price freeze, ladies seats | COMPLETED | BusBookingIT (13 tests) |
| BookTheBus: offers, loyalty, corporate, ratings, analytics, live tracking, birthday discount (off by default) | IMPLEMENTED | No automated test yet |
| Travel insurance | BLOCKED | No authorised insurance partner |
| Driver onboarding, documents, separate vehicle approval | COMPLETED | DriverIT |
| Driver subscriptions (trial, admin grant, expiry blocks going online) | COMPLETED | DriverIT |
| Driver earnings ledger and settlements | COMPLETED | DriverIT, LocalRideIT |
| Driver bonuses, document-expiry job | IMPLEMENTED | No automated test yet |
| Bank payouts to drivers / operators | BLOCKED | Needs payout provider |
| LocalRide: fares, service area, matching, OTP start, cash, cancellation fees, ratings, share link | COMPLETED | LocalRideIT (6), FareCalculatorTest (8) |
| Road distance and ETA from a maps provider | BLOCKED | Needs maps API key; straight-line estimate used now |
| FriendlyRide: cost-share cap, trips, search, price negotiation, seat safety, ratings | COMPLETED | FriendlyRideIT (5) |
| FriendlyRide: driver/admin trip cancel, trip share | IMPLEMENTED | |
| Support tickets, chatbot (English/Telugu), SOS, trusted contacts, block/report | COMPLETED | SupportTicketIT, ChatbotIT, SafetyIT |
| Emergency response by a real control room | BLOCKED | Needs a staffed response operation. The app never promises guaranteed response |
| Languages and translations (English, Telugu, Hindi on; 19 more ready) | COMPLETED | I18nIT |
| Live updates (WebSocket) | IMPLEMENTED | Login check tested; message delivery to a real client not tested |
| Real SMS / e-mail / push | BLOCKED | Needs providers; testing writes messages to a log |
| Dashboard summary for admins | COMPLETED | AppConfigAndDashboardIT |

## 2. Mobile app (Flutter, Testing APK `com.ridebokking.test`)

MOBILE_STATUS

## 3. Web dashboards (Admin and Bus Operator)

Details: `docs/modules/WebDashboards.md`. Both apps: Vite 5 + React 18 + TypeScript (strict). Both show a TESTING badge.

| Area | Status | Proof / note |
|---|---|---|
| Admin dashboard: 25 sections (users, drivers, vehicles, operators, cities, areas, pricing, bookings/rides, SOS, tickets, chatbot, payments/refunds, settlements, subscriptions, bonuses, offers, insurance, languages, notifications, roles, audit, settings, reports) | IMPLEMENTED | Builds without errors (`admin-build.log`). UI unit tests 27/27 (`admin-checks.log`) cover the API client, role menus, reason dialogs, refund limits and form checks. Not yet clicked through against a running server. |
| Super Admin / City Admin / Support Admin menus by role | COMPLETED (UI filtering) | `ui.test.tsx`; the server checks again (backend PermissionsIT) |
| Operator dashboard: account, buses, visual seat-layout editor, routes, trips, prices, cancellation tiers, bookings, boarding QR scan, analytics, settlements, staff | IMPLEMENTED | Builds without errors (`operator-build.log`). UI unit tests 23/23 (`operator-checks.log`). Not yet clicked through against a running server. |
| Operator staff roles (owner, manager, booking staff, boarding staff) | COMPLETED (UI filtering) | `operator.test.tsx`; the server checks again (BusBookingIT operator isolation) |
| Small server gaps (admin list of all routes, operator edit route/trip, ride CSV reports, cross-trip resale list) | PENDING | Listed in `WebDashboards.md` section 7; pages show "Not available yet" |
| Insurance page | BLOCKED | Red banner; no authorised partner |

## 4. Not started / later

- Live APK (`com.ridebokking.app`) – **not built on purpose**, waits for your approval of the Testing APK.
- iOS build – needs a Mac with Xcode (not available on this PC).
- Load testing, penetration testing.
