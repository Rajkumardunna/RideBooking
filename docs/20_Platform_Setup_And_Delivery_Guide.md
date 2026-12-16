# 20 – Platform setup and delivery guide (testing environment)

> **Start with [21 – Final platform guide](21_Final_Platform_Guide.md).** It replaces sections 1, 6 and 9 below
> (one-command start, admin portal addresses, phone access over Wi-Fi, address search). This document keeps the detail on
> signing keys and earlier builds.

Last checked: 12-Dec-2026 on this PC, backend on PostgreSQL 18 (`ridebokking_dev`).
Everything here is the **testing** environment. Nothing is deployed publicly and payments are sandbox only.

## 1. Where everything runs

| What | Who uses it | Address on this PC |
|---|---|---|
| Backend API | everything below | `http://localhost:8080` (health: `/actuator/health`) |
| Customer website | guests and customers | `http://localhost:5175` |
| Admin portal | Super Admin, City Admin, Support Admin | `http://localhost:5173` |
| Operator portal | bus operator owner and staff | `http://localhost:5174` |
| Android app | customers and drivers | testing APK (see section 7) |

One backend, one database and one sign-in serve all of them. After sign-in the backend sends the user's
roles, and each app shows only what those roles allow. The backend checks the role again on every call,
so a hidden button is never the only protection.

### Start them (PowerShell, from `D:\Claude_Projects\RideBokking`)

1. Backend: `powershell -ExecutionPolicy Bypass -File scripts\run-backend-pg18.ps1` (add `-SkipBuild` to reuse the last build).
   It uses `ridebokking_dev` and reads the database password from the `RB_TEST_DB_PASSWORD` user variable.
2. Customer website: `cd customer-web` → `npm install` → `npm run dev`
3. Admin portal: `cd admin-web` → `npm install` → `npm run dev`
4. Operator portal: `cd operator-web` → `npm install` → `npm run dev`

The three websites call `http://localhost:8080` by default. To use another backend, set `VITE_API_BASE` before `npm run dev`.

## 2. Sign-in by role

Testing accounts (testing database only). Password for all: `Test@12345`. OTP for all: `123456`.

| Role | Mobile | Where to sign in | What they get |
|---|---|---|---|
| Customer | 9000000020 (or 21, 22) | website or app | search, book, pay (sandbox), My trips, support |
| Guest (no account) | – | website or app: "Continue as guest" / "Skip" | browse and search everything; asked to sign in only to book |
| Driver | 9000000030 bike, 31 auto, 32 cab, 33 carpool | Android app | driver dashboard: go online, ride offers, FriendlyRide trips, earnings |
| Bus operator owner | 9000000010 | operator portal | buses, seat layouts, routes, trips, fares, bookings, boarding, staff |
| Bus boarding staff | 9000000011 | operator portal | trips, passenger lists, boarding scan (cannot create or edit trips) |
| Super Admin | 9000000001 | Main Admin Portal (role line "Super Admin") | everything, including system settings and app releases |
| City Admin (Hyderabad) | 9000000002 | Main Admin Portal (role line "City Admin") | own city only: cities, LocalRide fares and hours, rides, drivers, routes |
| Support Admin | 9000000003 | Main Admin Portal (role line "Support Admin") | support tickets, SOS, audit log (no pricing or settings) |

Customers never see admin or operator screens: the website and app have none, and the backend answers 403 if a customer calls those APIs.
Staff who open the customer website are pointed to their own portal; drivers are pointed to the app.

## 3. BookTheBus: set up a bus service (operator portal)

1. **Seat Layouts** → *Add layout*: name it and lay out the seats (deck, row, column, seater/sleeper, women-only seats).
2. **Buses** → *Add bus*: registration number, name, AC or not, seat type (seater / sleeper), the seat layout (this sets the capacity), amenities, GPS. *Edit* changes any of these later.
3. **Routes & Stops** → *Add route*: from city, to city, distance, journey time, then the stops: each stop is a **boarding** or **dropping** point with its address, map position and minutes from the start. A route can be switched off; trips already scheduled stay.
4. **Trips & Schedules** → *Add trip* (one date and time) or *Create schedule* (a date range and weekdays). Give the bus and the base fare. Arrival time comes from the route's journey time.
5. **Prices & Cancellation**: extra price rules and the refund rules for cancellations.
6. **Publish / Unpublish** (Trips & Schedules): a new trip is published, so customers can find it at once. *Unpublish* hides it from search and stops new bookings; seats already booked stay booked. *Publish* shows it again. *Cancel trip* is different: it cancels every booking with a 100% refund.
7. **Bookings** and each trip's **Passengers** list show who booked which seat. **Boarding Scan** checks tickets at the bus.

Admin portal: **Bus Operators** approves operators (Super Admin: all; City Admin: operators based in their cities; only Super Admin suspends or reinstates); **Routes**, **Bookings & Rides**, **Offers** and **Pricing** give the overview across operators.

## 4. LocalRide and FriendlyRide setup

### LocalRide (admin portal)

1. **Cities**: switch LocalRide on for a city (and BookTheBus / FriendlyRide).
2. **Service Areas**: the zones inside a city where pickups are allowed.
3. **Pricing → LocalRide fares** → *Add / replace fare*, one row per city and vehicle type (**Bike, Auto, Cab**):
   base fare, per km, per minute, **minimum fare**, booking fee, peak and night multipliers, waiting charges, cancellation fees,
   and **service hours** (start and end; leave both empty for 24 hours; an end before the start runs past midnight).
   *Active* switches a vehicle type off completely.
4. City Admins can change only their own city. Every change needs a reason and goes to the audit log.

Customers (website or app) pick pickup and drop on the map or with "Use my location", get a price for each vehicle type with drivers
nearby, and book (cash or sandbox online payment). Outside service hours a vehicle type is shown as "Not running now" and cannot be booked.
Drivers go online in the app, get the offer, accept, arrive, start with the ride OTP and complete.

### FriendlyRide (Android app, driver)

A verified driver opens **FriendlyRide → Publish a ride**: vehicle, from city and place, to city and place, date and time, seats and price per seat.
The ride appears at once in customer search (website and app, guests included). Customers request seats (and may offer a price);
when the driver accepts, the free seats go down. A request for more seats than are left is refused.

## 5. How setup data reaches customers

Operator / admin portal → backend API (role checked) → PostgreSQL → customer search on the website and in the app.
There is no copy or cache to refresh: a customer search reads the live trips, seats and fares, so a new or changed trip shows on the next search,
and an unpublished or cancelled trip disappears at once. Bookings go the other way: customer → backend → database → operator **Bookings**,
trip **Passengers**, and admin **Bookings & Rides**.

Checked end to end with `node tests/e2e/platform-e2e.mjs` (79 checks, all passed, report in `builds/reports/e2e-platform.log`):
roles and permissions for all six roles; operator adds and edits a bus, creates a route with boarding and dropping points, a trip and a fare change;
the trip shows in guest search, disappears when unpublished and comes back when published; guest sees seats but must sign in to hold them;
customer books two seats and pays in the sandbox; the seats show as booked; operator and admin dashboards show the booking; another customer cannot see it;
City Admin sets Bike service hours (Bike then shows as not running and cannot be booked) and back to 24 hours; guest fare estimates for Bike, Auto and Cab;
a Bike driver goes online, gets the offer and accepts; City Admin ride monitor shows it; a carpool driver publishes a FriendlyRide trip,
it shows in guest search with 3 seats, a customer books 2 and it shows 1 left. The script cancels its own test bookings and trips afterwards (it never deletes data).

## 6. Customer website

Start it as in section 1, then open `http://localhost:5175`. It works on desktop, tablet and phone browser sizes.
Guests can search buses (one-way and return, other dates, sort, filters, compare), FriendlyRide and LocalRide; booking asks them to sign in
and keeps their chosen seats or pickup and drop.

**Phone on the same Wi-Fi:** works since 12-Dec-2026 (testing only). Open `http://<PC Wi-Fi address>:5175` on the phone; the website
calls the backend on the same PC address. The backend accepts website calls from private home-network addresses only in the testing profile.

**Hosting it later:** `npm run build` makes a static site in `customer-web\dist`. It needs the public backend address at build time
(`VITE_API_BASE`) and that website address allowed in the backend. Not deployed; needs your approval.

## 7. Android APK

Latest cloud build: commit `1362d26` (version 0.1.1, build 2, signed with the fixed testing key). All jobs passed:
backend tests, the three web apps, `flutter analyze` (no issues) and all 33 Flutter tests.

* File: `builds\testing\ci-1362d26-run48951832949\RideBokking-Test-0.1.1.apk`
* Package `com.ridebokking.test`, version 0.1.1 (build 2), 60,815,767 bytes
* SHA-256 `5b90e9d3bb2b5734cb333e1617d702b5a6babdf3f75c931a35242fd73dfd572e` (matches the cloud build's `SHA256.txt`)
* Signing certificate SHA-256 `FD:F1:43:12:F4:77:CD:7A:3C:FA:B8:39:AD:1D:04:5F:8E:7C:57:07:69:C7:7C:78:9F:99:D0:33:7A:8D:E3:4B` (section 8)

Earlier builds stay in their own folders under `builds\testing`.

### Install on a phone

1. Copy the APK to the phone (USB, or Google Drive / email to yourself) and tap it.
2. If asked, allow *Install unknown apps* for the app you opened it from (Files, Drive or Chrome). Keep Play Protect on;
   if it warns about an unknown developer, choose *More details → Install anyway*.
3. **Only once:** if an older RideBooking Test from before 12-Dec-2026 is installed (builds up to `68033a3`, signed with throwaway keys),
   uninstall it first. From 0.1.0 build 1 signed with the fixed key (`fe0536d`) onwards, every new APK installs over the old one.
4. Open the app → Profile → Server address → `http://<PC address>:8080` (phone on the same Wi-Fi as the PC; the emulator uses `http://10.0.2.2:8080`).

## 8. App updates

* **Version**: `version:` in `mobile-app/pubspec.yaml` (for example `0.2.0+3`) and the same in `lib/core/app_update.dart`
  (a test fails if they differ). The build number must go up with every release.
* **Publish a release** (admin portal → System Configuration, Super Admin only, reason required):
  `app.latest_version`, `app.latest_build`, `app.release_notes`, `app.apk_url` (must start with `https://`; `http://` is accepted in testing only),
  `app.apk_sha256`, and `app.min_supported_version` (older apps are told the update is needed).
  Bad versions, links or checksums are refused.
* **In the app**: when a newer build is published, the home screen shows *Update available* with the version, release notes and checksum.
  *Download* opens the link in the browser; Android then asks the user to confirm the install. *Later* hides it until the next build.
  Profile → *Version* checks again at any time. The app never installs anything by itself.
* **Data and sign-in are kept** because the update installs over the old app: same package name and same signing key.

### Fixed testing signing key (created 12-Dec-2026)

* One key, only for `com.ridebokking.test`: RSA 4096, valid until 4-Dec-2056, owner `CN=RideBooking Testing APK, OU=Testing, O=RideBooking, C=IN`, alias `ridebokking-testing`.
* Certificate fingerprints (public, safe to share):
  * SHA-256 `FD:F1:43:12:F4:77:CD:7A:3C:FA:B8:39:AD:1D:04:5F:8E:7C:57:07:69:C7:7C:78:9F:99:D0:33:7A:8D:E3:4B`
  * SHA-1 `05:36:9B:6A:61:88:79:D2:4B:FD:58:33:52:FB:9E:79:26:D7:80:C6`
* Where it is: `%USERPROFILE%\.ridebokking-signing\ridebokking-testing.jks` (folder open to your Windows user only) and the GitHub secrets
  `RB_KEYSTORE_BASE64`, `RB_KEYSTORE_PASSWORD`, `RB_KEY_ALIAS`, `RB_KEY_PASSWORD`. The password is random, was never shown or logged,
  and is kept next to the key in `password.dpapi`, encrypted so only your Windows account on this PC can read it.
* Every cloud build signs with it; a build without the secrets still works but warns that its APK cannot update others.
  `scripts\create-testing-signing-key.ps1` made it and refuses to run again while the key exists.
* Checked: builds `fe0536d` (0.1.0, build 1) and `1362d26` (0.1.1, build 2) have the same certificate. On the Android 16 emulator,
  build 1 was installed, signed in as a test customer, language set to Hindi and accent colour to orange, then build 2 was installed
  over it with no uninstall: the first install time stayed the same, the app opened still signed in, with the same trips, Hindi and orange.
* **Back it up** (if this PC or the key is lost, testers must uninstall once and a new key must be made):
  1. Copy the whole `%USERPROFILE%\.ridebokking-signing` folder to an encrypted USB drive or a password-protected archive kept offline.
  2. Write down the keystore password in your password manager. To see it once, in PowerShell on this PC:
     `$p = Get-Content "$env:USERPROFILE\.ridebokking-signing\password.dpapi" | ConvertTo-SecureString; [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($p))`
     (`password.dpapi` alone cannot be opened on another PC or Windows account, so the written password is needed with the copy.)
  3. Never put the key or password in the project, in chat, or in email. `*.jks`, `*.keystore`, `*.p12` and `*.dpapi` are ignored by git.
* **Production is separate.** The Live app will have its own package name and its own key, made and stored separately (for Google Play,
  with Play App Signing). This testing key must never sign a Live APK, and the Live key must never be added to these testing secrets.

## 9. Status

Done and tested: everything in sections 2–8 except the items below.

Remaining (see doc 21 sections 20 and 21):
* Address search uses OpenStreetMap Nominatim in testing only (free, 1 request per second); Live needs its own server or a paid service.
* Real payment gateway and public hosting: not started, need your approval.
