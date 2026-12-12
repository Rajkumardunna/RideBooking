# RideBokking – System Architecture and Repository Audit

Checked: 13-Dec-2026 (India time), repository `main` at commit `75e3135`. Every statement below was checked in the code unless it is marked **Assumption** or **To verify**.
Nothing was deployed, purchased or changed in the application for this document.

---

## 1. Summary

RideBokking is a **modular monolith**: one Spring Boot backend, one PostgreSQL database, three React web apps and one Flutter Android app.
It works end to end in the **testing** environment (89 backend tests on PostgreSQL, 92 web tests, 94 end-to-end checks, 42 Flutter tests in CI).
It is **not yet production-ready**: the production profile exists, but real providers (SMS, payments, email, push), production CORS origins,
proxy-aware client IPs, a production Android identity and any hosting are missing. Section 12 lists every gap.

**Correction to the brief:** the brief lists Redis in the existing stack. Redis is **not used** by the application code. It appears only as an unused
service in `infrastructure/docker-compose.testing.yml` and in code comments that say "with more than one backend server, move this to Redis"
(`RateLimitFilter.java`, `SettingsService.java`, `WebSocketConfig.java`). `docs/16_Known_Issues.md` (T3) also says "Redis: Not installed".

---

## 2. Components

```
 Android app (Flutter)     Customer website      Operator portal       Admin portal
 customers + drivers       React, :5175          React, :5174          React, :5173 (/super-admin /city-admin /support-admin)
          \                     |                     |                 /
           \____________________|_____________________|________________/
                                |  JSON over HTTP(S), JWT bearer tokens
                      Spring Boot backend (:8080) – one process
                      security filters → controllers → services → JPA → PostgreSQL
                      12 scheduled jobs, audit log, local file storage for driver documents
                                |
                      PostgreSQL (Flyway V1–V6, 70 tables)
```

| Component | Technology (verified) | Location |
|---|---|---|
| Backend | Java 21, Spring Boot 4.1.3 (Web MVC, Security, Data JPA, Validation, WebSocket, Actuator), Flyway, JJWT, ZXing, Lombok | `backend/` |
| Database | PostgreSQL 18 on the dev PC; CI uses PostgreSQL 14; Flyway migrations | `backend/src/main/resources/db/migration` |
| Customer website | React 18.3.1, Vite 5.4.11, React Router 6.28.0, TypeScript, Vitest 2.1.8 | `customer-web/` |
| Operator portal | same stack | `operator-web/` |
| Admin portal (3 role entry pages) | same stack | `admin-web/` |
| Android app | Flutter 3.50 / Dart 3.14, flutter_map (OpenStreetMap tiles), geolocator, flutter_secure_storage, image_picker, qr_flutter | `mobile-app/` |
| CI | GitHub Actions `testing-build` | `.github/workflows/testing-build.yml` |
| Start script | PowerShell, starts backend + 3 web apps locally | `START-RIDEBOKKING.ps1` |
| Container files (unused so far) | `Dockerfile.backend`, `docker-compose.testing.yml` | `infrastructure/` |

---

## 3. Backend modules and API

Package `com.ridebokking`: `auth`, `user`, `admin`, `bus` (`web`, `service`), `driver`, `localride`, `friendlyride`, `ride`, `payment`, `notification`,
`support`, `i18n`, `geo`, `appconfig`, `security`, `realtime`, `config`, `common` (audit, settings), `testdata`.

* **305 REST endpoints** (generated list in `docs/guides/13_Technical_Architecture_Database_API_Guide.md`, and `docs/06_API_Documentation.md`).
* URL rules (`config/SecurityConfig.java`): `/api/auth/**`, `/api/public/**`, `/actuator/health`, `/actuator/info` open; `/api/admin/**` any admin role;
  `/api/operator/**` OPERATOR or SUPER_ADMIN; everything else signed in. Method rules with `@PreAuthorize`; city scope, operator staff role and ownership
  checked in services.
* Errors: one JSON shape `{code, message, timestamp}`.
* Actuator exposes only `health` and `info`.
* **Scheduled jobs (12, all in-process):** seat-hold expiry (30 s), payment expiry (60 s), LocalRide matching (5 s), FriendlyRide expiry (60 s),
  bus reminders/waitlist/resale (30–120 s), nightly bus job 03:15 IST, document expiry (6 h), subscriptions (1 h), settlements (hourly check, runs at 10:00 IST).
  There is **no distributed lock** (no ShedLock or advisory lock). Running two backend instances would run every job twice.
* In-memory state: rate-limit buckets, wrong-password counters, settings cache, WebSocket broker. **Consequence: exactly one backend instance** until these
  move to a shared store. This is acceptable for the pilot (see AWS_DEPLOYMENT_PLAN.md).

## 4. Database

* Flyway: V1 core, V1_1 defaults, V2 bus, V2_1 bus defaults, V3 drivers and rides, V4 support and i18n, V4_1 chatbot seed, V5 trip publish and service hours,
  V6 saved places. Test data (`db/testdata/V9001`) and Java seeders (`@Profile("testing")`) load **only** in the `testing` profile.
* 70 tables. Money `NUMERIC(12,2)`, timestamps `timestamptz` (UTC), check constraints on seats and statuses, JPA `ddl-auto: validate`.
* `database/migrations` is an **old copy** (stops at V4_1, no V5/V6). The source of truth is `backend/src/main/resources/db/migration`.
  Gap: the copy can mislead; it should be marked as historical or removed later (not changed now).
* Concurrency: `SELECT … FOR UPDATE` on trip seats (seat-number order) and FriendlyRide trips; payment row locked during refunds.

## 5. Authentication and the six roles

* Roles: CUSTOMER, DRIVER, OPERATOR (+ staff roles OWNER, MANAGER, BOOKING_STAFF, BOARDING_STAFF), SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN.
* Passwords BCrypt (cost 10), 8–72 characters with a letter and a number. OTP 6 digits, stored as BCrypt hash, valid 5 min, 5 attempts, resend after 30 s,
  max 5 OTPs per phone per hour. 5 wrong passwords → 15-minute pause (in memory).
* JWT access token 60 min, refresh token 30 days, rotated on every use and stored as a hash; every request re-checks the session and the user's status and roles
  in the database. Production refuses to start without `RB_JWT_SECRET` (≥ 64 characters) and refuses the testing key (`JwtService.java`).
* Admin accounts: no public sign-up; Super Admin creates staff accounts without a password; the person sets it with OTP.
* **Gap:** there is no documented way to create the **first** Super Admin in an empty production database (test accounts exist only in `testing`).
  Plan: one-time, audited SQL step by the database owner after the owner registers as a customer (see PRODUCTION_GO_LIVE_CHECKLIST.md).

## 6. File and document storage

* Driver documents (`driver/DocumentStorage.java`): stored on the **local disk** under `rb.upload.dir` (`RB_UPLOAD_DIR`, default `uploads`) in `driver-docs/`,
  random file names, path-traversal check, JPG/PNG/PDF detected by content, max 5 MB (`spring.servlet.multipart.max-file-size: 5MB`).
  Served only to the owner or an admin of the driver's city with `no-store` headers.
* No object storage (S3) adapter exists. On one server the files must live on a persistent disk that is backed up (see AWS_DEPLOYMENT_PLAN.md).

## 7. Notifications and SMS

* `NotificationService` writes in-app notifications (table `notifications`) and calls a `ChannelSender` per channel.
* Only implementation: `LogSenders` (SMS, email, push → server log, provider `LOG_TEST`). Production defaults `RB_SMS_PROVIDER/RB_EMAIL_PROVIDER/RB_PUSH_PROVIDER = NONE`:
  messages are recorded as FAILED.
* **Blocker:** with no SMS adapter, **OTP cannot be delivered in production**, so nobody can register or reset a password.
* OTP text (must match the DLT template exactly): `Your RideBokking OTP is {code}. Valid for {minutes} minutes. Do not share it.` (`AuthService.java` line 95).

## 8. Maps and routing

* Map tiles: `https://tile.openstreetmap.org/{z}/{x}/{y}.png` (app `local_ride_screen.dart`, website). The OSM tile policy does not allow heavy production app use;
  production needs a tile provider.
* Address search: `geo/PlaceService` = RideBokking stops + OpenStreetMap Nominatim (testing profile only, 1 request/s, User-Agent "RideBokking-Testing/0.1").
  Production default `RB_GEOCODER=none` (own stops only).
* Routing: none. Distance = straight line × `maps.road_factor` (1.3), time from `maps.avg_city_speed_kmph` (22).

## 9. Payments

* `PaymentGateway` interface; only implementation `SandboxPaymentGateway`, which refuses to start outside `testing`.
* Production default `RB_PAYMENT_PROVIDER=RAZORPAY`, but **no Razorpay (or other) adapter exists** → online payments return `PAYMENT_PROVIDER_NOT_CONFIGURED`.
* Built and tested: idempotency keys, amounts from the server, timeout expiry, refunds (full/partial, locked), cash refunds marked by Super Admin, late-payment refund.
* **No webhook endpoint** exists. A real gateway needs a webhook with signature verification (see AWS_DEPLOYMENT_PLAN.md §8).

## 10. Android build

* `applicationId = com.ridebokking.test`, `namespace = com.ridebokking.ridebokking`, `minSdk = max(24, Flutter default)`, version `0.2.2+5`.
* Release signing: fixed testing key from GitHub secrets (`RB_KEYSTORE_BASE64`, `RB_KEYSTORE_PASSWORD`, `RB_KEY_ALIAS`, `RB_KEY_PASSWORD`), else debug key.
* `network_security_config.xml` allows **cleartext HTTP** (testing only). Default server `http://10.0.2.2:8080`; the user can change the server address in Profile.
* Only an **APK** is built; no AAB, no product flavors, no production identity. Permissions: INTERNET, FINE and COARSE location (no background location).

## 11. CI, environment variables and scripts

* `testing-build.yml` (push to `main`, manual): backend tests on PostgreSQL 14 service; `npm ci`, tests, build of 3 web apps; Flutter analyze + tests;
  signed testing APK + SHA-256 + signer → artifact `RideBokking-Test-APK`. No deployment job, no dependency scanning, no AAB.
* Backend environment variables (from `application.yml`): `RB_ENV`, `RB_PORT`, `RB_DB_URL`, `RB_DB_USER`, `RB_DB_PASSWORD`, `RB_DB_EMBEDDED`, `RB_JWT_SECRET`,
  `RB_PAYMENT_PROVIDER`, `RB_SMS_PROVIDER`, `RB_EMAIL_PROVIDER`, `RB_PUSH_PROVIDER`, `RB_GEOCODER`, `RB_GEOCODER_URL`, `RB_UPLOAD_DIR`, `RB_PG_TEMPLATE`,
  `SPRING_PROFILES_ACTIVE`. Dev PC: `RB_TEST_DB_PASSWORD` (Windows user variable).
* Web: `VITE_API_BASE` (build time).
* Scripts: `START-RIDEBOKKING.ps1`, `scripts/backend-test-pg18.ps1`, `scripts/run-backend-pg18.ps1`, `scripts/create-testing-signing-key.ps1`, `scripts/docs-pdf/*`.
* `infrastructure/Dockerfile.backend`: multi-stage, non-root user, `SPRING_PROFILES_ACTIVE=production`, `HEALTHCHECK` with `wget`
  (**To verify:** the `eclipse-temurin:21-jre` image may not contain `wget`).
* `infrastructure/README.md` proposes ECS Fargate + RDS Multi-AZ + ElastiCache. That design is above the ₹12,000/month budget; this plan replaces it for the pilot.

## 12. Gaps between the current code and production

| # | Gap | Evidence | Severity | Fix (later, needs approval) |
|---|---|---|---|---|
| G1 | No SMS adapter: OTP cannot reach users | only `LogSenders` | Blocker | SMS provider adapter + DLT templates |
| G2 | No payment gateway adapter or webhook | only `SandboxPaymentGateway` | Blocker for online payments (cash LocalRide works) | Gateway adapter, webhook with signature check |
| G3 | CORS allows only `localhost`/`127.0.0.1` in production | `SecurityConfig.corsSource` | Blocker for websites | Configurable allowed origins (`RB_CORS_ORIGINS`) |
| G4 | Client IP = proxy IP behind Nginx: all users share one auth rate-limit bucket (20/min) and the audit log records the proxy | `RateLimitFilter`, `AuthController`, `AuditService` use `getRemoteAddr()`; no `server.forward-headers-strategy` | Blocker | `server.forward-headers-strategy: native` + Nginx `X-Forwarded-For` from trusted proxy only |
| G5 | No production Android identity, no AAB, cleartext allowed, server address editable | `build.gradle.kts`, `network_security_config.xml`, `prefs.dart` | Blocker for Play | `testing` / `production` flavors, HTTPS-only, fixed API URL |
| G6 | `react-router-dom` 6.28.0 has published vulnerabilities (high), Vite/Vitest dev-tool advisories (critical, dev only) | `npm audit` 13-Dec-2026: 8 findings per web app | High | Upgrade react-router (v7.18.3+ for all advisories), Vite, Vitest; re-run tests |
| G7 | Map tiles from public OSM servers; Nominatim only in testing | `local_ride_screen.dart`, `PlaceService` | High | Tile/geocoding provider |
| G8 | No `uat` profile: production profile forbids sandbox/log senders; testing profile loads test data | `application.yml`, `SandboxPaymentGateway` | High | Add `uat` profile (no test data, gateway test mode, SMS allowlist) |
| G9 | Documents on local disk only | `DocumentStorage` | Medium | Persistent disk + nightly encrypted copy to object storage (later S3 adapter) |
| G10 | No bootstrap for the first production Super Admin | no code path | Medium | Audited one-time SQL runbook |
| G11 | No email or push adapter | `LogSenders` only | Medium | SES/FCM adapters (not needed for day one) |
| G12 | Single instance only (in-memory limits, no job locking) | §3 | Accepted for pilot | Redis + job locking only when scaling out |
| G13 | No backup/restore scripts, monitoring or deployment automation | no `pg_dump`/deploy scripts in repo | High | Runbooks + scripts in AWS_DEPLOYMENT_PLAN.md |
| G14 | No dependency scanning in CI (backend, Flutter) | workflow | Medium | Dependabot / `npm audit` / OWASP check in CI |
| G15 | `database/migrations` stale copy | folder listing | Low | Mark as historical |
| G16 | Legal: privacy policy, terms, refund policy, aggregator licensing not prepared | no documents | Blocker for launch | Business/legal work (see HYDERABAD_PILOT_LAUNCH_PLAN.md) |
