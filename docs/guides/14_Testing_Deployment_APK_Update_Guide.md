---
title: Testing, Deployment, APK Installation and Update Guide
subtitle: Starting the platform, running every test suite, installing and updating the Android app, and what Live deployment needs
guide: 14
---

# 1. Purpose and who uses it

For the developer or administrator who runs RideBooking on the development PC, checks it, installs the testing app on phones and prepares a later Live release.
Everything here is the **testing** environment: test accounts, sandbox payments, log-only SMS, nothing deployed to the internet.

| Item | Value |
|---|---|
| Project folder | `D:\Claude_Projects\RideBokking` |
| Required access | Windows account on the development PC; GitHub repository access for cloud builds |
| Test accounts | Listed in `README.md` (password there; OTP `123456` for test numbers only) |

# 2. Starting the platform

```powershell
powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1
```

* Checks PostgreSQL (port 5432) and the database password variable `RB_TEST_DB_PASSWORD` (value never shown).
* Starts the backend (`ridebokking_dev`) and the three web apps if they are not running, waits for health checks and prints the PC and phone addresses.
* `-Status` only checks, `-Rebuild` rebuilds the backend first, `-Stop` stops only what the script started.
* Logs: `builds\reports\backend-run-pg18.log`, `builds\reports\start-*.log`.

| What | Address |
|---|---|
| Customer website | `http://localhost:5175` |
| Operator portal | `http://localhost:5174` |
| Admin portal | `http://localhost:5173/super-admin`, `/city-admin`, `/support-admin` (all roles: `/`) |
| Backend health | `http://localhost:8080/actuator/health` |
| From a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:<port>` (allow Java and Node.js on Private networks in Windows Firewall) |

One-time setup on a new PC: PostgreSQL 18 with role `rb_test` owning `ridebokking_dev`; its password in the Windows user variable `RB_TEST_DB_PASSWORD`;
Java 21; Node.js; `npm ci` in `admin-web`, `operator-web`, `customer-web`.

# 3. Testing

| Suite | Command | Last result (12-Dec-2026) |
|---|---|---|
| Backend integration tests on real PostgreSQL (uses and empties only `ridebokking_it`) | `powershell -ExecutionPolicy Bypass -File scripts\backend-test-pg18.ps1` | 89 passed |
| Admin portal | `cd admin-web; npm test` | 42 passed |
| Operator portal | `cd operator-web; npm test` | 31 passed |
| Customer website | `cd customer-web; npm test` | 19 passed (re-run after the password hint change in this documentation work) |
| Whole platform end to end (backend running) | `node tests/e2e/platform-e2e.mjs` | 94 passed |
| Flutter analyze, 42 Flutter tests, signed APK | GitHub Actions `testing-build` | passed for commit `7e43354` |

Backend test classes: `AuthFlowIT`, `RoleLoginAndAccessIT`, `PermissionsIT`, `PublicGuestAccessIT`, `AppConfigAndDashboardIT`, `BusBookingIT`,
`BusRouteTripAdminIT`, `DriverIT`, `LocalRideIT`, `FriendlyRideIT`, `RideReportsIT`, `PlacesAndAccessIT`, `I18nIT`, `RealtimeIT`, `ChatbotIT`, `SafetyIT`,
`SupportTicketIT`, plus unit tests such as `FareCalculatorTest`.

The end-to-end script signs in with the test accounts, creates clearly named "E2E" records, cancels them and turns its test route off at the end. It never deletes data.
Flutter cannot run on this PC because Windows Smart App Control blocks its unsigned tools (Smart App Control stays on), so Flutter checks and the APK run in the cloud build.

## Manual check list (used for this guide)

1. Each of the six roles signs in on its own portal or app; a wrong portal explains where to go.
2. Customer: bus search → seats → sandbox payment → QR ticket → cancel shows refund.
3. LocalRide prices and fare details in Hyderabad; FriendlyRide search Hyderabad → Vijayawada.
4. Driver: documents status, subscription, earnings; pending driver shows *0 of 5 documents approved*.
5. Operator: trips, passengers, boarding scan; admin: Bookings & Rides shows the booking.

# 4. Cloud build (GitHub Actions `testing-build`)

Runs on every push to `main`: backend tests on PostgreSQL; `npm ci`, tests and build of the three web apps; Android NDK; `flutter analyze` and tests;
builds the testing APK signed with the fixed testing key from repository secrets; records version, size, SHA-256 and signer; uploads the artifact
`RideBooking-Test-APK`. Downloaded builds are kept under `builds\testing\ci-<commit>-run<id>\`.

# 5. Installing the Android app

**Latest testing APK**

| Item | Value |
|---|---|
| File | `builds\testing\ci-7e43354-run48988369599\RideBokking-Test-APK\RideBokking-Test-0.2.2.apk` |
| Version | 0.2.2 (build 5), package `com.ridebokking.test` |
| Size | 61,395,503 bytes |
| SHA-256 | `0f8ec8f816a7f16e0de65a4a1d4f1341a1bfb71fe0d4ceff8a8dda6c4c69bdcb` |
| Signing certificate SHA-256 | `FD:F1:43:12:F4:77:CD:7A:3C:FA:B8:39:AD:1D:04:5F:8E:7C:57:07:69:C7:7C:78:9F:99:D0:33:7A:8D:E3:4B` (fixed testing key) |

**Check the file** (PowerShell):

```powershell
Get-FileHash .\RideBokking-Test-0.2.2.apk -Algorithm SHA256
```

**Install on a phone**

1. Copy the APK to the phone and tap it. Allow *Install unknown apps* only for the app you opened it from. Keep Play Protect on.
2. Builds from 0.1.0 (build 1) onwards install over each other and keep sign-in and data. A build from before 12-Dec-2026 (throwaway keys) must be uninstalled once.
3. Open the app → Profile → **Server address** → `http://<PC Wi-Fi address>:8080` (emulator: `http://10.0.2.2:8080`).

**Install on the emulator** (Android SDK `adb`): `adb install -r <apk>` (the `-r` keeps data). Verified on 12-Dec-2026: 0.2.2 installed over 0.2.1 on the Android 16
emulator, still signed in, language and trips kept.

![Sign-in after installing](images/app-login.jpg)

# 6. Updating the app

**DEV builds:** the DEV build publishes the APK at one permanent link and the update notice follows it by itself
(see `docs/25_Google_Search_and_App_Download_Guide.md`, section 1). The steps below are the manual way.

1. Raise the version in `mobile-app/pubspec.yaml` **and** `mobile-app/lib/core/app_update.dart` (a test fails if they differ); the build number must go up.
2. Push to `main`; the cloud build produces the signed APK and its SHA-256.
3. Put the APK at an https address you control (not done yet; needs your approval for hosting).
4. Super Admin → System Configuration: `app.latest_version`, `app.latest_build`, `app.release_notes`, `app.apk_url`, `app.apk_sha256`, and
   `app.min_supported_version` (older apps must update).
5. Phones: Profile → version row (*Tap to check for updates*) shows *Update available* with notes and checksum; **Download** opens the link; Android asks the user to install.
   The app never installs anything by itself. Same package and same key, so data and sign-in stay.

![Update check in the app](images/app-update-check.jpg)

Note: in the testing database `app.latest_version` is still 0.1.0 and `app.apk_url` is empty, so phones are not offered 0.2.2 yet.

**Signing key**: stored in `%USERPROFILE%\.ridebokking-signing` and in GitHub secrets (backup steps in `docs/20_Platform_Setup_And_Delivery_Guide.md`, section 8).
Never replace it: a different key forces every tester to uninstall. Never put its passwords in files or chat.

# 7. Building these PDF guides

```powershell
cd scripts\docs-pdf
npm install
node screenshots.mjs     # portal and website screenshots (platform running); masks non-test numbers, emails and names, fails on any leak
node build-guides.mjs    # docs\guides\*.md -> docs\pdf\NN_*.pdf + RideBokking_Complete_Project_Documentation.pdf
node validate-pdfs.mjs   # opens every PDF, checks pages, headings, images and privacy
```

App screenshots were taken from the emulator with APK 0.2.2. All tools are free and use the installed Google Chrome.

# 8. Deployment (Live): prerequisites, not done

Each step needs your approval; nothing has been deployed.

1. A server or cloud account, a domain and HTTPS certificates.
2. A Live PostgreSQL database with backups, separate from `ridebokking_dev`.
3. Live secrets (`RB_JWT_SECRET`, database password, gateway keys) in a secret store, never in files. Production refuses to start without them.
4. `SPRING_PROFILES_ACTIVE=production`: turns off test data, the sandbox, the fixed OTP and log-only senders.
5. A Live Android package name and its own signing key (Play App Signing). The testing key must never sign a Live APK.
6. Payment gateway, SMS provider (DLT), push (Firebase), map tiles, geocoding and routing agreements.
7. Web builds with `VITE_API_BASE` set to the public backend, and that address added to the backend CORS list.
8. Privacy policy, terms and data-retention rules reviewed for India (DPDP Act).

`infrastructure/Dockerfile.backend` and `infrastructure/docker-compose.testing.yml` exist for a container setup of the **testing** stack only.

# 9. Common errors and troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| Script says the database password variable is missing | `RB_TEST_DB_PASSWORD` not set for your Windows user | Set it once in Environment Variables (user), open a new PowerShell |
| Port 8080 already in use | Another backend running | `START-RIDEBOKKING.ps1 -Status`, then `-Stop` |
| Phone cannot reach the PC | Different Wi-Fi, firewall, changed PC address | Same Wi-Fi, allow Private network, use the address the script prints |
| *App not installed* / package conflict | Old build signed with a throwaway key | Uninstall that old build once |
| App shows *cannot connect* | Wrong server address | Profile → Server address |
| Backend tests fail at start | PostgreSQL not running or `ridebokking_it` role missing | Start the PostgreSQL service |
| E2E script stops with 429 | Too many sign-ins in a minute | Wait one minute and run again |

# 10. Implemented, pending and blocked

| Item | Status |
|---|---|
| One-command start, status, stop | IMPLEMENTED AND TESTED |
| Backend, web, end-to-end and Flutter tests; cloud build with signed APK | IMPLEMENTED AND TESTED |
| Install over earlier builds with the fixed testing key | IMPLEMENTED AND TESTED (emulator) |
| In-app update check | IMPLEMENTED; not yet pointed at 0.2.2 (no hosted APK link) |
| Hosting the APK and the platform publicly | BLOCKED: needs your approval for a server or hosting |
| Play Store release | BLOCKED: needs a Live package name, signing key and developer account |
| Running Flutter on this PC | BLOCKED by Smart App Control (kept on by your rule); cloud build used instead |
