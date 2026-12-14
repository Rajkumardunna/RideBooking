# Development Recovery Report

Simple English. Date: 11-Dec-2026, 20:10 IST.

## 1. What happened

Five background workers (BookTheBus backend, Rides + Driver backend, Support/Languages backend,
Flutter app, Web dashboards) were stopped at about 15:30 because the Claude 5-hour usage limit was reached.
**None of them finished.** None of them wrote a final report. Everything below was checked from the
real files on disk, not from what the workers planned.

No file was deleted or overwritten during recovery.

## 2. Checks done

| Check | Result |
|---|---|
| Leftover java / postgres / node / dart processes | None running |
| Cut-off (half-written) source files: 214 Java/Dart/TS files checked for a proper ending | None found |
| Full backend compile, main + test code (`mvn test-compile`, log `builds/reports/mvn-target-recovery.log`) | **BUILD SUCCESS** (155 main source files) |
| Missing dependencies | None for the backend. Flutter packages were added (pubspec). admin-web npm install done (189 packages). |

## 3. Status by part

Status words: COMPLETED = built and tested. IMPLEMENTED = code exists, not tested yet.
PARTIAL = some code exists, important pieces missing. PENDING = not started.

### Backend

| Module | What exists (verified) | What is missing | Status |
|---|---|---|---|
| Core (auth, OTP, sessions, roles, account, audit, settings, cities, payments, notifications, admin users/settings) | All code, V1 + V1_1 migrations, 10 integration tests | Re-run after a test-only fix (last run 9/10 + 4/4) | COMPLETED except one re-run |
| BookTheBus | 25 entities, repositories, 14 services (operator, pricing, inventory, search, seat lock, booking + payment handler, cancellation, resale + payment handler, waitlist, loyalty, offers, QR, trip operations, business), migrations V2 + V2_1 | **No API controllers** (customer, operator, admin), **no test data**, **no tests**, scheduled jobs (seat-lock expiry, waitlist expiry, reminders) not found, no `docs/modules/BookTheBus.md` | PARTIAL |
| Driver (verification, vehicles, subscriptions, earnings, bonuses, settlements) | Entities, services, `DriverController` (17 APIs), `AdminDriverController` (32 APIs), document storage, V3 migration | No test data, no tests, no docs | IMPLEMENTED (untested) |
| FriendlyRide | Entities, service, controller (20 APIs) | No test data, no tests, no docs | IMPLEMENTED (untested) |
| LocalRide | Fare calculator, matching, service, controller (21 APIs) | No test data, no tests, no docs | IMPLEMENTED (untested) |
| Shared ride (ratings, trip share, block check) | Code + controller | No tests | IMPLEMENTED (untested) |
| Support, SOS, chatbot, languages, app-config, dashboard summary, WebSocket | Code, V4 + V4_1 migrations, 6 test classes (19 tests), `docs/modules/Support_Safety_Languages.md` | Last test run: **all 19 tests errored at application start** (cause must be found) | IMPLEMENTED (tests failing) |

### Mobile app (Flutter)

| Exists | Missing | Status |
|---|---|---|
| Theme, language helper (en/te/hi in code), token storage, API client, EverlastingLove intro once-per-day, login, register, home shell, payment screens, notifications, server address setting, profile, support home, SOS screen. Package ID `com.ridebokking.test` set. | All BookTheBus, FriendlyRide, LocalRide and Driver-mode screens; real tests (only the default sample test file exists); `flutter analyze`/`flutter test` not run; **no APK built** | PARTIAL |

### Web dashboards

| App | Exists | Missing | Status |
|---|---|---|---|
| admin-web | Login, shell, navigation, design system, pages for users, system settings/audit, cities/service areas, payments, notifications, dashboard; 2 test files; npm install done | Bus, rides, driver, support, language, chatbot pages; build and tests not run | PARTIAL |
| operator-web | API client, auth, UI components, seat layout editor, login, 2 test files | No `main.tsx` / `App` / pages → **cannot run yet** | PARTIAL |

### Documentation

| Exists | Missing |
|---|---|
| 01, 02, 04, 10 (draft by the web worker), 11, 12, 14, 15, 17, 18, modules/Support_Safety_Languages | 03, 05, 06, 07, 08, 09, 13, 16, module docs for bus/rides/driver/mobile/web, PDF versions |

## 4. Recovery plan (in this order)

1. Find why the support tests fail at start-up, fix, then run **all** backend tests together.
2. BookTheBus: add the missing controllers, scheduled jobs, test data and tests, using the existing services (no rewrite).
3. Rides + Driver: add test data and tests for the existing code; fix what the tests find.
4. Mobile app: add the module screens on top of the existing shell; run analyze and tests; build the Testing APK.
5. Web dashboards: finish operator-web entry/pages, add the module pages to admin-web; build and test.
6. Documents 03, 05, 06, 07, 08, 09, 13, 16 and PDF versions of all documents.

To stay inside usage limits, work will run with fewer workers at the same time than before.

## 5. Progress after recovery

| Time | Item | Verified result |
|---|---|---|
| 20:05 | Test database start-up fixed (copy of a known-good cluster instead of `initdb`) | PostgreSQL starts in ~15 s; all 8 migrations apply |
| 20:11 | Support start-up failure cause found: nested entity names | Fix in progress (see change log entry 4 — file restore needed after a lead-developer mistake) |
| ~20:30 | Rides + Driver: test data, tests, module docs added | `mvn-rides.log`: **23 tests, 0 failures, BUILD SUCCESS** (DriverIT 4, FriendlyRideIT 5, LocalRideIT 6, FareCalculatorTest 8) |

| ~20:27 | Support entities file restored with explicit entity names (8 entities) | Verified in source |
| 20:27 | Full backend test run (log `mvn-support.log`, all test classes present at that time) | **65 tests, 0 failures, 0 errors** (Auth 6, Permissions 4, AppConfig/Dashboard 3, I18n 3, Realtime 2, Chatbot 4, Safety 4, SupportTicket 3, BusBooking 13, Driver 4, FriendlyRide 5, LocalRide 6, FareCalculator 8). Maven still reported BUILD FAILURE because an outside thread-dump request disturbed the test process after the tests finished (`*.dumpstream`). To be confirmed by a clean final run. |

## 6. Honest notes

- Code that is not tested is marked IMPLEMENTED, never COMPLETED.
- The workers' own documents may describe plans. Where a document and the code disagree, the code is the truth;
  this report is based on the code.

## 7. Checkpoint before PC restart (12-Dec-2026, 05:20 IST, new PC)

All files are saved on disk. No build, test, download or file copy of ours is running. (The Windows service
`postgresql-x64-18` that is running is a separate PostgreSQL installation on this PC, not started by this project.)

**Changed or added since the move to the new PC** (details: doc 17, entry 6):
- Backend: `bus/web/BusAdminController.java`, `bus/web/BusOperatorController.java`, `bus/service/InventoryService.java`,
  `bus/repo/BusRepositories.java`, `localride/LocalRideRepositories.java`, `friendlyride/FriendlyRideRepositories.java`,
  new `ride/RideReportsController.java`; new tests `bus/BusRouteTripAdminIT.java`, `ride/RideReportsIT.java`.
- Admin web: `pages/OpsPages.tsx`, `pages/BusPages.tsx`. Operator web: `pages/FleetPages.tsx`, `pages/TripsPage.tsx`.
- Mobile: new `lib/features/bus/bus_account_screens.dart`, `lib/features/profile/profile_screen.dart`, `assets/l10n/app_en|te|hi.arb`,
  `android/local.properties`, `android/gradle/wrapper/gradle-wrapper.properties`.
- Scripts: `backend-mvn.ps1`, `run-backend.ps1`, `flutter-env.ps1`, `docs-pdf/api-doc.js`, new `scripts/wsl/*.sh`.
- Docs: 06 (regenerated), 16, 17, `modules/WebDashboards.md`, this report.
- Tools outside the project: `D:\DevTools\flutter` (3.50.3), `D:\DevTools\android-sdk` (with NDK 28.2.13676358), `D:\DevTools\downloads`.

**Verified on this PC:** backend compiles (Java 21); admin-web 27/27 and operator-web 23/23 UI tests pass.

**Not yet run (waiting for WSL Ubuntu):** backend test suite incl. the 2 new test classes; `flutter analyze` / `flutter test`
(new mobile screens are not compiled yet); Testing APK build; smoke tests; docs 03 and 13 result placeholders.

**Next steps after restart:** enable virtualization if `wsl --status` asks for it → `wsl --install -d Ubuntu-24.04` →
`bash /mnt/d/Claude_Projects/RideBokking/scripts/wsl/setup-ubuntu.sh` → `scripts/wsl/backend-test.sh` → `scripts/wsl/build-apk.sh`.

## 8. Final completion round (14-Dec-2026, cloud machine, nothing committed)

- Work continues on `dev_141226` from base commit `52f8df7`. All changes are in one cumulative patch (`cycle-0-7-cumulative.patch`) kept in the project files; the user commits after review.
- Added: Journey Begins splash, central branding and splash settings (V9), push token lifecycle, extra OTP, Razorpay, storage and branding tests, documentation updates.
- If a DEV-profile start fails with "Found more than one migration with version 7", the `backend/target` folder holds a stale copy of the old seed. Run `mvn clean package` (only the build output is deleted, never source).
- Not done here and still needed: hosted DEV verification, a real APK build (no Android SDK on the cloud machine), physical-phone testing, Razorpay test keys, object storage, Firebase.
