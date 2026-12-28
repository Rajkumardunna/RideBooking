# 16 – Known Issues and Blocked Items

Simple English. Last updated: 11-Dec-2026. Each item says why and what is needed.

## A. Blocked – waiting for an outside account, approval or decision

| # | Item | Why blocked | Needed |
|---|---|---|---|
| B1 | Real online payments | No payment gateway merchant account/keys | Gateway approval (e.g. Razorpay KYC), keys, then add the gateway class (see doc 11) |
| B2 | Real SMS (OTP, alerts) | No SMS provider account | SMS provider + DLT registration (India) + sender ID/templates |
| B3 | Real email | No SMTP/email service | Email service account and domain |
| B4 | Push notifications | No Firebase project | Firebase project + `google-services.json` + server key |
| B5 | Travel insurance | No authorised insurance partner | Partner contract and API. Until then insurance is never sold or shown as covered. |
| B6 | iOS app build | Needs a Mac with Xcode and an Apple Developer account | Mac + account |
| B7 | Maps routing (road distance, real ETA) | No maps provider key | Google Maps / Mapbox / OSRM server. Until then: straight-line distance × road factor (setting `maps.road_factor`). Map tiles use OpenStreetMap. The line drawn on the LocalRide map follows the roads since 28-Dec-2026 (`maps.route.enabled`, `maps.route.url`), using a free public OSRM server meant for light use (1 request per second). Before public launch: own OSRM server, its https link in `maps.route.url`. |
| B8 | Production hosting | No AWS account set up | AWS account + steps in doc 14 |
| B9 | Legal/operational checks | Business decisions | Transport rules for carpooling/local rides, operator agreements, privacy policy, terms, GST |
| B10 | FriendlyRide monetisation | Spec: free during launch | Separate decision + legal review |
| B11 | Wallet | Spec: disabled until properly built and approved | Decision + build |
| B12 | Birthday discount | Spec: off at launch | Admin switches on when business is ready |

## B. Known limitations of the PC/tools

| # | Item | Detail |
|---|---|---|
| T1 | Git not installed | GitHub and mirrors are blocked. Flutter uses a small read-only helper (`D:\DevTools\gitshim`). Install real Git for Windows when possible. |
| T2 | Embedded PostgreSQL | Creating a new database cluster fails under `C:\Users` and sometimes on `D:`. Fixed by copying a known-good cluster (`D:\DevTools\pgdata\template`). |
| T3 | Redis | Not installed. Rate limits and settings cache are in memory (fine for one server). |
| T4 | Docker | Not installed. Docker files are ready in `infrastructure/` but not tested. |
| T5 | Slow machine | Backend test start-up takes about 2–3 minutes. |
| T6 | Project moved to a new PC (12-Dec-2026) | Now at `D:\Claude_Projects\RideBokking`. Old logs still show the previous PC folder path. |
| T7 | Windows Smart App Control (new PC) | It is ON and blocks unsigned Windows programs: Flutter's `dart.exe` and PostgreSQL (`initdb.exe`). It is kept ON on purpose. Builds and backend tests run in **WSL Ubuntu** instead (`scripts/wsl/*.sh`). Installing WSL needs the PC owner (administrator). |

## C. Functional gaps (to be updated as work finishes)

See `Development_Recovery_Report.md` and `03_Feature_Implementation_Report.md` for the current
status of every feature. Anything marked PARTIAL, IMPLEMENTED or PENDING there is not finished or not tested.

## D. DEV environment (14-Dec-2026)

| # | Issue | Status / workaround |
|---|---|---|
| D1 | No SMS provider | Indian SMS needs DLT registration. DEV uses OTP mode TEST; notification SMS are only recorded (`TEST_ONLY`). |
| D2 | Push notifications | FCM sender built; the app does not register a push token yet (needs the owner's Firebase project). |
| D3 | Uploads on Render's local disk | Fixed (V28): uploads are stored in PostgreSQL (`RB_STORAGE_PROVIDER=DATABASE`, default) and survive redeploys. Files uploaded before V28 on Render were already lost and must be uploaded again. Total limit `RB_STORAGE_DB_MAX_MB` (400). Move to `S3` when files grow. |
| D4 | Render free database | No backups and it expires. Use `scripts/db/dev-db-backup.sh`; check the plan date. |
| D5 | Scheduled health check | GitHub runs schedules only from `main`; run `dev-health` by hand until then. |
| D6 | Customer website | No bus resale, waitlist, corporate or insurance pages (resale exists in the Android app; waitlist in neither). |
| D7 | Ride-type names | Ratings/trip share use `LOCAL`/`FRIENDLY`; safety uses `LOCAL_RIDE`/`FRIENDLY_RIDE`. Safety accepts both. |

## E. After the final completion round (14-Dec-2026)

- Push: server side ready; the app's token hook does nothing until a Firebase project and `google-services.json` exist. No delivery has been tested.
- Telugu and Hindi texts for the splash and branding are developer drafts; a native speaker should review them.
- A stale `backend/target` can break the DEV profile ("more than one migration with version 7"); build with `mvn clean package`.
- Hosted DEV, the APK and physical phones are not yet verified.
