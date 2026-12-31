# 17 – Development Change Log

Simple English. Newest entries at the bottom of each day.

## 11-Dec-2026

### 1. Workspace and tools
- **Feature:** Project folder and tools.
- **Files:** `Desktop\RideBokking\` folder tree, `README.md`, `.gitignore`, `.env.example`, `scripts\backend-mvn.ps1`, `scripts\flutter-env.ps1`, `scripts\run-backend.ps1`.
- **Reason:** Spec Phase 1. Everything in one Desktop folder.
- **Work:** Checked the PC: Java 17, Maven 3.9, Node.js, Android SDK present. Missing: Java 21, Flutter, PostgreSQL, Redis, Git, Docker.
  Installed Microsoft JDK 21 and Flutter 3.50.3 (checksum verified) into `D:\DevTools`.
  GitHub and Git mirrors are blocked, so Git could not be installed. Flutter needs git only to read its own version,
  so a small read-only helper (`D:\DevTools\gitshim\git.exe`, source `GitShim.cs`) plus Flutter's version file
  from Google's official release list are used. Real Git should replace it when possible.
- **Tests:** `flutter --disable-analytics` and `flutter create` worked.
- **Result:** Tools ready.

### 2. Backend core
- **Feature:** Core backend: login/OTP/sessions, roles, account, audit log, live settings, cities and service areas,
  City Admin scope, payments (idempotency, locks, refunds, reconciliation, sandbox), notifications, admin users/settings/audit.
- **Files:** `backend/pom.xml`, `backend/src/main/java/com/ridebokking/{config,security,auth,user,admin,common,geo,payment,notification,testdata}/**`,
  `db/migration/V1__core.sql`, `V1_1__core_defaults.sql`, `db/testdata/V9001__testdata_cities.sql`.
- **Reason:** Spec Phase 2–3 (§6, §11, §15 parts, §17, §19).
- **Tests:** `AuthFlowIT` (6), `PermissionsIT` (4) against real embedded PostgreSQL.
- **Result:** First run 13/14 … after fixes: PermissionsIT 4/4 pass; AuthFlowIT 5/6 – one failure was a mistake in the
  test itself (name too short), fixed; re-run pending in the full integration run.
- **Problems found and fixed:**
  - Spring Data did not find nested repository interfaces → `@EnableJpaRepositories(considerNestedRepositories = true)`.
  - Embedded PostgreSQL failed to create its files under `C:\Users\...` (files disappeared) → database folders moved to `D:\DevTools\pgdata`.
  - Payment handlers looked up lazily to avoid a startup loop between payments and modules.

## 12-Dec-2026

### 5. Integration after the second usage-limit stop (01:00)
- BookTheBus worker had finished its controllers (4), test data (`BusTestDataSeeder`), 13 tests and `docs/modules/BookTheBus.md` before stopping. Verified: `mvn-bus-run2.log` 13/13, BUILD SUCCESS.
- Support worker restored `SupportEntities.java` with explicit entity names (verified in source). 19 support tests pass.
- New documents: 03 Feature Implementation Report, 05 Database, 06 API (generated from source by `scripts/docs-pdf/api-doc.js`: 288 endpoints in 23 controllers, same as a direct count), 13 Testing Report.
  Read-only copies of the SQL scripts placed in `database/migrations` and `database/seed-data`.
- **Fix:** embedded PostgreSQL start wait raised from the library default 10 s to 120 s (`rb.db.embedded-start-wait-seconds`).
  The first clean full run failed at start-up with "Gave up waiting for server to start after 10000ms" while the APK build was using the CPU.

### 4. Recovery after the usage-limit stop (20:00)
- All five workers stopped at the usage limit. Full check done → `docs/Development_Recovery_Report.md`.
- Whole backend compiles. All 8 migrations apply to real PostgreSQL.
- **Fix:** test databases are now made by copying a known-good PostgreSQL cluster (`D:\DevTools\pgdata\template`)
  instead of `initdb`, which kept failing on this PC (`EmbeddedDatabaseConfig.copyTemplateIfEmpty`, setting `rb.db.embedded-template-dir`).
- **Bug found:** support entities are nested classes; Hibernate names them `SupportEntities$X`, so queries failed at start-up.
- **Mistake (by the lead developer):** a one-line PowerShell replace meant to fix those names failed and wrote an
  **empty** `support/SupportEntities.java`. The support worker (which wrote the file) was asked to restore it with
  the name fix. Lesson: in-place edits only with the editor tool, never with shell regex rewrites.

### 3. Parallel module work started
- BookTheBus, FriendlyRide/LocalRide/Driver, Support/Languages/Realtime backend modules; Flutter app; web dashboards.
  Each writes its own report in `docs/modules/`. Results will be recorded here when finished.

### 6. Continued on a new PC (12-Dec-2026, from 04:20 IST)
- **Move:** project now at `D:\Claude_Projects\RideBokking`. Re-checked here: backend compiles with Java 21 (Android Studio JBR); admin-web 27/27 and operator-web 23/23 UI tests pass.
- **Environment:** `mobile-app/android/local.properties` points to `D:\DevTools\android-sdk` (copy of the installed SDK + cmdline-tools + NDK 28.2.13676358, checksums verified). Scripts fall back to Android Studio's Java 21 when `D:\DevTools\jdk21` is missing. Gradle wrapper moved from a gradle.org snapshot back to the official **9.5.0** release (SHA-256 pinned).
- **Blocker:** Windows Smart App Control blocks unsigned `dart.exe` and PostgreSQL. It stays ON. Decision (owner): build and test in WSL Ubuntu. New scripts: `scripts/wsl/setup-ubuntu.sh`, `backend-test.sh`, `build-apk.sh`.
- **Backend (new):**
  - `GET /api/admin/bus/routes` – all operators' routes with stops; City Admin only own cities (`BusAdminController`).
  - `GET /api/admin/bus/resale` – `tripId` now optional (newest 200 across trips, optional `status`).
  - `PUT /api/operator/routes/{id}/active` – route off/on with reason and audit; off blocks new trips only, scheduled trips stay (`InventoryService.setRouteActive`, new check `ROUTE_INACTIVE`).
  - `PUT /api/operator/trips/{id}` – edit fare any time, departure only while no seat is held/booked (`TRIP_HAS_BOOKINGS`), audited.
  - `GET /api/admin/reports/localride|friendlyride` – daily reports, JSON or CSV (`RideReportsController`, city-scoped, formula-injection safe CSV).
  - Tests added: `BusRouteTripAdminIT` (4), `RideReportsIT` (2).
- **Dashboards:** Admin Routes page shows all routes; Resale list works without trip id; Reports has LocalRide/FriendlyRide tabs with CSV download. Operator Routes has Turn off/on; Trips has Edit.
- **Docs:** 06 regenerated (293 endpoints, 24 controllers; generator no longer copies `*/` into notes), WebDashboards §7, 16 (T6, T7).

## 12-Dec-2026

### UI/UX redesign (stages A–D)
- **Feature:** Guest mode, new login/OTP/register, new customer home and profile, driver dashboard redesign, portal refresh.
- **Files:** backend `ride/PublicRideController.java` (+ `PublicGuestAccessIT`); mobile `ui/auth_gate.dart`, `app.dart`, `core/app_state.dart`, `core/prefs.dart`, `features/auth/*`, `features/home/home_shell.dart`, `features/profile/profile_screen.dart`, `features/driver/driver_home_screen.dart`, bus/friendly/local screens, ARB files; web `ui/Icon.tsx`, `Shell.tsx`, `Login.tsx`, `nav.ts`, `ui/styles.css` in both portals.
- **Reason:** User request for a premium, consistent design with guest browsing and role-based routing.
- **Security:** Guests only reach read-only public endpoints. Booking, payment and personal data still need login; backend RBAC unchanged.
- **Tests:** PublicGuestAccessIT passed (PG18). Admin vitest 29/29, operator 24/24. Flutter tests run in CI.
- **Details:** `docs/19_UI_UX_Redesign_Assessment.md` §5.

### Customer website and responsive portals (12-Dec-2026)
- New `customer-web/` (React + TypeScript, same stack and API client as the admin and operator dashboards; port 5175).
  - Guest access: home, bus search (one-way and return, alternative dates, sort, filters, compare), seat map, FriendlyRide search, LocalRide map and fares. Guests use `/api/public/*` only.
  - Booking, My trips, Account and Support need sign-in. Picked seats and LocalRide pickup/drop survive the sign-in step.
  - Sign in with password or OTP, create account, forgot password. Same `/api/auth/*` login and role checks as the app.
  - Payments use the sandbox screen only (success or failure). No real gateway.
  - Staff (admins, operators) are pointed to their own portal; drivers to the mobile app.
- Admin and operator portals: top bar shows the portal name on phones, controls wrap, KPI tiles go two per row.
- CI: the web job now also tests and builds `customer-web`.
- Checked live on this PC against the backend: guest search → seats → sign in → seats kept → passengers → fare → sandbox payment → ticket → single-seat cancel with partial refund. No sideways scrolling at 375 px on 8 website pages and 5 admin pages.

### Platform completion pass (12-Dec-2026)
- Operators can publish and unpublish bus trips (V5 migration adds `bus_trips.published`, default true).
- LocalRide service hours per city and vehicle type (`fare_configs.service_start/service_end`); closed types are shown but cannot be booked.
- In-app update notice driven by Super Admin settings (`app.latest_version`, `app.latest_build`, `app.release_notes`, `app.apk_url`, `app.apk_sha256`).
- Cloud build can sign with a fixed testing key from GitHub secrets (not set up yet).
- New end-to-end script `tests/e2e/platform-e2e.mjs` (79 checks) and guide `docs/20_Platform_Setup_And_Delivery_Guide.md`.

### Fixed testing signing key (12-Dec-2026)
- One permanent testing key for `com.ridebokking.test` (RSA 4096, to 2056), kept outside the project and in GitHub secrets; password never shown.
- Cloud builds now sign with it; app version 0.1.1 (build 2).
- Checked: two builds have the same certificate, and build 2 installed over build 1 on the emulator keeping sign-in, trips and settings.

### Final audit and improvement phase (12-Dec-2026, app 0.2.0 build 3, commit a5b06bb)
- **Startup**: splash and a once-a-day welcome show RideBooking with a daily journey quote (28 bundled quotes in English, Telugu
  and Hindi, one per day, no repeats until all are shown; two faith quotes can be turned off). Developer signature `@rajkumardunna`
  on About, Profile and portal sign-in pages (not on tickets or QR codes). The "EverlastingLove" intro text is replaced.
- **Keyboard and input**: the OTP boxes reopen the number keyboard after Back (it stayed closed before), "Paste code", SMS code
  autofill; phone fields digits only; name, email, password and OTP fields get the right keyboards, autofill and Next/Done actions;
  forms close the keyboard on scroll.
- **LocalRide**: pickup and drop by address search (new `GET /api/public/places/search` and `/reverse`), current location, saved
  and recent places, choose on map; readable labels; dashed route line; automatic estimate; rate card (base, per km, per minute,
  minimum) from the backend (`rates` in each estimate option).
- **Saved places**: new table `saved_places` (V6, additive), `GET/POST/PUT/DELETE /api/me/places`, private to the owner.
- **BookTheBus**: cause of "No buses found" Hyderabad → Vijayawada on 12-Dec: no trip scheduled for that day (test schedule starts
  13-Dec). New `GET /api/public/bus/next-available`; app and website offer "Next buses: <date>". No invented data.
- **Driver documents**: `requirements` list with one state per document (NOT_UPLOADED, PENDING_REVIEW, APPROVED, REJECTED,
  RESUBMIT, EXPIRED) in `/api/driver/profile` and admin vehicle detail. App and admin portal no longer show documents waiting for
  review as "still needed". Nothing is approved automatically.
- **Translations**: 363 missing Telugu and 363 missing Hindi labels added (every English label now has both); duplicate Hindi greeting fixed.
- **Admin portals**: entry pages `/super-admin`, `/city-admin`, `/support-admin` (one app); signing in on the wrong one explains which is yours.
- **Phone over Wi-Fi**: web apps call the backend on the address they were opened from; dev servers listen on the network;
  backend CORS allows private network addresses in the testing profile only.
- **Startup script**: `START-RIDEBOKKING.ps1` (checks, start without duplicates, health checks, addresses, `-Stop`).
- **Tests**: backend 80 (new `PlacesAndAccessIT`, more `DriverIT`), admin 33, operator 25, customer 18, end-to-end 94
  (new section 7), new Flutter tests for daily quotes and translation completeness.
- **Guide**: `docs/21_Final_Platform_Guide.md`.

### Emulator fixes after the final audit (12-Dec-2026, app 0.2.1 build 4, commits 1567b24 and 7ec4e61)
- Launcher icon (legacy, adaptive, monochrome) and Android start screen used Flutter's default logo; now the RideBooking mark on the brand background.
- OTP boxes: after Back, tapping showed a letter keyboard whose keys never reached the code; the hidden field now takes the tap itself and
  is re-attached when the keyboard is not on screen; the keyboard also opens by itself on arrival. New widget regression test.
- LocalRide map keeps both pins clear of the address card. Telugu/Hindi Profile no longer has two rows both called "Help".
- Translation files are decoded directly (files over 50 KB were decoded in a background isolate, which hung widget tests).
- Data: switched off four leftover end-to-end test routes (operator action with reason; nothing deleted) so their stops no longer appear in address search.
- APK `builds\testing\ci-7ec4e61-run48963181070\RideBokking-Test-0.2.1.apk`, SHA-256 `a6355ca9508bec3236372fb571c4876eae0c3dac2aa23697532ee98cb830998d`.

### DEV platform cycles 0–6 (14-Dec-2026, app 0.3.0 build 6, not yet committed – base 52f8df7)
- **Sign-in**: OTP modes TEST / SMS / LOG / DISABLED (`RB_OTP_MODE`); TEST and LOG are refused in production. DEV test codes
  readable only by Super/Support Admin or with the DEV access key. Password lockout kept in the database. Email verification.
- **Fixes**: blocked users were still matched (C1); OTP silently dropped on hosted servers (C2); manual refund did not update
  the payment (C6); client IP behind the proxy (C5); environment label (C8); mobile SOS during a ride was rejected
  (ride type name); trip-share SMS carried a link that could not open; City Admin dashboard and Support Admin "Routes"
  asked for data their role may not see.
- **Payments**: Razorpay test mode (orders, signature check, webhooks, refunds, reconciliation); live keys refused outside production.
- **Storage**: LOCAL or S3-compatible private bucket for driver documents.
- **Realtime and safety**: ride, offer, FriendlyRide, bus location and SOS events over STOMP with subscription checks;
  admin SOS auto-refresh; FCM push and SMTP email senders.
- **Clients**: customer website gains Safety/SOS, report/block, notifications, saved places, devices, reward points, trip
  sharing and the public shared-trip page, ratings and the help chatbot. Android gains report/block and Razorpay checkout;
  the DEV APK defaults to the HTTPS DEV API with no cleartext.
- **Hosting**: static-site nginx with CSP and security headers, SPA deep links, cache rules (verified with nginx).
  `scripts/dev-health-check.mjs` + `dev-health` workflow; `scripts/db/` backup and restore-check (both run).
- **Tests**: backend 137, admin 49, operator 32, customer 35, Flutter 51, API end-to-end 94, new browser smoke test
  (`tests/e2e/browser-smoke.mjs`: 6 roles × 3 screen sizes, 243 page views, 0 problems).
- **Guides**: `docs/22_DEV_Runbook_and_Recovery_Guide.md`, `docs/23_Testing_Team_Handover.md`.
- No APK was built in this cycle (the cloud machine cannot download the Android SDK). Not tested on a physical phone.

### Final completion round: splash, central branding, verification (14-Dec-2026, app 0.3.0 build 6, not committed – base 52f8df7)

- **Journey Begins splash** (`mobile-app/lib/features/intro/journey_splash.dart`): the existing logo glows in the centre; car, bus, bike and auto leave the logo on curved GPS-style routes that draw progressively and end at gold location pins; then the branding text appears. Used on the start-up screen (navigates as soon as start-up finishes) and the welcome screen. Reduced motion shows the final layout; slow devices drop to a simpler animation. Logo not replaced. Guide: `24_Splash_and_Branding_Guide.md`.
- **Central branding** (migration `V9__branding_splash_settings.sql`, `appconfig/BrandingConfig.java`): app name, service names line, tagline, devotional line (on by default, can be turned off) and journey tagline, each with English, Telugu and Hindi overrides; splash on/off, duration, vehicles, route style, reduced-motion and low-end behaviour. Only Super Admin can change them (reason required, audit-logged, values validated). Sent to apps in `/api/public/app-config` (`branding`, `splash`) and cached on the phone.
- **Push tokens**: one device token belongs to one session only; dead tokens reported by FCM are cleared. The app has a token hook that does nothing until Firebase is configured.
- **New tests**: OTP flows (register, OTP login, reset, staff onboarding), Razorpay flow with a stub server (forged proof, idempotent verify, retry plus late webhook, subscription payment), document storage validation, branding permissions, push token lifecycle, splash timing and layout.
- **Found and fixed during verification**: a stale build copy of the old `db/dev/V7__dev_hyderabad_seed.sql` in `backend/target` made the DEV profile fail with "more than one migration with version 7". Source was already correct; always build with `mvn clean package`.
- Results: backend 153/153, admin web 49, operator web 32, customer web 35, Flutter 65, API end-to-end 94/94, browser smoke 243 views with 0 problems, DEV-profile start-up check passed. All local; hosted DEV not tested.

## 21-Dec-2026

### Bus convenience fee and GST on the fee
- **Feature:** Super Admin can add a convenience fee (per seat, per booking or % with min/max) and GST on that fee to bus tickets. Both OFF by default; every value, label and refund rule is in Admin > Settings (BUS_FEES). See `15_Configuration_Guide.md`.
- **Files:** migration `V31__bus_convenience_fee_gst.sql`, `bus/service/ConvenienceFees.java`, `BookingService` (fare lines, payment amount, per-ticket fee share), `CancellationService` (refund rules), `BusBusinessService` + `BusAdminController` (`/api/admin/bus/fee-report`), `TicketPdf`, settings validation; customer site fare/booking/ticket pages; app fare card, booking details, cancel message; admin Settlements tab and booking details.
- **Money:** customer pays fare + fee + GST in one payment; operator settlement uses fares only; fee refunds kept in `booking_passengers.fee_refund_amount` (not in operator refunds).
- **Tests:** backend `ConvenienceFeeIT` (3) + `ConvenienceFeesTest` (2); admin `busfees.test.tsx`.

## 22-Dec-2026

### Ticket GST, CGST/SGST/IGST lines, reward points reset, Promote page texts
- **Feature:** GST on the ticket fare (OFF by default) and split GST lines on fare, booking, tickets, PDF and admin report; reward points expire after 30 days and start from zero after use (switch); every word of the Promote page and its example ad photo editable in Admin.
- **Files:** migration `V34__bus_gst_split_loyalty.sql`, `ConvenienceFees`, `BookingService`, `CancellationService`, `LoyaltyService`, `TicketPdf`, `BusBusinessService`; `siteContent.ts` (group "Promote my business"), `PromotePages.tsx`, admin `AdsPages.tsx`, `BusPages.tsx`; app `feeRows`.
- **Tests:** backend `TicketGstAndPointsIT` (3), admin `ads`/`busfees`, customer `promote`, app `bus_fee_test`.

### Date of birth and birthday offer
- **Feature:** date of birth at sign-up and in the profile (app and customer website), locked once saved; on the birthday one bus ticket gets 50% off. OFF by default, every value and text in Admin > Settings (BIRTHDAY). See `15_Configuration_Guide.md`.
- **Files:** migration `V35__birthday_offer_date_of_birth.sql`, `bus/service/BirthdayOffer.java`, `BookingService`, `CancellationService`, `BusBusinessService`, `ResaleService`, `AuthService`, `AccountController`, `AdminUserController`, settings validation; customer site sign-up, account, home card, fare lines; app sign-up, profile, home card, fare lines; admin "Date of birth" button and settlement column; operator settlement column.
- **Tests:** backend `BirthdayOfferIT` (6) + `BirthdayOfferTest` (1); admin and customer `birthday.test.tsx`; app `birthday_test.dart`; birthday part of `tests/e2e/booking-cancel-refund-e2e.mjs`.

### Security fixes: admin codes, admin 2-step sign-in, city rule, upload limit, sign-out on password change
- **Feature:** one-time codes of admin accounts are never shown on the sign-in screen (read them in Admin > Verification codes); optional admin 2-step sign-in (password + code, OFF by default, refuses to turn on while codes cannot reach admins); analytics, settlements and resale lists follow the City Admin's cities; ad uploads limited per person per 24 hours and unused files removed; a password change signs out the person's other devices; React Router updated to 7.18.8 (npm audit of shipped packages: 0 findings).
- **Settings (AUTH):** `otp.show_admin_code_on_screen` (false), `auth.admin_two_step_enabled` (false), `auth.logout_others_on_password_change` (true). **(ADS):** `ads.upload_daily_limit` (20), `ads.unused_upload_days` (3, 0 = never delete).
- **Locked out with 2-step on (SMS stopped working):** set `RB_ADMIN_TWO_STEP_OFF=true` on the backend server and restart; sign in, turn the setting off, remove the variable.
- **While 2-step is on,** an admin account signs in only on the admin/operator portals; the app and customer website have no code step for it.
- **Files:** migration `V36__security_hardening.sql`, `ads/AdUploads.java`, `AuthService`, `OtpPolicy`, `AccountController`, `BusAdminController`, `SignInForm.tsx` (admin, operator).
- **Tests:** backend `SecurityHardeningIT` (5), admin and operator `signin` tests.

### Combined release of 22-Dec-2026 (V33 to V36)
- **Combined:** full check fixes, ads master switch, ticket GST and points, search list, home spacing, splash Skip, video ad sound, birthday offer, security fixes. "Less empty space" ad row rules now follow the new video ad card wrapper.
- **Fix:** website security header (`infrastructure/dev/security-headers.inc`) allows ad videos from the API and the YouTube player; before, the hosted site blocked them.
- **Fix:** long route names no longer spill out of the "Popular bus routes" boxes.
- **Test:** the money end-to-end test pauses the test operator's price rules, so the result does not depend on the weekday.

## 23-Dec-2026

### Driver ride request rings like a phone call (23-Dec-2026)
- A new LocalRide request rings in a loop, vibrates and opens over the lock screen until the driver accepts or rejects, or the request ends.
- Admin > Operations > Driver ringtone (Super Admin): listen, choose Old Phone Bell, Digital Ring or the phone's own ringtone, or upload an own ringtone (MP3, M4A, OGG, WAV). Drivers get the choice with the next request.
- Admin > System Configuration > LOCALRIDE: `localride.ring.upload_max_mb`, `localride.ring.volume` (ALARM also rings on silent), `localride.ring.vibrate`, `localride.ring.full_screen`.
- Driver screen: "Hear the ring", and a card when notifications, full screen alerts or battery settings can silence requests.
- The countdown uses the seconds given by the server, so a wrong phone clock does not stop the ring.
- **Files:** migration `V37__driver_ride_ring.sql`, `localride/RideRingtones.java`, `RingtonePage.tsx`, `RideRing.kt`, `ride_ring.dart`, `driver_home_screen.dart`, `SystemPages.tsx`. Package `flutter_ringtone_player` removed.

### Website tabs left open during a release load the new version
- **Problem:** Date of birth did not show at sign-up in a tab opened before the 22-Dec release. The tab was still running the old website.
- **Work:** `customer-web/src/lib/freshVersion.ts`: when the tab is used again it checks for a new release and loads it when the customer opens the next page (never in the middle of a form, one reload per release).
- **Tests:** `freshVersion.test.tsx`, full customer website suite, and a browser check from an old tab to sign-up.

### App home LocalRide card and tablet location
- **LocalRide card:** the app home shows a full LocalRide card like the bus card; only vehicles with an active fare in the city are listed.
- **Tablet location:** with the Location switch on and Google Location Accuracy off, the app now says "Turn on Location Accuracy" and shows Google's one-tap box, not "Location is off".

## 25-Dec-2026

### "Developed by" line is set by Super Admin (V38)
- Admin > Website content > Footer has a "Developed by" card: change the text, or turn the line off. Default: "Developed by Rajkumardhunna".
- The website footer, the app's About box and the Admin and Operator portals (sign-in page and side menu) show the same text from `/api/public/app-config` (`developerCredit`; empty = off). Before, "@rajkumardunna" was fixed in the code.
- Settings `branding.developer_credit` and `branding.developer_credit.enabled` (category BRANDING, reason needed, audited).
- Older APKs keep the old fixed line until they are updated.
- **Tests:** `AppConfigAndDashboardIT`, admin `sitecontent` and `envbadge`, operator `envbadge`, customer `info`, app `unit_test`.

## 28-Dec-2026

### Fixes from the full check (V39, V40)
- **Resale:** a resold ticket is counted once in operator revenue, analytics and settlements. The first sale counts; the resale price belongs to the seller. After the whole trip is cancelled nothing is left to settle.
- **Own unpaid booking:** choosing a seat that the customer's own unpaid booking still holds says so (`UNPAID_BOOKING_EXISTS`) with Pay now and Cancel that booking (`POST /api/bus/bookings/{id}/release`). A payment that still arrives for a cancelled booking is refunded.
- **LocalRide start OTP:** wrong tries are limited (settings `localride.start_otp.max_attempts` 5 and `localride.start_otp.wait_minutes` 2, category LOCALRIDE).
- **Indian time:** the customer website and the app show bus and ride times, and "today", in Indian time on every device.
- **Settings:** values that would stop bookings or matching are refused, for example 0 for `bus.max_seats_per_booking`.
- **Drivers:** earnings show finished rides that are not paid yet; ride history shows the estimate next to the final fare and lets the driver confirm cash later.
- **Small ones:** Telugu and Hindi chatbot "cancel ticket", clear error for a trip without route or bus, "New" instead of a 0.0 rating, logo in the app's About box.
- **Developer line:** the default is now "Developed by isA617". A text changed in Admin is kept.
- **Live websites:** `dev-build.yml` adds the security headers to the three Render static sites (`scripts/render-security-headers.sh`).
- **Tests:** `BusBookingIT`, `LocalRideIT`, `ChatbotIT`, `BusRouteTripAdminIT`, customer `customer.test.tsx`, app `unit_test.dart` and `unpaid_booking_test.dart`.

### Fixes from the real phone test (V41)
- **Driver mode:** switching it on or off opens the first page (Drive or Home), no longer Alerts. `mobile-app/lib/features/home/home_shell.dart`.
- **Bus facilities:** names instead of codes (READING_LIGHT is "Reading light") in the app (English, Telugu, Hindi), the website and the operator portal. Super Admin changes them in Admin > Settings, `bus.amenity.labels`.
- **Finished trips:** a booking shows "Completed" 60 minutes after the expected arrival (delay included) even when the operator did not press Arrived; setting `bus.trip.complete_after_minutes`. A bus that still sends its position is not finished. Only the shown status changes (`displayStatus`, `tripStatus`); the stored statuses stay, so refunds, settlements and reports are the same. Such a trip can also be rated.
- **LocalRide map:** the line follows the roads (app: booking, tracking and driver map; website: booking, tracking and shared trip). `GET /api/public/places/route` asks an OSRM server (`maps.route.url`), remembers answers for a day and sends at most one request per second; points are rounded to about 11 m. When it is off (`maps.route.enabled`) or not reachable, the dashed straight line stays. Fares are not changed.
- **Tests:** `FinishedTripIT`, `RouteLineIT` (with a stand-in route server), `phone_test_fixes_test.dart`, `phonefixes.test.tsx`, `amenities.test.tsx`. The real route server was not reachable from the build machine.

## 30-Dec-2026

### Launch offer, monthly prices and customer booking switch (V42)
- **Customer booking switch** (`customer.booking.enabled`, Admin > Launch offer): when off, the app and website show only Driver sign-up and Bus operator sign-up, and the server refuses new searches and bookings (`CUSTOMER_BOOKING_OFF`). Existing tickets can still be opened, paid and cancelled. Migration `db/dev/V9101` turns it off once on DEV.
- **Launch offer:** the first 999 drivers get free months by vehicle type (Bike 7, Auto 5, Car 4), given once, when the driver and a vehicle are approved. The first 25 bus companies get 3 months without the monthly bus fee, from the day of approval. Table `launch_offer_grants`. Drivers and operators approved before this version do not take a spot.
- **Prices, no commission:** V42 sets the active 28 to 31 day driver plans to Bike 199, Auto 299, Car 399 (and creates missing ones), sets `bus.commission.percent` to 0 and adds `bus.subscription.monthly_fee` (599 per bus). The bus fee is a line in the operator settlement: fee x bus days / 30, without free days and days before `bus.subscription.from`. An operator's own commission % is kept.
- **Sign-up counts:** registered, in process and rejected are shown on the sign-up pages (`launch.counts.enabled`, `launch.counts.rejected_enabled`).
- **First ride free** (`localride.first_ride_free.enabled`, off): the first LocalRide of a customer costs 0; the driver sees this before accepting and earns nothing for it; the platform pays nothing. Optional limit `localride.first_ride_free.max_amount`. Not for buses.
- **Tests:** `LaunchDriverOfferIT`, `LaunchBusOfferIT`, `LocalRideIT`, `launch.test.tsx` (admin, customer), `launch_test.dart`.

## 31-Dec-2026

### Driver sign-up needs a vehicle (V43)
- A driver can submit the registration only after adding a vehicle and uploading its papers (`VEHICLE_MISSING`, `DOCUMENTS_MISSING`). Setting `driver.signup.vehicle_required` (Admin > Launch offer), on by default.
- The app lists the missing vehicle under "Still needed" with an Add vehicle button, also for drivers who submitted without one.
- **Tests:** `DriverIT`, `launch_test.dart`.

### One permanent APK link and automatic update notice (V44)
- **Build:** `dev-build.yml` publishes every DEV APK on GitHub Releases after the deploys are live (`scripts/publish-dev-apk.sh`). `https://github.com/Rajkumardunna/RideBooking/releases/latest/download/RideBooking.apk` always gives the newest APK; no upload to Google Drive. Optional workflow input `release_notes`.
- **Backend:** `ReleaseFeed` reads `latest.json` from the same release, so the update notice and `/download` follow each build by themselves. Settings `app.release_feed.enabled` (off by default, `db/dev/V9102` turns it on for DEV), `app.release_feed.url`, `app.release_feed.minutes`. Typed values stay as the fallback and win when their build number is higher. `app.min_build` is still set by hand.
- **Tests:** `ReleaseFeedTest`, `AppConfigAndDashboardIT`.
