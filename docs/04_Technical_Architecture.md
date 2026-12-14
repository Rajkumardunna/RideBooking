# 04 – Technical Architecture

Simple English. Last updated: 11-Dec-2026.

## 1. The big picture

RideBokking has five parts. They all talk to **one backend**.

| Part | Folder | Built with | Who uses it |
|---|---|---|---|
| Backend API | `backend/` | Java 21, Spring Boot 4.1 | All apps |
| Mobile app | `mobile-app/` | Flutter | Customers and drivers (Android, iOS) |
| Admin dashboard | `admin-web/` | React + TypeScript (Vite) | Super Admin, City Admin, Support Admin |
| Operator dashboard | `operator-web/` | React + TypeScript (Vite) | Bus operator staff |
| Database | `database/` + `backend/src/main/resources/db` | PostgreSQL | Backend only |

```
 Mobile app ─┐
 Admin web  ─┼──HTTPS/JSON──>  Backend (Spring Boot)  ──>  PostgreSQL
 Operator web┘                  │   │
                                │   └──> Payment gateway (sandbox in testing)
                                └──────> SMS / Email / Push providers (log-only in testing)
```

**Modular monolith.** The backend is one program, split into modules (folders).
This is simpler to run than many small services ("microservices"). A module can be
moved out later if it needs to grow alone.

## 2. Backend modules

Package root: `com.ridebokking`

| Package | What it does |
|---|---|
| `config` | Settings, security rules, embedded database for testing |
| `security` | Login tokens (JWT), current user, rate limiting |
| `auth` | Register, OTP, login, refresh, logout, password reset, sessions |
| `user` | User account, roles, "my account" API, account deletion |
| `admin` | Admin user management, settings, audit log, notification templates |
| `common` | Errors, audit log, live settings, references, distance maths |
| `geo` | Cities, service areas, City Admin scope |
| `payment` | Payments, refunds, idempotency, reconciliation, sandbox gateway |
| `notification` | In-app, push, SMS, email messages with templates |
| `bus` | BookTheBus (search, seats, booking, resale, waitlist, offers ...) |
| `friendlyride` | Intercity carpooling with price negotiation |
| `localride` | Bike / Auto / Cab rides, matching, fares |
| `driver` | Driver verification, vehicles, subscriptions, bonuses, earnings, settlements |
| `support` | Support tickets, SOS, chatbot, trip sharing, report/block |
| `i18n` | Languages and translations |
| `testdata` | Testing-only accounts and sample data (never in production) |

## 3. Environments

| | Testing | Production |
|---|---|---|
| Spring profile | `testing` (default) | `production` |
| Database | Embedded PostgreSQL started by the backend (folder `backend/.runtime/pgdata`) | Real PostgreSQL (`RB_DB_URL`) |
| Test data | Loaded (`db/testdata` + testdata seeders) | Never loaded |
| Payments | `SANDBOX_SIMULATOR` – no real money | Real gateway (needs approval + keys) |
| SMS / Email / Push | Written to the server log only (`LOG_TEST`) | Real providers only; missing provider = FAILED |
| OTP | Also returned in the API reply (`testOtp`) for testers | Only sent by SMS |

The sandbox payment gateway **refuses to start** outside the testing environment.
The testing JWT key **refuses to work** outside the testing environment.

## 4. Rules every module follows (coding conventions)

1. **Database changes only through Flyway scripts** in `backend/src/main/resources/db/migration`
   (`V2__bus.sql`, `V3__...`). Never edit an old script after it ran; add a new one.
   Test data goes in `db/testdata` (V9xxx) or in a `@Profile("testing")` seeder class.
2. **Entities** use Lombok `@Getter @Setter`, table/column names in snake_case
   (Hibernate maps `fullName` → `full_name`). `ddl-auto=validate` checks they match the scripts.
3. **Repositories** may be grouped as nested interfaces (`XxxRepositories.FooRepository`).
4. **Errors**: throw `ApiException` with a stable code (e.g. `SEAT_NOT_AVAILABLE`). Apps show
   translated text for the code.
5. **Who is calling**: `CurrentUser.id()` / `CurrentUser.require()`. Never trust a user id sent in the body.
6. **Permissions**: URL rules in `SecurityConfig` (`/api/admin/**`, `/api/operator/**`) plus
   `@PreAuthorize` plus ownership checks in services. City Admin → `AdminScope`.
7. **Audit**: every sensitive admin/money change calls `AuditService.record(actor, action, type, id, old, new, reason)`.
   A reason is required for admin changes.
8. **Settings**: business numbers (fees, limits, durations) come from `SettingsService`
   (table `system_settings`) so Admin can change them without a new app version.
9. **Money**: `BigDecimal`, 2 decimals, rupees. Never `double` for money.
10. **Payments**: a module never moves money itself. It calls `PaymentService.create(...)` and
    implements a `PaymentHandler` for its purpose. Refunds go through `PaymentService.refund(...)`.
11. **Concurrency**: seats and listings are changed under a database row lock
    (`@Lock(PESSIMISTIC_WRITE)`) or `@Version` (optimistic lock). Two people can never get the same seat.
12. **Notifications**: `NotificationService.notify(userId, CODE, params, fallbackTitle, fallbackBody)`.
    It never throws, so a message problem never breaks a booking.
13. **Disabling a service** (city flags, operator suspension) blocks **new** bookings only.
    Confirmed trips are never cancelled silently.

## 5. Security summary

See `12_Security_Documentation.md`. Short version: BCrypt passwords, short-lived JWT access
token (60 min) + rotating refresh token (30 days, stored only as a hash), session check on
every request (so logout/suspension work at once), rate limiting, role checks on the server,
audit log, no card data stored.

## 6. Real-time

WebSocket (STOMP) endpoint `/ws` for live locations and trip status. The apps also poll
the REST APIs as a fallback.

## 7. Redis

Redis is planned for caching settings, rate limits and live locations when more than one
backend server runs. In the Testing build everything runs in one server, so Redis is
**switched off** (`RB_REDIS_ENABLED=false`) and in-memory/database versions are used.
Redis is not installed on the development PC.

## 8. Additions from the DEV cycles (14-Dec-2026)

- **Payments**: `PaymentGateway` has two real implementations: the sandbox simulator (testing only) and `RazorpayPaymentGateway` (test keys only on DEV; live keys refused outside production). Order creation, signature-checked verify, signature-checked webhook (`/api/public/payments/razorpay/webhook`), idempotent status updates, duplicate-payment protection and refunds. Bus bookings and driver subscriptions use the same path.
- **Storage**: `DocumentStorage` on top of `ObjectStore`: `LocalObjectStore` (disk, lost on Render redeploy) or `S3ObjectStore` (any S3-compatible private bucket, such as Cloudflare R2 or AWS S3, signed with SigV4). Files are type-checked by content, size-limited and served only through the API.
- **Realtime**: `RealtimePublisher` publishes SOS, ride and bus trip events over STOMP (for example `/topic/admin/sos`); the admin SOS page checks for new alerts every 15 seconds.
- **Push**: `FcmPushSender` (FCM HTTP v1) when `RB_PUSH_PROVIDER=FCM`; tokens kept per login session, cleared on logout or when FCM says they are dead.
- **OTP**: `OtpPolicy` modes TEST, SMS, LOG, DISABLED; production refuses TEST and LOG at start-up.
- **Branding**: `BrandingConfig` reads BRANDING and SPLASH settings and publishes them in `/api/public/app-config`; the app caches them and renders the Journey Begins splash.
