---
title: Technical Architecture, Database and API Guide
subtitle: Components, modules, security, the 70 database tables and all 305 API endpoints
guide: 13
---

# 1. Purpose and who uses it

For developers and technical administrators. It describes how RideBokking is built, how data moves and every API endpoint with the roles allowed.
More detail: `docs/04_Technical_Architecture.md`, `docs/05_Database_Documentation.md`, `docs/06_API_Documentation.md` (generated from code by
`scripts/docs-pdf/api-doc.js`), `docs/12_Security_Documentation.md`.

| Item | Value |
|---|---|
| Backend | `http://localhost:8080` (health: `/actuator/health`) |
| Required access | Developer PC access; API calls need a JWT from `/api/auth/login` for anything not public |
| Source | `D:\Claude_Projects\RideBokking` (GitHub repository of `@rajkumardunna`) |

# 2. Architecture

```
 Android app (Flutter)        Customer website       Operator portal        Admin portal
 customers + drivers          (React, port 5175)     (React, port 5174)     (React, port 5173)
        \                           |                       |              /super-admin /city-admin /support-admin
         \__________________________|_______________________|_____________/
                                    |  HTTP JSON + JWT (WebSocket /ws ready, apps poll)
                          Backend API (Spring Boot, port 8080)
                          one sign-in, role check on every call, audit log, scheduled jobs
                                    |
                          PostgreSQL 18 (ridebokking_dev; tests use ridebokking_it)
```

* One backend and one database serve every app. Nothing is copied or cached between apps: a change in a portal appears on the next search.
* No business rule lives only in an app: prices, seat availability, permissions and status changes are decided by the backend.

# 3. Technology

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1.3 (Web MVC, Security, Data JPA, Validation, WebSocket, Actuator), Flyway, JJWT, ZXing (QR), embedded PostgreSQL for tests |
| Database | PostgreSQL 18, Flyway migrations V1–V6 (+ V9001 test cities in the testing profile) |
| Web apps | React 18.3, Vite 5.4, React Router 6.28, TypeScript, Vitest |
| Android | Flutter 3.50 / Dart 3, flutter_map with OpenStreetMap tiles, geolocator, flutter_secure_storage |
| CI | GitHub Actions `testing-build`: backend tests on PostgreSQL, web tests and builds, Flutter analyze and tests, signed APK |

# 4. Code layout

| Folder | Contents |
|---|---|
| `backend/src/main/java/com/ridebokking` | Modules: `auth`, `user`, `admin`, `bus` (web, service), `driver`, `localride`, `friendlyride`, `ride`, `payment`, `notification`, `support`, `i18n`, `geo`, `appconfig`, `security`, `realtime`, `config`, `common`, `testdata` |
| `backend/src/main/resources/db/migration` | Flyway SQL migrations (only ever added, never edited) |
| `admin-web/src` | Admin portal: `nav.ts` (menu per role), `routes.tsx`, `pages/*Pages.tsx` |
| `operator-web/src` | Operator portal: `nav.ts`, `op.tsx` (staff role), `pages` |
| `customer-web/src` | Customer website: `pages` (Home, Bus, Carpool, Ride, Trips, Account, Support, Auth) |
| `mobile-app/lib` | `core` (API client, storage, update check), `features` (auth, bus, driver, friendly, local, home, rides, payment, profile, support, notifications, settings, intro), `ui` |
| `tests/e2e/platform-e2e.mjs` | End-to-end test of the running platform |
| `scripts` | Start, test and build scripts; `docs-pdf` (PDF builder, screenshots, API doc generator) |
| `START-RIDEBOKKING.ps1` | Starts and checks everything |

# 5. Request handling and security

```
Request ─> RateLimitFilter (auth: 20 per minute per IP) ─> JwtAuthFilter
          (token signature, session active in user_sessions, user ACTIVE, roles read from users/user_roles)
       ─> SecurityConfig URL rules ─> @PreAuthorize method rules ─> service checks (city scope, operator staff, ownership)
       ─> controller ─> service (transactions, row locks) ─> repositories ─> PostgreSQL
       ─> AuditService for admin and operator changes ─> audit_logs
```

URL rules (`config/SecurityConfig.java`): `/api/auth/**` and `/api/public/**` open; `/api/admin/**` any admin role; `/api/operator/**` OPERATOR or Super Admin;
`/api/driver/**`, `/ws/**` and everything else signed in. Errors use one JSON shape: `{ code, message, timestamp }`.

Concurrency: seat holds and FriendlyRide seats use `SELECT … FOR UPDATE` row locks in a fixed order; payments are locked during refunds; payment creation is idempotent.

Every admin and operator change is visible in Audit Logs:

![Audit log (Super Admin)](images/super-audit.jpg)

Scheduled jobs: free expired seat holds (30 s), expire unpaid payments (60 s), offer timeouts and matching, boarding reminders, waitlist offers, resale holds,
subscription expiry and reminders, document expiry, settlements at 10:00 India time.

# 6. Database (70 tables)

| Migration | Tables |
|---|---|
| V1 core | users, user_roles, otp_codes, user_sessions, audit_logs, system_settings, cities, service_areas, admin_city_scopes, payments, refunds, languages, translations, notification_templates, notifications |
| V1_1 | Default settings, languages (en, te, hi), notification templates |
| V2 bus | bus_operators, operator_staff, seat_layouts, layout_seats, buses, bus_routes, route_stops, bus_trips, trip_seats, pricing_rules, bus_offers, offer_usages, cancellation_rules, corporate_accounts, corporate_members, bus_bookings, booking_passengers, boarding_scans, saved_passengers, bus_search_history, resale_listings, waitlist_entries, loyalty_accounts, loyalty_transactions, insurance_partners, bus_ratings, operator_settlements |
| V2_1 | Bus defaults (platform cancellation tiers, settings) |
| V3 drivers and rides | driver_profiles, vehicles, verification_documents, subscription_plans, driver_subscriptions, driver_ledger, bonus_plans, driver_bonuses, settlements, fr_trips, fr_seat_requests, fr_negotiations, fare_configs, local_rides, ride_offers, ride_location_points, ratings, trip_shares |
| V4 support and languages | support_tickets, ticket_messages, trusted_contacts, sos_incidents, sos_contact_alerts, user_blocks, user_reports, chatbot_intents |
| V4_1 | Chatbot answers and translations |
| V5 | `bus_trips.published`, `fare_configs.service_start` / `service_end` |
| V6 | saved_places |

Key relations:

```
users 1─n user_roles, user_sessions, payments, bus_bookings, local_rides, support_tickets
bus_operators 1─n operator_staff(users), buses ─ seat_layouts 1─n layout_seats
bus_routes 1─n route_stops ; bus_trips (route, bus) 1─n trip_seats ; bus_bookings 1─n booking_passengers (trip_seat, QR token) ─ boarding_scans
driver_profiles (user) 1─n vehicles, verification_documents, driver_ledger, driver_subscriptions, settlements
local_rides (customer, driver, vehicle) 1─n ride_offers, ride_location_points ; fr_trips (driver) 1─n fr_seat_requests 1─n fr_negotiations
payments 1─n refunds ; cities 1─n service_areas, fare_configs, admin_city_scopes
```

Rules: money is `NUMERIC(12,2)`; times are stored in UTC (`timestamptz`) and shown in India time; check constraints protect seat counts and statuses;
JPA validates the schema at start (`ddl-auto: validate`). The development database is never reset; tests use `ridebokking_it`.

# 7. Data flow examples

* **Bus booking**: `POST /api/bus/trips/{tripId}/lock` (lock trip_seats) → `POST /api/bus/bookings` → `POST /api/bus/bookings/{id}/pay` (payments CREATED) → sandbox complete →
  `PaymentHandler` confirms bus_bookings, writes QR tokens, loyalty, notification.
* **LocalRide**: estimate → local_rides SEARCHING → MatchingService writes ride_offers → driver accepts → location points → complete → payments + driver_ledger.
* **Admin change**: PUT setting → system_settings + audit_logs → next `/api/public/app-config` call returns the new value.

# 8. API endpoints (generated from the controllers on 12-Dec-2026)

Roles column: *public* = no sign-in; *signed in* = any signed-in user (ownership checked in the service); *Super, City, Support* = admin roles allowed;
operator and driver rules are checked in the service.

| Method | Path | Roles |
|---|---|---|
| GET | `/api/admin/audit-logs` | Super, Support |
| POST | `/api/admin/bonuses/{bonusId}/approve` | Super |
| POST | `/api/admin/bonuses/{bonusId}/reject` | Super |
| GET | `/api/admin/bonuses/plans` | Super, City, Support |
| POST | `/api/admin/bonuses/plans` | Super, City |
| PUT | `/api/admin/bonuses/plans/{id}` | Super, City |
| GET | `/api/admin/bonuses/plans/{id}/drivers` | Super, City, Support |
| POST | `/api/admin/bonuses/plans/{id}/evaluate` | Super, City |
| GET | `/api/admin/bus/analytics` | Super, City, Support |
| GET | `/api/admin/bus/bookings` | Super, City, Support |
| GET | `/api/admin/bus/bookings/{id}` | Super, City, Support |
| POST | `/api/admin/bus/bookings/{id}/cancel` | Super, Support |
| GET | `/api/admin/bus/cancellation-policy` | Super, City, Support |
| PUT | `/api/admin/bus/cancellation-policy` | Super |
| GET | `/api/admin/bus/corporate` | Super, City, Support |
| POST | `/api/admin/bus/corporate` | Super |
| PUT | `/api/admin/bus/corporate/{id}` | Super |
| GET | `/api/admin/bus/corporate/{id}/invoice` | Super, City, Support |
| POST | `/api/admin/bus/corporate/{id}/members` | Super |
| GET | `/api/admin/bus/insurance-partners` | Super, City, Support |
| POST | `/api/admin/bus/insurance-partners` | Super |
| GET | `/api/admin/bus/offers` | Super, City, Support |
| POST | `/api/admin/bus/offers` | Super |
| PUT | `/api/admin/bus/offers/{id}` | Super |
| GET | `/api/admin/bus/operators` | Super, City, Support |
| GET | `/api/admin/bus/operators/{id}/staff` | Super, City, Support |
| POST | `/api/admin/bus/operators/{id}/status` | Super, City |
| GET | `/api/admin/bus/pricing-rules` | Super, City, Support |
| POST | `/api/admin/bus/pricing-rules` | Super |
| PUT | `/api/admin/bus/pricing-rules/{id}` | Super |
| GET | `/api/admin/bus/resale` | Super, City, Support |
| GET | `/api/admin/bus/routes` | Super, City |
| GET | `/api/admin/bus/settlements` | Super, City, Support |
| POST | `/api/admin/bus/settlements` | Super |
| POST | `/api/admin/bus/settlements/{id}/status` | Super |
| POST | `/api/admin/bus/trips/{tripId}/cancel` | Super, City |
| GET | `/api/admin/chatbot/intents` | Super, Support |
| POST | `/api/admin/chatbot/intents` | Super |
| DELETE | `/api/admin/chatbot/intents/{id}` | Super |
| PUT | `/api/admin/chatbot/intents/{id}` | Super |
| GET | `/api/admin/cities` | Super, City, Support |
| POST | `/api/admin/cities` | Super |
| PUT | `/api/admin/cities/{id}` | Super, City |
| GET | `/api/admin/dashboard/summary` | Super, City, Support |
| GET | `/api/admin/drivers` | Super, City, Support |
| GET | `/api/admin/drivers/{userId}` | Super, City, Support |
| GET | `/api/admin/drivers/{userId}/earnings` | Super, City, Support |
| POST | `/api/admin/drivers/{userId}/ledger-adjustment` | Super |
| POST | `/api/admin/drivers/{userId}/reinstate` | Super, City |
| POST | `/api/admin/drivers/{userId}/restrictions` | Super, City, Support |
| POST | `/api/admin/drivers/{userId}/review` | Super, City |
| POST | `/api/admin/drivers/{userId}/suspend` | Super, City, Support |
| GET | `/api/admin/drivers/documents/{docId}/file` | Super, City, Support |
| POST | `/api/admin/drivers/documents/{docId}/review` | Super, City |
| GET | `/api/admin/drivers/documents/pending` | Super, City, Support |
| GET | `/api/admin/friendlyride/trips` | Super, City, Support |
| GET | `/api/admin/friendlyride/trips/{id}` | Super, City, Support |
| POST | `/api/admin/friendlyride/trips/{id}/cancel` | Super, City, Support |
| GET | `/api/admin/languages` | Super, City, Support |
| PUT | `/api/admin/languages/{code}` | Super |
| POST | `/api/admin/languages/{code}/default` | Super |
| PUT | `/api/admin/languages/city-default/{cityId}` | Super, City |
| GET | `/api/admin/localride/fares` | Super, City, Support |
| PUT | `/api/admin/localride/fares` | Super, City |
| GET | `/api/admin/localride/rides` | Super, City, Support |
| GET | `/api/admin/localride/rides/{id}` | Super, City, Support |
| POST | `/api/admin/localride/rides/{id}/cancel` | Super, City, Support |
| GET | `/api/admin/notification-templates` | Super, City, Support |
| POST | `/api/admin/notification-templates` | Super |
| PUT | `/api/admin/notification-templates/{id}` | Super |
| GET | `/api/admin/notifications` | Super, City, Support |
| GET | `/api/admin/payments` | Super, Support |
| GET | `/api/admin/payments/{id}` | Super, Support |
| POST | `/api/admin/payments/{id}/refund` | Super |
| GET | `/api/admin/payments/reconciliation` | Super, Support |
| GET | `/api/admin/payments/refunds` | Super, Support |
| POST | `/api/admin/payments/refunds/{refundId}/complete` | Super |
| GET | `/api/admin/reports/friendlyride` | Super, City |
| GET | `/api/admin/reports/localride` | Super, City |
| GET | `/api/admin/safety/reports` | Super, Support |
| POST | `/api/admin/safety/reports/{id}/review` | Super, Support |
| GET | `/api/admin/service-areas` | Super, City, Support |
| POST | `/api/admin/service-areas` | Super, City |
| PUT | `/api/admin/service-areas/{id}` | Super, City |
| GET | `/api/admin/settings` | Super, City, Support |
| PUT | `/api/admin/settings/{key}` | Super |
| GET | `/api/admin/settlements` | Super, City, Support |
| POST | `/api/admin/settlements/{id}/status` | Super |
| POST | `/api/admin/settlements/run` | Super |
| GET | `/api/admin/sos` | Super, Support |
| GET | `/api/admin/sos/{id}` | Super, Support |
| POST | `/api/admin/sos/{id}/acknowledge` | Super, Support |
| POST | `/api/admin/sos/{id}/resolve` | Super, Support |
| GET | `/api/admin/subscriptions` | Super, City, Support |
| POST | `/api/admin/subscriptions/{id}/cancel` | Super |
| GET | `/api/admin/subscriptions/driver/{userId}` | Super, City, Support |
| POST | `/api/admin/subscriptions/grant` | Super |
| GET | `/api/admin/subscriptions/plans` | Super, City, Support |
| POST | `/api/admin/subscriptions/plans` | Super |
| PUT | `/api/admin/subscriptions/plans/{id}` | Super |
| GET | `/api/admin/support/tickets` | Super, Support |
| GET | `/api/admin/support/tickets/{id}` | Super, Support |
| POST | `/api/admin/support/tickets/{id}/assign` | Super, Support |
| POST | `/api/admin/support/tickets/{id}/reply` | Super, Support |
| POST | `/api/admin/support/tickets/{id}/status` | Super, Support |
| GET | `/api/admin/translations` | Super, City, Support |
| PUT | `/api/admin/translations` | Super |
| DELETE | `/api/admin/translations/{id}` | Super |
| GET | `/api/admin/translations/{lang}/export` | Super, City, Support |
| POST | `/api/admin/translations/{lang}/import` | Super |
| POST | `/api/admin/translations/{lang}/publish` | Super |
| GET | `/api/admin/users` | Super, Support, City |
| GET | `/api/admin/users/{id}` | Super, Support, City |
| POST | `/api/admin/users/{id}/reactivate` | Super, Support |
| PUT | `/api/admin/users/{id}/roles` | Super |
| POST | `/api/admin/users/{id}/suspend` | Super, Support |
| POST | `/api/admin/users/staff` | Super |
| GET | `/api/admin/users/stats` | Super, Support |
| GET | `/api/admin/vehicles` | Super, City, Support |
| GET | `/api/admin/vehicles/{id}` | Super, City, Support |
| POST | `/api/admin/vehicles/{id}/review` | Super, City |
| POST | `/api/auth/login` | public |
| POST | `/api/auth/login/otp` | public |
| POST | `/api/auth/logout` | public |
| POST | `/api/auth/otp/send` | public |
| POST | `/api/auth/password/reset` | public |
| POST | `/api/auth/refresh` | public |
| POST | `/api/auth/register` | public |
| GET | `/api/bus/bookings` | signed in |
| POST | `/api/bus/bookings` | signed in |
| GET | `/api/bus/bookings/{id}` | signed in |
| POST | `/api/bus/bookings/{id}/cancel` | signed in |
| POST | `/api/bus/bookings/{id}/cancel/preview` | signed in |
| POST | `/api/bus/bookings/{id}/pay` | signed in |
| POST | `/api/bus/bookings/{id}/rating` | signed in |
| GET | `/api/bus/bookings/{id}/tracking` | signed in |
| POST | `/api/bus/bookings/quote` | signed in |
| GET | `/api/bus/corporate` | signed in |
| GET | `/api/bus/corporate/{accountId}/invoice` | signed in |
| GET | `/api/bus/insurance` | signed in |
| GET | `/api/bus/loyalty` | signed in |
| POST | `/api/bus/operators/register` | signed in |
| GET | `/api/bus/resale` | signed in |
| POST | `/api/bus/resale` | signed in |
| DELETE | `/api/bus/resale/{id}` | signed in |
| POST | `/api/bus/resale/{id}/buy` | signed in |
| GET | `/api/bus/resale/mine` | signed in |
| GET | `/api/bus/saved-passengers` | signed in |
| POST | `/api/bus/saved-passengers` | signed in |
| DELETE | `/api/bus/saved-passengers/{id}` | signed in |
| POST | `/api/bus/search` | signed in |
| GET | `/api/bus/searches/recent` | signed in |
| GET | `/api/bus/tickets` | signed in |
| GET | `/api/bus/tickets/{passengerId}/qr.png` | signed in |
| POST | `/api/bus/trips/{tripId}/lock` | signed in |
| GET | `/api/bus/trips/{tripId}/seats` | signed in |
| POST | `/api/bus/trips/{tripId}/unlock` | signed in |
| POST | `/api/bus/trips/{tripId}/waitlist` | signed in |
| GET | `/api/bus/waitlist` | signed in |
| DELETE | `/api/bus/waitlist/{id}` | signed in |
| POST | `/api/chatbot/ask` | signed in |
| GET | `/api/chatbot/topics` | signed in |
| PUT | `/api/driver/active-vehicle` | signed in (driver checked in service) |
| GET | `/api/driver/bonuses` | signed in (driver checked in service) |
| POST | `/api/driver/documents` | signed in (driver checked in service) |
| GET | `/api/driver/documents/{id}/file` | signed in (driver checked in service) |
| GET | `/api/driver/earnings` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/requests/{id}/accept` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/requests/{id}/counter` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/requests/{id}/reject` | signed in (driver checked in service) |
| GET | `/api/driver/friendlyride/trips` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/trips` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/trips/{id}/cancel` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/trips/{id}/complete` | signed in (driver checked in service) |
| GET | `/api/driver/friendlyride/trips/{id}/requests` | signed in (driver checked in service) |
| POST | `/api/driver/friendlyride/trips/{id}/start` | signed in (driver checked in service) |
| GET | `/api/driver/localride/current` | signed in (driver checked in service) |
| GET | `/api/driver/localride/offer` | signed in (driver checked in service) |
| POST | `/api/driver/localride/offers/{offerId}/accept` | signed in (driver checked in service) |
| POST | `/api/driver/localride/offers/{offerId}/reject` | signed in (driver checked in service) |
| GET | `/api/driver/localride/rides` | signed in (driver checked in service) |
| POST | `/api/driver/localride/rides/{id}/arrived` | signed in (driver checked in service) |
| POST | `/api/driver/localride/rides/{id}/cancel` | signed in (driver checked in service) |
| POST | `/api/driver/localride/rides/{id}/cash-collected` | signed in (driver checked in service) |
| POST | `/api/driver/localride/rides/{id}/complete` | signed in (driver checked in service) |
| POST | `/api/driver/localride/rides/{id}/start` | signed in (driver checked in service) |
| POST | `/api/driver/location` | signed in (driver checked in service) |
| POST | `/api/driver/online` | signed in (driver checked in service) |
| GET | `/api/driver/online/check` | signed in (driver checked in service) |
| GET | `/api/driver/profile` | signed in (driver checked in service) |
| PUT | `/api/driver/settlement-cycle` | signed in (driver checked in service) |
| POST | `/api/driver/start` | signed in (driver checked in service) |
| POST | `/api/driver/submit` | signed in (driver checked in service) |
| GET | `/api/driver/subscription` | signed in (driver checked in service) |
| POST | `/api/driver/subscription/pay` | signed in (driver checked in service) |
| GET | `/api/driver/vehicles` | signed in (driver checked in service) |
| POST | `/api/driver/vehicles` | signed in (driver checked in service) |
| GET | `/api/friendlyride/requests` | signed in |
| POST | `/api/friendlyride/requests/{id}/accept` | signed in |
| POST | `/api/friendlyride/requests/{id}/cancel` | signed in |
| POST | `/api/friendlyride/requests/{id}/counter` | signed in |
| GET | `/api/friendlyride/requests/{id}/history` | signed in |
| GET | `/api/friendlyride/search` | signed in |
| GET | `/api/friendlyride/trips/{id}` | signed in |
| POST | `/api/friendlyride/trips/{id}/requests` | signed in |
| POST | `/api/localride/estimate` | signed in |
| GET | `/api/localride/rides` | signed in |
| POST | `/api/localride/rides` | signed in |
| GET | `/api/localride/rides/{id}` | signed in |
| POST | `/api/localride/rides/{id}/cancel` | signed in |
| POST | `/api/localride/rides/{id}/pay` | signed in |
| DELETE | `/api/me` | signed in |
| GET | `/api/me` | signed in |
| PUT | `/api/me` | signed in |
| PUT | `/api/me/password` | signed in |
| GET | `/api/me/places` | signed in |
| POST | `/api/me/places` | signed in |
| DELETE | `/api/me/places/{id}` | signed in |
| PUT | `/api/me/places/{id}` | signed in |
| POST | `/api/me/push-token` | signed in |
| GET | `/api/me/sessions` | signed in |
| DELETE | `/api/me/sessions/{id}` | signed in |
| GET | `/api/notifications` | signed in |
| POST | `/api/notifications/{id}/read` | signed in |
| GET | `/api/notifications/unread-count` | signed in |
| GET | `/api/operator/analytics` | Operator staff (role checked in service), Super |
| POST | `/api/operator/boarding/scan` | Operator staff (role checked in service), Super |
| GET | `/api/operator/bookings` | Operator staff (role checked in service), Super |
| GET | `/api/operator/buses` | Operator staff (role checked in service), Super |
| POST | `/api/operator/buses` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/buses/{busId}` | Operator staff (role checked in service), Super |
| GET | `/api/operator/cancellation-policy` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/cancellation-policy` | Operator staff (role checked in service), Super |
| GET | `/api/operator/layouts` | Operator staff (role checked in service), Super |
| POST | `/api/operator/layouts` | Operator staff (role checked in service), Super |
| GET | `/api/operator/me` | Operator staff (role checked in service), Super |
| GET | `/api/operator/pricing-rules` | Operator staff (role checked in service), Super |
| POST | `/api/operator/pricing-rules` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/pricing-rules/{id}` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/profile` | Operator staff (role checked in service), Super |
| GET | `/api/operator/routes` | Operator staff (role checked in service), Super |
| POST | `/api/operator/routes` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/routes/{routeId}/active` | Operator staff (role checked in service), Super |
| GET | `/api/operator/settlements` | Operator staff (role checked in service), Super |
| GET | `/api/operator/staff` | Operator staff (role checked in service), Super |
| POST | `/api/operator/staff` | Operator staff (role checked in service), Super |
| DELETE | `/api/operator/staff/{staffId}` | Operator staff (role checked in service), Super |
| GET | `/api/operator/trips` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips` | Operator staff (role checked in service), Super |
| PUT | `/api/operator/trips/{tripId}` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips/{tripId}/cancel` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips/{tripId}/location` | Operator staff (role checked in service), Super |
| GET | `/api/operator/trips/{tripId}/passengers` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips/{tripId}/publish` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips/{tripId}/status` | Operator staff (role checked in service), Super |
| POST | `/api/operator/trips/bulk` | Operator staff (role checked in service), Super |
| GET | `/api/payments` | signed in |
| GET | `/api/payments/{ref}` | signed in |
| POST | `/api/payments/{ref}/cancel` | signed in |
| POST | `/api/payments/{ref}/sandbox/complete` | signed in |
| POST | `/api/payments/{ref}/verify` | signed in |
| GET | `/api/payments/methods` | signed in |
| GET | `/api/public/app-config` | public |
| GET | `/api/public/bus/alternative-dates` | public |
| GET | `/api/public/bus/compare` | public |
| GET | `/api/public/bus/nearby-boarding-points` | public |
| GET | `/api/public/bus/next-available` | public |
| GET | `/api/public/bus/offers` | public |
| GET | `/api/public/bus/popular-routes` | public |
| POST | `/api/public/bus/search` | public |
| GET | `/api/public/bus/trips/{tripId}` | public |
| GET | `/api/public/bus/trips/{tripId}/seats` | public |
| GET | `/api/public/cities` | public |
| GET | `/api/public/cities/popular` | public |
| GET | `/api/public/friendlyride/search` | public |
| GET | `/api/public/i18n/{lang}` | public |
| GET | `/api/public/languages` | public |
| POST | `/api/public/localride/estimate` | public |
| GET | `/api/public/places/info` | public |
| GET | `/api/public/places/reverse` | public |
| GET | `/api/public/places/search` | public |
| GET | `/api/public/service-areas` | public |
| GET | `/api/public/share/{token}` | public |
| POST | `/api/rides/ratings` | signed in |
| GET | `/api/rides/ratings/me` | signed in |
| GET | `/api/rides/share` | signed in |
| POST | `/api/rides/share` | signed in |
| DELETE | `/api/rides/share/{id}` | signed in |
| GET | `/api/safety/blocks` | signed in |
| POST | `/api/safety/blocks` | signed in |
| DELETE | `/api/safety/blocks/{userId}` | signed in |
| GET | `/api/safety/reports` | signed in |
| POST | `/api/safety/reports` | signed in |
| GET | `/api/safety/trusted-contacts` | signed in |
| POST | `/api/safety/trusted-contacts` | signed in |
| DELETE | `/api/safety/trusted-contacts/{id}` | signed in |
| GET | `/api/sos` | signed in |
| POST | `/api/sos` | signed in |
| POST | `/api/sos/{id}/location` | signed in |
| POST | `/api/sos/{id}/safe` | signed in |
| GET | `/api/support/tickets` | signed in |
| POST | `/api/support/tickets` | signed in |
| GET | `/api/support/tickets/{id}` | signed in |
| POST | `/api/support/tickets/{id}/close` | signed in |
| POST | `/api/support/tickets/{id}/messages` | signed in |

# 9. Common errors and troubleshooting (developers)

| Symptom | Cause | Fix |
|---|---|---|
| 401 on every call | Missing or expired access token, or session ended | Refresh with `/api/auth/refresh` or sign in |
| 403 | Role or scope not allowed | Use the right account; check the table above |
| 429 on `/api/auth/*` | More than 20 requests per minute from one address | Wait a minute |
| Backend does not start: schema validation | A migration is missing | Run with Flyway; never edit applied migrations |
| Backend does not start in production | `RB_JWT_SECRET`, database or provider variables missing | Set them (see guide 14) |
| Web app shows network error | Backend not running or wrong `VITE_API_BASE` | `START-RIDEBOKKING.ps1 -Status` |

# 10. Implemented, pending and blocked

| Item | Status |
|---|---|
| Single backend, role and scope security, audit, row locks, idempotent payments | IMPLEMENTED AND TESTED (89 backend tests on PostgreSQL) |
| Flyway migrations V1–V6, schema validation | IMPLEMENTED AND TESTED |
| WebSocket live updates | PENDING: the `/ws` endpoint with token check exists and is tested (`RealtimeIT`), but no module sends events yet; the apps poll |
| OpenAPI / Swagger page | PENDING (endpoint list generated from code instead) |
| Hosting, HTTPS, backups, monitoring | BLOCKED: needs a server and your approval |
