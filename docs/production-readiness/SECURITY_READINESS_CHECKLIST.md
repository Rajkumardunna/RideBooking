# RideBokking – Security and Operational Readiness Checklist

Checked: 13-Dec-2026 against commit `75e3135`. Status: **Ready** = built and tested; **Partial** = built, but something is missing for production;
**Gap** = not built. Evidence points to code or test results.

## 1. Roles and permissions

| Check | Status | Evidence |
|---|---|---|
| Six roles enforced on the server (URL rules + `@PreAuthorize` + service checks) | Ready | `SecurityConfig`, 305 endpoints with role rules; `RoleLoginAndAccessIT`, `PermissionsIT`; live six-role check 12-Dec-2026 |
| Customers cannot obtain admin/operator roles by sign-up | Ready | `RoleLoginAndAccessIT` (sign-up sending admin roles) |
| Admin account provisioning by Super Admin only, no password known to anyone | Ready | `POST /api/admin/users/staff` (`SUPER_ADMIN`), audit `STAFF_ACCOUNT_CREATED` |
| First production Super Admin | Gap | No bootstrap; needs an audited one-time SQL runbook (go-live checklist) |
| City-level data isolation for City Admin | Ready | `admin_city_scopes`, `scope.checkCity(...)` in driver/vehicle/ride/fare services; tests in `RoleLoginAndAccessIT` |
| Operator isolation (operator id from staff record) | Ready | `OperatorAccess`; `BusBookingIT` |
| Support Admin menu vs API mismatch (Routes) | Partial (cosmetic) | Menu shows Routes; API answers 403 |

## 2. Passwords, OTP, sessions

| Check | Status | Evidence |
|---|---|---|
| BCrypt password hashes, rule 8–72 with letter + number | Ready | `SecurityConfig` (BCrypt 10), `AuthService` |
| Lockout after 5 wrong passwords (15 min) | Partial | In memory per instance – fine for one instance; lost on restart |
| OTP hashed, 5 min validity, 5 attempts, 30 s resend, 5 per hour per phone | Ready | `OtpCode.codeHash`, `AuthService` (MAX_OTP_PER_HOUR = 5) |
| Fixed test OTP `123456` only for `test_account` users in `testing` | Ready | `application.yml` testing profile only |
| JWT secret required (≥ 64 chars) outside testing; testing key refused | Ready | `JwtService` |
| Refresh tokens hashed and rotated; logout revokes server session | Ready | `UserSession.refreshTokenHash`, `AuthService` rotate; `AuthFlowIT` |
| Suspension signs out everywhere; roles re-read per request | Ready | `JwtAuthFilter`, `revokeAll` |
| Admin two-factor sign-in | Gap | Not built (recommended after pilot start) |

## 3. Rate limiting and abuse

| Check | Status | Evidence |
|---|---|---|
| Per-IP limits (auth 20/min, API 600/min) | Partial | `RateLimitFilter` uses `getRemoteAddr()` → behind Nginx every user has the proxy's IP (gap G4). Must fix before go-live |
| Nginx `limit_req` layer | Gap | Planned in AWS_DEPLOYMENT_PLAN.md |
| SMS pumping protection | Partial | Per-phone limits exist; add per-IP Nginx limit on `/api/auth/otp/send` and a daily SMS budget alert |

## 4. Payments and bookings

| Check | Status | Evidence |
|---|---|---|
| Amounts calculated on the server | Ready | `PaymentService.create` from booking/ride totals |
| Idempotency key on payment creation | Ready | `IDEMPOTENCY_KEY_REQUIRED/REUSED` |
| No double seat booking (row locks, holds, expiry) | Ready | `BusBookingIT` concurrency tests |
| FriendlyRide overbooking prevented | Ready | `FriendlyRideIT` (8 concurrent accepts on 3 seats → 3) |
| Refund limits, locking, audit | Ready | `PaymentService.refund` |
| Sandbox refused outside testing | Ready | `SandboxPaymentGateway` constructor check |
| Real gateway signature verification + webhook (idempotent events) | Gap | No adapter / webhook (gap G2) |
| Reconciliation report | Ready | `/api/admin/payments/reconciliation` |

## 5. Verification and sensitive documents

| Check | Status | Evidence |
|---|---|---|
| Driver documents reviewed by admins, never auto-approved | Ready | `DriverIT`; document states |
| Vehicle approval separate from driver | Ready | `AdminDriverController` vehicle review |
| Document upload type by content, 5 MB limit, random names, path check | Ready | `DocumentStorage` |
| Documents served only to owner or admin of the city, `no-store` | Ready | `DriverController`/`AdminDriverController` file endpoints |
| Documents encrypted at rest | Partial | Depends on disk/bucket encryption in AWS (enable on bucket; Lightsail disks – to verify) |
| Operator approval by Super Admin | Ready | `/api/admin/bus/operators/{id}/status` |
| Aadhaar not collected | Ready | Identity proof is "any government ID" |

## 6. Audit, data and privacy

| Check | Status | Evidence |
|---|---|---|
| Audit log of admin/operator changes with reason | Ready | `audit_logs`, `AuditService` |
| Audit log records real client IP | Gap | Same proxy issue as rate limits (G4) |
| Account deletion (anonymisation) | Ready | `AccountController` delete |
| No production use of test data | Ready by design | Seeders `@Profile("testing")`, testdata migrations only in testing profile |
| Privacy policy, retention schedule, DPDP Act notice/consent | Gap | Not written |
| Logs free of OTPs/passwords in production | Partial | `LogSenders` writes SMS text (testing only); production SMS adapter must not log message text |

## 7. Infrastructure and operations

| Check | Status | Evidence / plan |
|---|---|---|
| HTTPS everywhere | Gap | Nginx + Let's Encrypt (plan) |
| Production CORS origins | Gap | Hard-coded localhost (G3) |
| Database not publicly reachable; least-privilege DB roles | Gap | Managed DB public mode off; separate owner/app roles (plan) |
| Secrets outside Git and logs | Ready (repo) / Gap (prod store) | No secrets in repo; prod env file + password manager (plan) |
| Automated backups + PITR | Gap | Managed DB + nightly dumps (plan) |
| Restore tested | Gap | Monthly restore drill (plan) |
| Monitoring and alerts | Gap | Lightsail alarms + uptime check (plan) |
| Health endpoint | Ready | `/actuator/health`, only health/info exposed |
| Disaster recovery runbook | Gap | To write with the deployment scripts |

## 8. Dependencies and vulnerabilities

| Component | Result (13-Dec-2026) | Action |
|---|---|---|
| admin-web, operator-web, customer-web (`npm audit`) | 8 findings each: **react-router / react-router-dom 6.28.0 – high** (open redirect / XSS advisories; full fix needs 7.18.3+); **vite 5.4.11 – high**, **vitest 2.1.8 / tinypool – critical**, esbuild – moderate (development tools only, not shipped to users) | Upgrade react-router-dom (6.30.x fixes some; v7.18.3+ fixes all), Vite and Vitest; re-run 92 web tests |
| scripts/docs-pdf | 0 findings | – |
| Backend (Maven) | Not scanned (no scanner in CI) | Add OWASP Dependency-Check or GitHub Dependabot |
| Flutter (pub) | Not scanned | Dependabot for pub, `flutter pub outdated` review |
| Android | `minSdk` 24; cleartext allowed in testing build | Production flavor HTTPS only |

## 9. Summary

Application-level security (roles, scopes, passwords, OTP, sessions, booking integrity, document access, audit) is **strong and tested**.
Production blockers are in **configuration and integration**: proxy-aware client IP (G4), CORS origins (G3), HTTPS/hosting, gateway webhook (G2),
SMS (G1), backups/monitoring, the react-router upgrade (G6) and legal privacy documents.
