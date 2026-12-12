# 21 – RideBokking final platform guide (testing environment)

Last checked: 12-Dec-2026 on the development PC. This is the one guide to read first. It is written for a developer or
administrator who has never seen the project. Older documents (01–20) hold more detail on single topics.

Everything described here is the **testing** environment: test accounts, sandbox payments, log-only SMS and email,
nothing deployed to the internet.

---

## 1. Project architecture

```
 Android app (Flutter)        Customer website       Operator portal        Admin portal
 customers + drivers          (React, port 5175)     (React, port 5174)     (React, port 5173)
        \                           |                       |              /super-admin /city-admin /support-admin
         \__________________________|_______________________|_____________/
                                    |  HTTPS/HTTP JSON + JWT
                          Backend API (Spring Boot, port 8080)
                          one sign-in, role check on every call, audit log
                                    |
                          PostgreSQL database (ridebokking_dev)
```

* One backend and one database serve every app. There are no copies or caches of trips, seats or fares, so a change in a
  portal shows on the next search in the website and the app.
* Three services share the platform: **BookTheBus** (bus tickets with seat selection), **FriendlyRide** (carpools between
  cities; passengers share fuel cost and pay the driver directly) and **LocalRide** (bike, auto or cab inside a city).
* Backend modules (`backend/src/main/java/com/ridebokking`): `auth`, `user`, `bus`, `driver`, `localride`, `friendlyride`,
  `ride`, `payment`, `notification`, `support`, `i18n`, `geo` (cities, service areas, address search), `appconfig`, `admin`,
  `security`, `realtime`, `testdata`.

## 2. Technology stack

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.1.3, Spring Security (JWT access + refresh tokens), JPA/Hibernate, Flyway |
| Database | PostgreSQL 18 (installed on the PC), schema by Flyway migrations V1 to V6 |
| Web apps | React 18.3, Vite 5.4, React Router 6.28, TypeScript, Vitest |
| Android app | Flutter 3.50 (Dart 3), `flutter_map` with OpenStreetMap tiles, `geolocator`, secure token storage |
| Builds | GitHub Actions workflow `testing-build`: backend tests on PostgreSQL, web tests and builds, Flutter analyze and tests, signed APK |
| Maps and addresses | OpenStreetMap tiles; address search from RideBokking's own stops plus OpenStreetMap Nominatim (free, testing only, see section 20) |

## 3. The six roles and what they may do

The backend decides every permission. Hiding a button is never the only protection: a call without the right role gets `403`.

| Role | Where | Can | Cannot |
|---|---|---|---|
| Customer | website, Android app | search and book all three services, pay (sandbox), My trips, cancel with refund rules, saved passengers and places, support, SOS | any portal or admin API |
| Driver | Android app | register with documents, go online, take LocalRide offers, publish FriendlyRide trips, earnings, subscriptions | approve own documents, change fares |
| Bus Operator (owner and staff) | operator portal | buses, seat layouts, routes and stops, trips and schedules, fares, publish or unpublish, bookings, passenger lists, boarding scan. Boarding staff only see trips and scan | other operators' data, platform settings |
| Super Admin | admin portal `/super-admin` | everything: cities, operators, drivers, fares, payments, refunds, settings, app releases, audit log | – (every change needs a reason and is logged) |
| City Admin | admin portal `/city-admin` | drivers, vehicles, rides, LocalRide fares and service hours, routes, only for their assigned cities | other cities, system settings, payments settings |
| Support Admin | admin portal `/support-admin` | support tickets, SOS alerts, chatbot answers, customer and booking look-ups, view payments, audit log | pricing, refunds, settlements, settings, approvals |

### How each kind of account is created

| Role | How the account is created | Who activates it |
|---|---|---|
| Customer | Sign up on the website (`/register`) or the app with mobile OTP. Sign-up never gives any other role, whatever is sent. | Active at once |
| Driver | A signed-in customer taps **Drive with us** in the app, adds vehicle and documents | City or Super Admin approves the documents (admin portal → Drivers) |
| Bus Operator | Customer account first, then operator portal → **Register my travels** | Super Admin approves (admin portal → Operators). The owner then adds boarding staff by mobile number |
| Super / City / Support Admin | **No public sign-up.** Super Admin → Roles & Permissions → **Create staff account** (mobile, name, role, cities for City Admin, reason). An existing account can be given an admin role with **Edit roles** | Super Admin. Nobody else knows a password: the new person opens their portal, chooses **Forgot password?**, gets an OTP on their own phone and sets their password. The creation is in the audit log |

City Admins see and act only on their assigned cities, including the people list (drivers and riders of their cities) and single
person records. Only Super and Support Admin see platform-wide user numbers.

Guests (no account) can browse and search everything. They are asked to sign in only when they book, and their chosen seats
or pickup and drop are kept.

## 4. Portal addresses

| What | On the PC | From a phone on the same Wi-Fi |
|---|---|---|
| Customer website | http://localhost:5175 | http://&lt;PC Wi-Fi address&gt;:5175 |
| Operator portal | http://localhost:5174 | http://&lt;PC Wi-Fi address&gt;:5174 |
| Super Admin portal | http://localhost:5173/super-admin | http://&lt;PC Wi-Fi address&gt;:5173/super-admin |
| City Admin portal | http://localhost:5173/city-admin | http://&lt;PC Wi-Fi address&gt;:5173/city-admin |
| Support Admin portal | http://localhost:5173/support-admin | http://&lt;PC Wi-Fi address&gt;:5173/support-admin |
| All admin roles (one page) | http://localhost:5173 | http://&lt;PC Wi-Fi address&gt;:5173 |
| Backend health | http://localhost:8080/actuator/health | – |
| Android app server setting | emulator: http://10.0.2.2:8080 | phone: http://&lt;PC Wi-Fi address&gt;:8080 |

`START-RIDEBOKKING.ps1` prints the PC's Wi-Fi address (on 12-Dec-2026 it was 192.168.29.26; it can change).
The three admin addresses are one app: each entry page accepts only its own role, and someone who signs in on the wrong
one is told which portal is theirs. After sign-in the menu shows only what the role may use.

## 5. Startup

One command, in PowerShell, from `D:\Claude_Projects\RideBokking`:

```powershell
powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1
```

* Checks PostgreSQL (port 5432) and the database password variable (the value is never shown).
* Starts the backend (database `ridebokking_dev`) and the three web apps, each only if it is not already running.
* Waits for each health check and prints the addresses for the PC and for a phone.
* `-Rebuild` rebuilds the backend first (after backend code changes), `-Status` only checks, `-Stop` stops only what the script started.
* Logs: `builds\reports\backend-run-pg18.log` and `builds\reports\start-*.log`.

One-time setup on a new PC: PostgreSQL 18 with login role `rb_test` owning the database `ridebokking_dev`; the role's password in the
Windows **user** variable `RB_TEST_DB_PASSWORD`; Java 21; Node.js; `npm ci` once in `admin-web`, `operator-web` and `customer-web`.
For phone access, allow Java and Node.js on **Private** networks when Windows Firewall asks.

## 6. Signing in

* **Password**: mobile number and password on any app. Every portal has Show/Hide on the password field.
  After 5 wrong passwords in a row, password sign-in for that number pauses for 15 minutes (OTP sign-in and Forgot password still work).
* **New passwords** (sign-up, reset, change): 8 to 72 characters with at least one letter and one number. Passwords are stored only as bcrypt hashes.
* **OTP**: "OTP" on the app login screen or **Sign in with OTP** on any portal, then the 6-digit code (number keyboard). A code is valid
  for 5 minutes and works once; a new code can be asked for after 30 seconds (the server enforces this too).
  Only a testing server shows the code on screen (and accepts `123456` for test accounts); no SMS is sent. A production server never returns the code.
  The code boxes accept typing, pasting a copied code ("Paste code") and Android's SMS code suggestion.
* **Forgot password**: on every app and portal. OTP to the registered number, then a new password. **Change password**: Profile → Change password.
* **Stay signed in**: the app keeps a refresh token in secure storage; the session ends after a long idle time or on Log out.
  Profile → Devices and sessions lists and signs out other devices.
* **Log out** ends the session on the server at once: the old token stops working immediately (tested).
* **After sign-in** each person lands on their own place: customers on Home, drivers on the driver dashboard, operators and admins on their portal.
  An admin or operator who opens the Android app sees a "Your staff dashboard" card in Profile with their portal address.

## 7. Test accounts

Testing database only. Password for all is in `README.md`. OTP for all: `123456`.

| Role | Mobile |
|---|---|
| Super Admin | 9000000001 |
| City Admin (Hyderabad) | 9000000002 |
| Support Admin | 9000000003 |
| Bus operator owner / boarding staff / second operator | 9000000010 / 9000000011 / 9000000012 |
| Customers | 9000000020, 9000000021, 9000000022 |
| Drivers: bike, auto, cab, carpool, pending review | 9000000030, 31, 32, 33, 34 |

## 8. BookTheBus configuration (operator portal)

1. **Seat Layouts**: decks, rows, seat types (seater, sleeper), women-only seats.
2. **Buses**: registration number, name, AC, seat type, layout (sets capacity), amenities, GPS.
3. **Routes & Stops**: from and to city, distance, journey time and each **boarding** or **dropping** point with address,
   map position and minutes from start. A route can be switched off (no new trips; its stops stop appearing in address search).
4. **Trips & Schedules**: one trip, or a schedule for a date range and weekdays, with bus and base fare.
5. **Prices & Cancellation**: price rules and refund rules.
6. **Publish / Unpublish**: unpublished trips are hidden from search; booked seats stay booked. *Cancel trip* refunds everyone 100%.
7. **Bookings**, **Passengers** and **Boarding Scan** for the day of travel.

**Why "No buses" can appear:** search shows only trips the operators have scheduled for that day and that have not left yet.
On 12-Dec-2026 Hyderabad → Vijayawada had no trip left today (the test schedule starts on 13-Dec, two trips a day until 11-Jan).
The app and website now say "No buses on <date>" and offer **Next buses: <date> · <count> from <price>**, taken from the backend
(`GET /api/public/bus/next-available`). Nothing is invented.

## 9. LocalRide configuration (admin portal, Super or City Admin)

1. **Cities**: switch LocalRide on for the city.
2. **Service Areas**: zones where pickups are allowed.
3. **Pricing → LocalRide fares**, one row per city and vehicle type (Bike, Auto, Cab): base fare, per km, per minute,
   minimum fare, booking fee, peak and night multipliers, waiting and cancellation charges, and service hours (empty = 24 hours).
4. Every change needs a reason and goes to the audit log. City Admins change only their own cities.

What customers see: pickup and drop chosen by **typing an address** (suggestions), **Use my location**, **saved places**
(Home, Work), **recent places** or **Choose on map**. The map shows both pins and a dashed line between them, the distance and time,
and a price for each vehicle type with drivers nearby. "Fare details" shows the calculation and the city's rate card
(base, per km, per minute, minimum). All prices come from the backend fare table; the app never calculates its own.
Outside service hours a vehicle type shows "Not running now" and cannot be booked.

## 10. FriendlyRide

A verified driver with an approved car or cab: **FriendlyRide → Publish a ride** (vehicle, from and to, date and time, seats,
price per seat; the backend caps the price by distance as cost sharing). It appears at once in search for customers and guests.
Customers request seats and may offer a price; the driver accepts, rejects or counters. Accepting lowers the free seats;
a request for more seats than are left is refused, so a trip cannot be overbooked. Passengers pay the driver directly.

## 11. How data flows

* **Setup → customers**: portal → backend (role check, audit) → database → live search on website and app.
* **Bookings → operators and admins**: app or website → backend → database → operator Bookings and Passengers, admin Bookings & Rides.
* **Drivers**: driver app → document upload → admin review → driver approved → online → LocalRide offers and FriendlyRide trips.
* **Payments**: app → backend creates a payment → sandbox simulator answers → booking confirmed or released (section 15).
* **Settings and app releases**: admin System Configuration → `/api/public/app-config` → website and app on their next start.

## 12. Customer guide (Android app and website)

1. First start: the splash shows **RideBokking** and today's journey quote. Once a day a short welcome shows the quote again
   (tap or wait 3 seconds). The quote is one of 28, in English, Telugu or Hindi to match the app language; no quote repeats until
   all have been shown. Profile → "Faith-inspired quotes" turns off the two blessing quotes.
2. **Bus**: From, To, date, passengers → choose a bus (sort, AC, seater or sleeper) → seats → boarding and dropping point →
   passengers → pay (sandbox) → ticket with QR code in My trips.
3. **LocalRide**: Home → Where to? → pickup and drop (section 9) → choose Bike, Auto or Cab → Cash or Online → Book.
   Track the driver, share the trip, give the ride OTP when it starts, pay, rate.
4. **FriendlyRide**: search a city pair and date → request seats → wait for the driver's answer.
5. **Profile**: personal details, saved passengers, saved places, payment history, reward points, devices, change password,
   language (English, తెలుగు, हिन्दी), theme, accent colour, server address (testing), version and update check, About.
6. **Safety**: SOS (sends location to the safety team and trusted contacts), emergency number 112.

## 13. Driver guide (Android app)

1. Profile → **Drive with RideBokking** → city → add vehicle → upload documents (photo, number, expiry).
2. Each document shows one state: **Not uploaded**, **Pending review**, **Approved**, **Rejected** (with the reason),
   **Resubmission required** (with the reason) or **Expired**. The top of the screen shows "x of y documents approved · z waiting for review".
   "Still needed" lists only documents the driver must upload or upload again; documents waiting for review are listed separately.
3. **Submit for review**. An admin approves or rejects every document and the driver; nothing is approved automatically.
4. Approved drivers go **online** (needs an approved active vehicle and an active subscription where the city requires one),
   accept ride offers, mark arrived, start with the customer's OTP and complete. Cash rides: confirm cash collected.
5. Earnings, ledger, settlements, bonuses and subscriptions are in the driver menu.

## 14. Admin guide

Menus by role (from `admin-web/src/nav.ts`; the backend enforces the same rules):

| Menu | Super | City | Support |
|---|---|---|---|
| Dashboard, Customers, Drivers, Vehicles, Bookings & Rides, System Configuration (view) | yes | yes (own cities) | yes |
| Reports, Cities, Service Areas, Pricing, Settlements, Subscriptions, Bonuses, Languages | yes | yes (own cities) | – |
| Routes | yes | yes | view |
| Bus Operators, SOS & Safety, Support Tickets, Chatbot, Notifications, Audit Logs | yes | – | yes |
| Payments & Refunds | yes (refunds are Super Admin only) | – | view only |
| Offers, Insurance, Roles & Permissions, changing System Configuration and app releases | yes | – | – |

* **Driver review**: Drivers → Open. "Still needed from driver" and "Waiting for your review" are shown separately.
  Review each document (approve, reject with a reason, or ask for more information), then decide the driver. Vehicles are reviewed on the Vehicles page.
* Every change asks for a reason and is written to the audit log.

## 15. Payment sandbox

* Testing uses the `SANDBOX_SIMULATOR` provider. Online payments open a **Test payment** screen: choose success or failure.
  No real money moves and no card or UPI details are asked.
* Cash is recorded for LocalRide; FriendlyRide is paid to the driver directly.
* Refunds follow the cancellation rules and go back through the sandbox.
* A real gateway (for example Razorpay) needs a merchant account, keys and your approval (doc 11). Until then the Live
  configuration refuses online payments with `PAYMENT_PROVIDER_NOT_CONFIGURED`.

## 16. Android APK installation

Latest APK: see section 22 (path, version and SHA-256). Package `com.ridebokking.test`, signed with the fixed testing key
(certificate SHA-256 `FD:F1:43:12:F4:77:CD:7A:3C:FA:B8:39:AD:1D:04:5F:8E:7C:57:07:69:C7:7C:78:9F:99:D0:33:7A:8D:E3:4B`).

1. Copy the APK to the phone and tap it. Allow *Install unknown apps* for the app you opened it from. Keep Play Protect on.
2. Builds from 0.1.0 (build 1) onwards install over each other and keep sign-in and data. A build from before 12-Dec-2026
   (throwaway keys) must be uninstalled once.
3. Open the app → Profile → Server address → `http://<PC Wi-Fi address>:8080` (emulator: `http://10.0.2.2:8080`).

## 17. App updates

* Version lives in `mobile-app/pubspec.yaml` and `mobile-app/lib/core/app_update.dart` (a test fails if they differ). The build number must go up.
* Super Admin → System Configuration: `app.latest_version`, `app.latest_build`, `app.release_notes`, `app.apk_url`,
  `app.apk_sha256`, `app.min_supported_version`.
* The app shows *Update available* with notes and checksum; *Download* opens the link and Android asks the user to install.
  The app never installs anything by itself. Same package and same key, so data and sign-in stay.
* Signing key: `%USERPROFILE%\.ridebokking-signing` and GitHub secrets (doc 20 section 8 explains backup). Never replace it.

## 18. Testing

| Suite | Command | Last result (12-Dec-2026) |
|---|---|---|
| Backend (real PostgreSQL, wipes only `ridebokking_it`) | `powershell -ExecutionPolicy Bypass -File scripts\backend-test-pg18.ps1` | 89 passed |
| Admin portal | `cd admin-web; npm test` | 42 passed |
| Operator portal | `cd operator-web; npm test` | 31 passed |
| Customer website | `cd customer-web; npm test` | 19 passed |
| Whole platform end to end (running backend) | `node tests/e2e/platform-e2e.mjs` | 94 passed |
| Flutter analyze and tests, signed APK | GitHub Actions `testing-build` (Flutter cannot run on this PC because of Smart App Control) | see section 22 |

`RoleLoginAndAccessIT` covers the six role sign-ins, staff account creation and first password, sign-up that tries to send admin
roles, OTP resend wait and single use, the wrong-password pause, the password rule, City Admin limits, logout, and refused API calls
for each wrong role.

The end-to-end script uses the testing accounts, adds clearly named "E2E" records, cancels them and switches its test route off at the end. It never deletes anything.

## 19. Database

* Development: PostgreSQL 18 on the PC, database `ridebokking_dev`, role `rb_test`. Never reset or wiped.
* Automated tests: database `ridebokking_it` (emptied and rebuilt by every backend test run).
* Schema: Flyway migrations `backend/src/main/resources/db/migration` V1 (core) to V6 (saved places). New migrations only add;
  existing data is kept. JPA validates the schema at start.
* Main tables: users, roles, sessions, cities, service areas, bus operators, buses, seat layouts, routes and stops, trips, trip seats,
  bookings and passengers, payments and refunds, drivers, vehicles, documents, LocalRide rides and fares, FriendlyRide trips and requests,
  support tickets, SOS, translations, system settings, audit log, saved places.
* The password is only in the Windows user variable `RB_TEST_DB_PASSWORD`; scripts pass it through the process environment and never print it.

## 20. Remaining external dependencies

| Dependency | Now | Needed for Live |
|---|---|---|
| Map tiles | public OpenStreetMap tile server (fine for testing) | a tile provider agreement or own tile server |
| Address search | RideBokking stops (offline) + OpenStreetMap Nominatim, 1 request per second, cached, testing profile only | own Nominatim server or a paid geocoding service (your approval) |
| Road routes | straight dashed line; distance from the backend | a routing service (OSRM self-hosted is free; Google is paid) |
| SMS / email OTP | logged only, code shown in testing | an SMS provider with DLT registration (paid) |
| Payments | sandbox simulator | payment gateway merchant account (your approval) |
| Push notifications | in-app alerts list | Firebase Cloud Messaging project |
| Hosting | this PC | public server, domain, HTTPS certificate (your approval) |

## 21. Deployment prerequisites (not done; each needs your approval)

1. A server or cloud account, a domain and HTTPS certificates.
2. A Live database with backups, separate from `ridebokking_dev`.
3. Live secrets (JWT keys, database password, gateway keys) in a secret store, not in files.
4. A Live Android package name and its own signing key (Play App Signing); the testing key must never sign a Live APK.
5. The real payment gateway, SMS provider, map/geocoding agreements from section 20.
6. Web builds with `VITE_API_BASE` set to the public backend, and that address allowed in the backend CORS list.
7. Privacy policy, terms and data-retention rules reviewed for India (DPDP Act).

## 22. Latest testing APK

* File: `builds\testing\ci-7e43354-run48988369599\RideBokking-Test-APK\RideBokking-Test-0.2.2.apk` (commit `7e43354`, 61,395,503 bytes)
* Package `com.ridebokking.test`, version **0.2.2 (build 5)**
* SHA-256 `0f8ec8f816a7f16e0de65a4a1d4f1341a1bfb71fe0d4ceff8a8dda6c4c69bdcb` (same as the cloud build's `SHA256.txt`)
* Signing certificate SHA-256 `FD:F1:43:12:F4:77:CD:7A:3C:FA:B8:39:AD:1D:04:5F:8E:7C:57:07:69:C7:7C:78:9F:99:D0:33:7A:8D:E3:4B` (the fixed testing key)
* Cloud build: backend tests, the three web apps, `flutter analyze` (no issues) and 42 Flutter tests passed.
* Checked on the Android 16 emulator: installed over 0.1.1 and 0.2.0 without uninstalling (first install time unchanged, still signed in,
  language, accent colour and trips kept); branded start screen; splash with today's Telugu quote; code boxes open the number keyboard on
  arrival and again after Back, and typing the code signs in; LocalRide address search, route line, prices and rate card; bus "Next buses";
  driver documents "0 of 5 approved · 5 waiting for review"; About shows `@rajkumardunna`.

## 23. User guides (PDF)

Detailed guides for every role and module, with screenshots of the running platform (13-Dec-2026). Markdown originals in `docs\guides`,
PDFs in `docs\pdf`:

* `00_Documentation_Inventory` (all documents and where they are), `01_Super_Admin_Guide`, `02_City_Admin_Guide`, `03_Support_Admin_Guide`,
  `04_Bus_Operator_Guide`, `05_Driver_Guide`, `06_Customer_Guide`, `07_LocalRide_Guide`, `08_FriendlyRide_Guide`, `09_BookTheBus_Guide`,
  `10_Payments_Refunds_Settlements_Guide`, `11_Roles_Permissions_Provisioning_Guide`, `12_Notifications_Languages_Configuration_Guide`,
  `13_Technical_Architecture_Database_API_Guide`, `14_Testing_Deployment_APK_Update_Guide`.
* All in one file: `docs\pdf\RideBokking_Complete_Project_Documentation.pdf`. Check results: `docs\pdf\PDF_Validation_Report.md`.
* Rebuild: `cd scripts\docs-pdf; npm install; node screenshots.mjs; node build-guides.mjs; node validate-pdfs.mjs` (platform running).
  Screenshots mask every mobile number except the 900000xxxx test numbers, emails outside example.com/.org and names of non-test accounts.
