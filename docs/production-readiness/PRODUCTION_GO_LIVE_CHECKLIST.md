# RideBokking – Production Go-Live Checklist

Use this list for the PROD environment. Every item needs a person, a date and evidence (screenshot, log line or test result).
Nothing here has been done yet (13-Dec-2026). Items marked **(approval)** need the owner's explicit approval first.

## A. Business and legal

- [ ] Company, GSTIN, current account in place (approval)
- [ ] Privacy policy, terms of use, refund and cancellation policy, grievance officer contact published on the website
- [ ] Operator agreement (commission, settlement cycle, cancellation tiers) and driver terms signed
- [ ] Telangana transport/aggregator position confirmed in writing by an adviser; vehicle types chosen (decision D13)
- [ ] Insurance and incident process for LocalRide documented

## B. Accounts (approval for each)

- [ ] AWS account with AWS India billing + GSTIN, root MFA, separate IAM users, budget alert at ₹10,000
- [ ] Domain registered; DNS records created
- [ ] SMS provider + DLT entity, header and templates approved (OTP, booking, cancellation/refund, SOS)
- [ ] Payment gateway KYC complete; **live keys stored only on the PROD server**; webhook secret set
- [ ] Map provider keys restricted (Android package + SHA-1, website referrers), quotas and budget alerts
- [ ] Google Play organisation account; Play App Signing; upload key backed up
- [ ] Firebase project (only if push is used)

## C. Code readiness (all through normal pull requests and CI)

- [ ] Forwarded client IP (`server.forward-headers-strategy`) + Nginx overwrites `X-Forwarded-For` (G4) – rate limit and audit IP verified
- [ ] Configurable CORS origins (G3) – PROD web origins only
- [ ] `uat` profile (G8)
- [ ] SMS adapter (no message text in logs) (G1)
- [ ] Gateway adapter + `POST /api/payments/webhook/{provider}` with raw-body HMAC verification and idempotent event handling (G2)
- [ ] Separate Flyway owner role and app role
- [ ] Android production flavor: `com.ridebokking.app`, HTTPS only, fixed API URL, server setting hidden, AAB job (G5)
- [ ] react-router-dom, Vite, Vitest upgraded; `npm audit` shows no high/critical in shipped dependencies (G6)
- [ ] Map tile/search provider configured (G7)
- [ ] Dependency scanning in CI (G14)
- [ ] All suites green: backend, three web apps, end-to-end (against UAT), Flutter

## D. Infrastructure (approval before creating paid resources)

- [ ] Lightsail PROD instance 4 GB (Mumbai), static IP, firewall 22 (owner IP only), 80, 443
- [ ] Lightsail managed PostgreSQL 2 GB, public mode off, TLS, backups on; roles `rb_prod_owner`, `rb_prod_app`
- [ ] Private bucket for dumps and document copies, encryption on, no public access, key limited to this bucket
- [ ] Nginx + Let's Encrypt for `www/@`, `api`, `operator`, `admin`; HTTP→HTTPS; security headers; `limit_req`
- [ ] systemd service, `EnvironmentFile` mode 600, JVM `-Xmx1536m`
- [ ] `/etc/ridebokking/backend.env` contains `SPRING_PROFILES_ACTIVE=production`, DB, JWT (64+ chars), gateway, SMS, CORS values – **no testing values**
- [ ] Nightly `pg_dump` + documents sync job; daily instance snapshots (keep 7)
- [ ] Lightsail alarms (CPU, burst, status check, DB storage) + external uptime check on `https://api.<domain>/actuator/health`
- [ ] Restore drill done once before go-live and logged

## E. Data

- [ ] Empty PROD database migrated by Flyway (V1–V6 + later); **no** testdata migration, no seeders (startup log shows `production`)
- [ ] Query: `SELECT count(*) FROM users WHERE test_account OR phone LIKE '900000%'` returns 0
- [ ] First Super Admin: the owner registers as a customer with their own phone (real OTP); then, in one audited session by the DB owner,
      insert role `SUPER_ADMIN` for that user id and add a manual `audit_logs` row with reason "initial production Super Admin"; afterwards all staff accounts are created in the portal
- [ ] Hyderabad city active; service areas, LocalRide fares and service hours reviewed; platform cancellation tiers and commission settings reviewed
- [ ] System settings reviewed: `payment.methods.enabled`, `app.latest_version`, `app.min_supported_version`, `support.phone`, `support.emergency_number`

## F. Release

- [ ] Websites built with `VITE_API_BASE=https://api.<domain>` from the release tag and deployed to versioned folders
- [ ] AAB uploaded to internal track → closed track (≥ 12 testers × 14 days if required) → production staged rollout (approval)
- [ ] Data safety form, content rating, privacy policy URL, account deletion web link

## G. Operations

- [ ] Runbooks: deploy, rollback, restore, certificate renewal, secret rotation, incident response (including SOS escalation)
- [ ] On-call contact list and support hours published in the app (`support.phone`)
- [ ] Weekly review of logs, alarms, payments reconciliation and settlements
- [ ] Monthly restore test and cost review

## H. Final go/no-go (owner)

- [ ] All A–G items done or consciously accepted with a written reason
- [ ] Live SMS and live payments enabled (approval D15)
- [ ] Public launch approved (D16)
