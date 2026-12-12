# Mobile App (Flutter) – RideBokking Test

One Flutter app for customers and drivers (driver mode is a switch in Profile).
Code: `mobile-app/`. This document describes the **TESTING** build only. No Live build has been made.

Status words: **COMPLETED** = built and covered by an automated test; **IMPLEMENTED** = built against the real backend API, compiles and passes `flutter analyze`, but not yet clicked through on a phone against a running server; **PENDING** = not built; **BLOCKED** = needs something from outside.

Last updated: 12 Dec 2026.

## 1. Build facts

| Item | Value |
|---|---|
| App name / id | RideBokking Test / `com.ridebokking.test` (Android and iOS) |
| Version | 0.1.0 (build 1) |
| Android | minSdk 24 (Android 7.0), release build signed with the local **debug** key (testing only) |
| Server | Settings → Server address. Default `http://10.0.2.2:8080` (emulator → PC). Plain HTTP is allowed **only** in this testing build (`android/app/src/main/res/xml/network_security_config.xml`). |
| Flutter | 3.50.3, Material from the `material_ui` package |
| Packages | http, provider, shared_preferences, flutter_secure_storage, qr_flutter, flutter_map + latlong2 (OpenStreetMap), geolocator, image_picker, intl. No Firebase. |
| APK | see `builds/reports/apk-build.md` |

## 2. How the app is built (simple view)

- `lib/core/api_client.dart` – all server calls. Adds the login token, refreshes it once on 401, turns errors `{code, message}` into friendly text.
- `lib/core/app_state.dart` – logged-in user, app config (`/api/public/app-config`), theme, accent, language, driver mode. Theme/accent/language changes are saved to `/api/me`.
- `lib/core/l10n.dart` + `assets/l10n/app_en|te|hi.arb` – all text. Server text from `/api/public/i18n/{lang}` overrides the built-in text.
- Tokens are kept in the phone's secure storage (Android Keystore / iOS Keychain), never in normal settings.
- `lib/features/...` – one folder per area (auth, bus, friendly, local, driver, payment, support, profile, settings, intro).

## 3. Feature status

| Area | Feature | Status |
|---|---|---|
| App | Light / dark / phone theme, 5 accents (TEAL, INDIGO, CORAL, AMBER, EMERALD) | COMPLETED (theme switch widget test) |
| App | English, Telugu, Hindi from ARB files; server overrides; saved to `/api/me` | COMPLETED (language switch widget test). Telugu and Hindi files cover the main screens (about 110 texts each); other texts fall back to English until translated. |
| App | EverlastingLove intro: short scrolling greeting, at most once a day, Admin flag respected, never the app name | COMPLETED (unit + widget test) |
| App | TESTING ribbon on every screen; server address setting | IMPLEMENTED |
| App | Loading / empty / error-with-retry states, screen-reader labels on seats, buttons and SOS | IMPLEMENTED |
| Auth | Register with OTP (testing OTP shown), login by password or OTP, forgot password | IMPLEMENTED; form validation COMPLETED (login widget test) |
| Auth | Token refresh on 401, session expiry, logout | COMPLETED (api client unit tests) |
| Account | Profile edit, change password, devices/sessions (log out a device), delete account, payment history | IMPLEMENTED |
| Payments | Method list from app-config; **Test payment** screen calls `/api/payments/{ref}/sandbox/complete` (success or failure). Real gateway: the app says "not available yet". | IMPLEMENTED |
| BookTheBus | Search, popular routes, recent searches, offers, alternative dates, sort and filters | IMPLEMENTED |
| BookTheBus | Seat map (decks, sleeper/seater, ladies seats, booked-by-woman marker, held seats), max 6 seats | COMPLETED (seat rules unit tests + seat map widget test) |
| BookTheBus | Seat hold (`/lock`, release on back), passengers, ladies-seat check, boarding/dropping, offer code, loyalty points, fare quote, booking, payment | IMPLEMENTED |
| BookTheBus | E-tickets with QR (`RBT:` + token, drawn on the phone), my bookings, cancel with refund preview (full or per passenger), tracking, rating | IMPLEMENTED |
| BookTheBus | Ticket resale (sell / buy / withdraw), waitlist join | IMPLEMENTED |
| BookTheBus | Saved passengers list screen, corporate invoices, loyalty history screen | PENDING (the booking form can save a passenger; no separate screens yet) |
| BookTheBus | Travel insurance | BLOCKED (backend has no insurance partner; app shows "not available yet") |
| FriendlyRide | Search, trip details with price cap, seat request with own price, counter / accept / cancel, price history, share, rate | IMPLEMENTED |
| LocalRide | OpenStreetMap pickup/drop, estimate for BIKE/AUTO/CAB with fare breakdown, cash or online, booking | IMPLEMENTED |
| LocalRide | Live ride screen (polls every 4 s): status, ride OTP, driver, vehicle, ETA, cancel, share, SOS, pay online, rate | IMPLEMENTED |
| Driver | Start registration (city), vehicles, document photo upload with expiry, submit, status and admin notes | IMPLEMENTED |
| Driver | Online/offline with reasons from `/online/check`, location every 20 s, offer card with countdown, accept/reject | IMPLEMENTED |
| Driver | Ride steps: arrived → start with OTP → complete → cash collected → rate | IMPLEMENTED |
| Driver | FriendlyRide trips: create, requests, accept/counter/reject, start/complete/cancel, rate passenger | IMPLEMENTED |
| Driver | Earnings (daily/weekly/monthly, ledger, settlements), subscription plans + test payment, bonuses, settlement cycle | IMPLEMENTED |
| Support | Chat assistant (`/api/chatbot/ask`), tickets (create, reply, close) | IMPLEMENTED |
| Safety | SOS with location, trusted contacts, "I am safe", emergency number from config. Text says response is **not guaranteed**. | IMPLEMENTED |
| Notifications | In-app inbox from `/api/notifications`, mark as read | IMPLEMENTED |
| Notifications | Push notifications | BLOCKED (no Firebase project; not added) |
| Bus operator / boarding scan in the app | | PENDING (operator tools are in the admin web side; not part of this app yet) |
| iOS | Bundle id `com.ridebokking.test`, location/camera/photo permission texts in Info.plist | IMPLEMENTED; **iOS build BLOCKED** (needs a Mac with Xcode) |

## 4. Tests (real results)

Command: `flutter test` (log `builds/reports/flutter-test.log`) – **26 tests, 26 passed, 0 failed** (12 Dec 2026).

- `test/unit_test.dart` (21): money/duration/phone formatting, intro once-per-day rule (4), app-config / user / payment / seat JSON parsing, Spring page parsing, seat selection rules and ladies rule, text fallback and server override, API client with a fake server (error codes, token refresh and retry, failed refresh ends the session, Idempotency-Key + language headers, network error).
- `test/widget_test.dart` (5): login validation, language switch (EN → TE → HI), theme switch, seat map selection (free / booked / ladies seat, total), EverlastingLove intro shown once per day.

`flutter analyze`: **No issues found** (log `builds/reports/flutter-analyze.log`).

A widget test found a real bug (theme buttons had an infinite minimum width and crashed inside rows); it was fixed in `lib/ui/theme.dart`.

Not done yet: tapping through every screen on the emulator against a running backend (manual smoke test).

## 5. Things the backend does not offer yet (app shows "not available yet" or leaves it out)

- Push notification sending (`POST /api/me/push-token` exists, but there is no push provider).
- A real payment gateway (only the sandbox simulator in testing).
- Insurance partner.

## 6. How to build the testing APK

```
powershell -File scripts\flutter-env.ps1 -Cmd "build apk --release"
```
Then copy `mobile-app/build/app/outputs/flutter-apk/app-release.apk` to `builds/testing/RideBokking-Test-0.1.0.apk` and record SHA-256 and size in `builds/reports/apk-build.md`.

Gradle note (this PC): official Gradle release downloads now redirect to GitHub, which is blocked here. The wrapper therefore uses an official gradle.org patch-line build (see `android/gradle/wrapper/gradle-wrapper.properties`; file checked against gradle.org's SHA-256). Switch back to a normal release when GitHub is reachable.
