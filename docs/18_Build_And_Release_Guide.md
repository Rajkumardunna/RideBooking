# 18 – Build and Release Guide

Simple English. Last updated: 11-Dec-2026.

## 1. Two kinds of APK

| | Testing APK (now) | Live APK (later) |
|---|---|---|
| Package ID | `com.ridebokking.test` | `com.ridebokking.app` (check availability on Play Store first) |
| App name (launcher) | RideBooking | RideBooking |
| Backend | Built-in DEV HTTPS address (local builds: user enters address) | Production server (fixed HTTPS address) |
| Payments | Sandbox simulator | Real gateway |
| HTTP | Plain HTTP allowed (local PC) | HTTPS only |
| Signing key | Testing key (outside the project) | Release key (kept safe, backed up) |
| Status | Being built | **Not allowed until the user approves the Testing APK** |

Both can be installed on the same phone because the package IDs are different.

## 2. Build the backend

```
powershell -File scripts\backend-mvn.ps1 -Goals "package"
```
Output: `backend\target\ridebokking-backend-0.1.0-TESTING.jar`. Tests: `-Goals test`.

## 3. Build the web dashboards

In `admin-web` and `operator-web`: `npm install` then `npm run build`. Output: `dist/`.

## 4. Build the Testing APK

```
powershell -File scripts\flutter-env.ps1 -Cmd "build apk --release"
```
`flutter-env.ps1` sets Java 21, the Android SDK and the small git helper Flutter needs on this PC.
Copy the result to `builds\testing\` and record its SHA-256 in `builds\reports\apk-build.md`.
(Details of flavours/keys: `docs/modules/MobileApp.md`.)

iOS: cannot be built on Windows. Needs a Mac with Xcode and an Apple Developer account (BLOCKED).

## 5. Live release steps (only after user approval of the Testing APK)

1. Fix all issues found in testing.
2. Complete the security review (`12_Security_Documentation.md` section 9) and a penetration test.
3. Prepare the production database (empty, backups on).
4. Set up production infrastructure (`infrastructure/README.md`).
5. Get payment gateway approval and add the real gateway class.
6. Complete legal and operational checks (transport rules for carpooling and local rides,
   bus operator agreements, privacy policy, terms, insurance partner contract if used, GST).
7. Configure real SMS, email, push (Firebase), maps providers.
8. Build the production APK/AAB with `com.ridebokking.app`, HTTPS-only, release key.
9. Prepare store listing, privacy policy URL, release notes, support contacts.

## Building without WSL (PC with Smart App Control ON and no hardware virtualization)

**Android Testing APK (cloud).** The workflow `.github/workflows/testing-build.yml` runs on GitHub's Linux machines.
It runs the backend tests on PostgreSQL 14, the admin/operator dashboard tests and builds, Flutter analyze and tests,
and builds the Testing APK (`com.ridebokking.test`, debug-signed, sandbox payments only). Push to a **private** repository's
`main` branch (or start it by hand under Actions). Download the `RideBooking-Test-APK` artifact (APK + `SHA256.txt`)
into `builds\testing\`. No secrets are needed or stored in the repository.

**Backend tests on the installed PostgreSQL 18.** One-time setup in pgAdmin: login role `rb_test`, database `ridebokking_it`
owned by it, and the role's password in the Windows user variable `RB_TEST_DB_PASSWORD`. Then run:

    powershell -File scripts\backend-test-pg18.ps1

The test database is emptied and rebuilt by Flyway on every run. The log is `builds\reports\mvn-pg18-test.log`.
The password is passed only through the process environment and is never written to the log.

## 6. DEV APK (talks to the hosted DEV API)

Version 0.3.0 build 6, package `com.ridebokking.test`.

**GitHub Actions (preferred):** set the repository variable `RB_DEV_API_URL` to the `https://` address of the DEV API,
then run workflow **dev-build** with target `android-dev-apk`. The APK is attached to the run as an artifact.

**On the PC:**
```
cd mobile-app
flutter build apk --release --dart-define=RB_API_BASE=https://<dev-api-host> --dart-define=RB_ENV=DEV
```
Record the SHA-256 of `build\app\outputs\flutter-apk\app-release.apk` in `builds\reports\apk-build.md`.

The cloud machine used for the 14-Dec-2026 work has no Android SDK, so no APK was built there.
iOS still needs a Mac with Xcode and an Apple Developer account (signing).
