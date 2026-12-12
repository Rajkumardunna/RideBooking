# 13 – Testing Report

Simple English. Every number here is copied from a real test log in `builds/reports/`. Nothing is counted as passed without a log.

## 1. How the backend is tested

- Automated tests run the **real backend** against a **real PostgreSQL** database (embedded, testing profile), with all migrations and test data.
- Each run makes a fresh database. It is created by copying a known-good empty cluster (`D:\DevTools\pgdata\template`),
  because PostgreSQL's own `initdb` kept failing on this PC (see `16_Known_Issues.md`).
- Command: `scripts\backend-mvn.ps1 -Goals test -BuildDir target-full -Log builds\reports\mvn-full-clean.log -Extra "-Drb.test.pgdir=D:/DevTools/pgdata/<new folder>"`.
- Payments use the **sandbox** gateway only. No real money, no real SMS.

## 2. Backend results

### Run A – 11-Dec-2026 20:27 (`builds/reports/mvn-support.log`)

| Test class | Tests | Passed | What it proves |
|---|---|---|---|
| AuthFlowIT | 6 | 6 | Register with OTP, login, token refresh, logout, wrong password, password reset logs out other devices, fixed test OTP, suspended user blocked at once, account deletion anonymises data |
| PermissionsIT | 4 | 4 | Customers cannot use admin APIs; only Super Admin changes settings (reason + audit); City Admin sees only own city; Driver/Operator roles only through approval |
| AppConfigAndDashboardIT | 3 | 3 | App config is public and follows Admin settings; dashboard for Super Admin and City Admin |
| I18nIT | 3 | 3 | Languages and texts; drafts hidden until published; English fills gaps; language permissions |
| RealtimeIT | 2 | 2 | Live connection needs login; publisher never breaks a request |
| ChatbotIT | 4 | 4 | Role-specific answers in English and Telugu; unknown question offers a support ticket; admin manages answers |
| SafetyIT | 4 | 4 | Max 5 trusted contacts; SOS raise → acknowledge → resolve with audit; "I am safe"; block and report |
| SupportTicketIT | 3 | 3 | Ticket life cycle and permissions; driver category checks; assign only to support staff |
| BusBookingIT | 13 | 13 | Booking + sandbox payment + QR; **two people booking the same seat → only one wins**; expired seat hold released; payment failure releases seats; late payment refunded automatically; cancellation tiers; operator cancel → 100% refund; resale + QR swap; waitlist; duplicate boarding rejected; operator isolation; price frozen; ladies seats |
| DriverIT | 4 | 4 | Document approval gives DRIVER role, vehicle approved separately; expired subscription blocks going online; settlements; City Admin scope |
| FriendlyRideIT | 5 | 5 | Trip rules and search; price offer/counter/accept; offers expire; **8 people on a 3-seat trip → exactly 3 bookings**; rating after the trip |
| LocalRideIT | 6 | 6 | Service area check; nearest driver, next driver on timeout/reject, NO_DRIVER; full ride with OTP, cash, ledger, ratings, share link; cancellation fees; fare change audited and city-scoped |
| FareCalculatorTest | 8 | 8 | Normal, minimum, peak, night across midnight, overlap, waiting charge, discount and dues, bad settings ignored |
| **Total** | **65** | **65** | 0 failures, 0 errors, 0 skipped |

Note on run A: Maven printed **BUILD FAILURE** although all 65 tests passed. The cause was in the test runner, not the
app: an outside thread-dump request wrote into the test process's output channel after the tests had finished
(`Corrupted channel … threaddump`, file `*.dumpstream`). A clean run is needed to close this (run B below).

### Run B – final clean full run, 12-Dec-2026 01:32 (`builds/reports/mvn-full-final.log`)

Fresh build folder (`target-full` emptied with `mvn clean` first) and a fresh database.

**Result: Tests run: 65, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS** (total time 4 min 30 s). Same 13 classes and counts as run A.

How the BUILD FAILURE of run A was fixed:
1. The test process now refuses outside "attach" requests (`-XX:+DisableAttachMechanism` in `pom.xml`). Before, an outside
   thread-dump tool wrote an error message into the channel Maven uses to talk to the test process, so Maven marked the
   build failed even though all tests passed.
2. The embedded PostgreSQL start wait was raised from 10 s to 120 s. A run on 01:13 failed at start-up because the PC was
   busy building the APK ("Gave up waiting for server to start after 10000ms").

Two earlier attempts are kept as evidence: `mvn-full-clean.log` (start-up timeout, fixed by 2) and `mvn-full-clean2.log`
(all 65 passed per `surefire-reports`, but Maven was stopped by an outside interrupt before it printed its summary).

## 3. Web dashboards and mobile app

WEB_AND_MOBILE

## 4. Not tested yet (honest list)

- Real payment provider, real SMS/e-mail/push, payouts to bank, insurance, maps road distance → **BLOCKED** (need outside accounts; see 16).
- Backend features built without an automated test are marked **IMPLEMENTED** in the module documents
  (`docs/modules/*.md`), for example: bus offers, loyalty, corporate, operator analytics, bonus evaluation, document-expiry job.
- Load and performance testing: not done.
- Security penetration testing: not done (only automated permission tests).
