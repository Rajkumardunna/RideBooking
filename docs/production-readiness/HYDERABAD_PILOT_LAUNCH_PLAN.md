# RideBokking – Hyderabad Pilot Launch Plan (2027)

Prepared: 13-Dec-2026. Dates are **targets** that depend on the approvals in §8 and on business registrations outside the software.

## 1. Readiness score today: 46 / 100

| Area (weight) | Score | Evidence |
|---|---|---|
| Features for the three services (20) | 17 | All flows built and tested in testing (BookTheBus, LocalRide, FriendlyRide, support, SOS); gaps: app return date, rescheduling |
| Automated tests (10) | 9 | Backend 89, web 92, end-to-end 94, Flutter 42, CI on every push |
| Application security (15) | 12 | Roles, scopes, OTP/password rules, sessions, booking integrity, audit – tested; gaps: admin 2FA, client IP behind proxy |
| Production configuration (10) | 3 | Production profile guards (JWT, sandbox, test data) exist; CORS, forwarded IP, `uat` profile, first Super Admin missing |
| Integrations (15) | 1 | SMS, payment gateway + webhook, email, push, maps provider all missing (log/sandbox only) |
| Infrastructure and operations (15) | 1 | No hosting, HTTPS, backups, monitoring, deploy scripts (only an unused Dockerfile) |
| Android/web release (10) | 2 | Signed testing APK pipeline; no production identity, AAB, HTTPS-only flavor; react-router vulnerabilities |
| Legal/compliance (5) | 1 | Account deletion exists; no privacy policy, terms, DLT, aggregator clarity |
| **Total (100)** | **46** | Ready for a UAT environment; **not ready for public production** |

## 2. Missing requirements and blockers (ordered)

1. Business setup: company/GSTIN, bank account (needed for gateway KYC, DLT entity, Play organisation account). **External.**
2. SMS: provider adapter + DLT entity, header and templates (G1). Without it nobody can sign up in production.
3. Production configuration fixes: forwarded client IP (G4), CORS origins (G3), `uat` profile (G8), first-Super-Admin runbook (G10).
4. Payment gateway adapter + webhook with signature verification (G2). Bus booking needs online payment; LocalRide can start cash-only (decision D8).
5. Hosting: AWS account, Lightsail resources, domain, HTTPS, backups, monitoring (G13).
6. Android production flavor, HTTPS only, AAB, Play account and closed test (G5).
7. Web dependency upgrades (react-router, Vite, Vitest) (G6).
8. Map tiles and search provider for production (G7).
9. Legal: privacy policy, terms, refund policy, operator and driver agreements, grievance officer; Telangana aggregator/bike-taxi position (G16).

## 3. Phases

| Phase | Target window | Work | Exit gate |
|---|---|---|---|
| 0. Decisions and business setup | Jan 2027 | Approvals D1–D12; company/GST/bank; legal drafts started; DLT entity registration; Play organisation account | Approvals recorded |
| 1. Code readiness (no new features) | Jan–Feb 2027 | G3, G4, G8, G10 fixes; SMS adapter; gateway adapter + webhook; Android flavors + AAB job; react-router/Vite upgrades; deploy/backup scripts; all tests green | CI green; security checklist items for code = Ready |
| 2. UAT on AWS | Feb–Mar 2027 | Lightsail UAT; DLT SMS to tester allowlist; gateway test mode; UAT accounts for 2 operators, 5 drivers, 10 customers; restore drill | UAT sign-off by owner (checklist in §5) |
| 3. Production build-out | Mar 2027 | PROD Lightsail + managed DB + bucket; DNS/HTTPS; monitoring; first Super Admin; City Admin Hyderabad; Support Admin | Go-live checklist complete |
| 4. Closed pilot | Mar–Apr 2027 | Play closed track (≥ 12 testers × 14 days if required); real bookings with selected operators; LocalRide limited zone and hours | No critical incidents for 14 days |
| 5. Controlled public pilot | Apr–Jun 2027 | Play production staged rollout; 2–3 operators, 3–6 routes; 30–50 drivers in 1–2 zones; FriendlyRide on HYD ↔ VJA/WGL/TPTY | Weekly KPI review (§6) |
| 6. Review | Jul 2027 | Decide scale-up, pricing, commission, infrastructure upgrade | Owner decision |

## 4. Pilot scope

* City: Hyderabad only (other cities stay configured but inactive for LocalRide; bus/FriendlyRide routes from Hyderabad).
* Services: BookTheBus (online payment), LocalRide (cash first, online after gateway is live), FriendlyRide (direct payment to driver).
* Roles: 1 Super Admin (owner), 1 City Admin (Hyderabad), 1–2 Support Admins, operator owners and staff, drivers, customers.
* Operating hours for LocalRide: daytime first (e.g. 07:00–22:00) using the service-hours setting, extended after safety review.

## 5. UAT sign-off checklist

- [ ] Sign-up with real DLT OTP (allowlisted numbers), password reset, six role logins on HTTPS domains
- [ ] Operator onboarding → approval → layout, bus, route, trip → customer books with gateway test mode → QR boarding → cancellation refund via gateway test refund
- [ ] LocalRide: two phones (customer + driver) on mobile data, offer, OTP start, complete, cash and online (test mode)
- [ ] FriendlyRide: publish, negotiate, accept, complete
- [ ] SOS and support ticket flows; trusted contact SMS (allowlist)
- [ ] Restore drill from backup; rollback drill of the backend
- [ ] No test data or `900000` numbers in UAT/PROD

## 6. Pilot KPIs (targets are assumptions to calibrate)

| KPI | Pilot target [assumption] |
|---|---|
| Crash-free sessions (Play vitals) | ≥ 99 % |
| API availability (uptime check) | ≥ 99 % monthly |
| Payment success rate (gateway) | ≥ 95 % |
| Double bookings | 0 |
| SOS acknowledged | < 5 minutes |
| Ticket first response | < 2 hours |
| Online seats per month | ≥ 257 (tech break-even, see unit economics) |
| Active drivers per day | ≥ 20 |

## 7. Team and responsibilities (minimum)

Owner (Super Admin, approvals), developer/operations (deployments, monitoring, backups), operations/support person (City/Support Admin, onboarding,
SOS handling), legal/accounting adviser (part-time).

## 8. Ordered list of decisions requiring approval

| # | Decision | Recommendation | Cost impact |
|---|---|---|---|
| D1 | Approve this plan's architecture: Lightsail Mumbai, 4 GB app + managed PostgreSQL 2 GB + UAT 2 GB; no Redis/microservices for the pilot | Approve | ≈ ₹8,043/month AWS incl. GST |
| D2 | Open the AWS account (AWS India billing with GSTIN, root MFA, budget alert ₹10,000) | Approve when business setup is done | ₹0 until resources are created |
| D3 | Brand domain name and registrar | Pick a `.in` (and optionally `.com`) | ₹600–1,100/year each |
| D4 | Business entity for DLT, gateway KYC and Play organisation account | Use the company (not a personal account) | external |
| D5 | Production Android package name | `com.ridebokking.app` (permanent) | – |
| D6 | UAT app channel: testing APK vs Play internal track | Play internal track with production flavor pointed at UAT | – |
| D7 | SMS provider + DLT operator portal + sender header | Shortlist MSG91 / Gupshup; written quotes | ≈ ₹5,900 one-time + ≈ ₹0.15–0.25/SMS |
| D8 | Payment gateway | Razorpay or Cashfree after quotes; test mode in UAT | ~2 % + GST per transaction |
| D9 | Map/search/routing provider | Google Maps Platform or Ola Maps with budget caps | free tier in pilot (to verify) |
| D10 | Code changes in §2 item 3, 4, 6, 7 (no feature changes) | Approve as one "production readiness" work package | developer time |
| D11 | Publish to Google Play (internal → closed → production) | After UAT sign-off | US$25 one-time |
| D12 | Commission and fee policy (bus %, booking fee ownership, subscription prices) | 8–10 % bus, keep 0 % LocalRide commission, subscriptions | revenue |
| D13 | LocalRide vehicle types at launch given Telangana rules (bike taxi) | Start with auto/cab if bike-taxi status is unclear; legal advice first | – |
| D14 | Uptime monitoring service (third-party account) | A free external uptime checker or CloudWatch | ₹0–small |
| D15 | Enable live SMS and live payments in PROD | Only after D4, D7, D8 and UAT sign-off | per use |
| D16 | Public production launch | After closed pilot gate | – |
