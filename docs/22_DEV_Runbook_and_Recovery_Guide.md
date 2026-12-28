# DEV Runbook and Developer Recovery Guide

Simple English. Branch `dev_141226`. Written 14-Dec-2026.
This is for the **DEV** environment (internet-facing, test data only). It is not a production guide.
No passwords, keys or codes are written here. Real values live only in the hosting dashboard.

## 1. What runs where

| Part | Where | Notes |
|---|---|---|
| Backend API | Render web service `ridebokking-dev-api` (branch `dev_141226`) | Spring profile **must be `dev`** |
| Database | Render PostgreSQL | Free databases expire: check the plan and date in the Render dashboard |
| Admin, Operator, Customer portals | Static sites (Render static site, or the nginx image in `infrastructure/dev`) | Built with `VITE_API_BASE=https://<api>` |
| Android DEV APK | GitHub Actions `dev-build` → `android-dev-apk`, or built on the PC | Points to the HTTPS DEV API by default |

## 2. Backend settings (Render → service → Environment)

Required:

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` (never `production` or `testing` on DEV). Required: the backend Docker image defaults to `production`, which needs live Razorpay keys and refuses to start without them |
| `RB_PAYMENT_PROVIDER` | `SANDBOX_SIMULATOR` (no real money; production refuses it) until Razorpay test keys exist, then `RAZORPAY`. `NONE` turns online payment off |
| `RB_DB_URL` | JDBC form: `jdbc:postgresql://<host>:5432/<db>?sslmode=require` (Render shows `postgres://…`; rewrite it) |
| `RB_DB_USER`, `RB_DB_PASSWORD` | from the Render database page |
| `RB_JWT_SECRET` | random, 64+ characters, DEV only |
| `RB_CORS_ALLOWED_ORIGIN_PATTERNS` | the three portal origins, comma-separated, `https://…` |
| `RB_PUBLIC_CUSTOMER_WEB_URL` | customer portal origin (email links and trip-share links) |
| `RB_OTP_MODE` | `TEST` (DEV default). `SMS` only after a real SMS provider exists |
| `RB_OTP_TEST_STRATEGY` | `GENERATED` (codes read from the admin "Verification Codes" page) or `FIXED` with `RB_OTP_TEST_CODE` |
| `RB_DEV_ACCESS_KEY` | random 24+ characters; only for automated test scripts (`GET /api/dev/otp`) |

First start only (creates the first Super Admin, then set `…ENABLED=false`):
`RB_BOOTSTRAP_SUPER_ADMIN_ENABLED=true`, `RB_BOOTSTRAP_SUPER_ADMIN_PHONE`, `RB_BOOTSTRAP_SUPER_ADMIN_NAME`,
`RB_BOOTSTRAP_SUPER_ADMIN_PASSWORD_HASH` (a BCrypt hash, never the password itself).

Optional, when available:

| Feature | Variables |
|---|---|
| Razorpay **test mode** | `RB_PAYMENT_PROVIDER=RAZORPAY`, `RB_RAZORPAY_KEY_ID` (`rzp_test_…` only – live keys are refused), `RB_RAZORPAY_KEY_SECRET`, `RB_RAZORPAY_WEBHOOK_SECRET`. Webhook URL in Razorpay: `https://<api>/api/public/payments/razorpay/webhook` |
| Durable uploads | Default `RB_STORAGE_PROVIDER=DATABASE` keeps uploads in PostgreSQL table `stored_files` (survives redeploys; limit `RB_STORAGE_DB_MAX_MB`, default 400 MB of the 1 GB free DB). Do NOT set `LOCAL` on Render. For many/large files: `RB_STORAGE_PROVIDER=S3`, `RB_STORAGE_S3_ENDPOINT`, `RB_STORAGE_S3_BUCKET`, `RB_STORAGE_S3_REGION`, `RB_STORAGE_S3_ACCESS_KEY`, `RB_STORAGE_S3_SECRET_KEY` (private bucket). Without it, uploaded documents are lost at every redeploy (the log warns at start-up). |
| Email | `RB_EMAIL_PROVIDER=SMTP`, `RB_SMTP_HOST`, `RB_SMTP_PORT` (587), `RB_SMTP_USERNAME`, `RB_SMTP_PASSWORD`, `RB_SMTP_FROM` |
| Push | `RB_PUSH_PROVIDER=FCM`, `RB_FCM_SERVICE_ACCOUNT_JSON_BASE64` (backend) + GitHub repository variables `RB_FIREBASE_API_KEY`, `RB_FIREBASE_APP_ID`, `RB_FIREBASE_SENDER_ID`, `RB_FIREBASE_PROJECT_ID` (APK build) |
| Chat auto-translate | `RB_TRANSLATE_PROVIDER=GOOGLE` + `RB_TRANSLATE_API_KEY` (or `AZURE` + key + `RB_TRANSLATE_AZURE_REGION`) |
| SMS | Not built: India needs DLT registration first. DEV uses `RB_SMS_PROVIDER=LOG` (status `TEST_ONLY`). |

Health check path for Render: `/actuator/health`.

**Memory (512 MB instance).** The backend image starts Java with `JAVA_OPTS` (heap 35% of RAM, capped metaspace and
code cache, small thread stacks) and the `dev` profile uses 5 DB connections and 40 request threads. Measured locally at
512 MB: ~400 MB after start, ~440 MB under load. Only change these on a bigger plan: `JAVA_OPTS` (e.g.
`-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError` on 2 GB), `RB_DB_POOL_SIZE`, `RB_TOMCAT_MAX_THREADS`.
`RB_SWAGGER_ENABLED=false` saves about 30 MB more.

## 3. Portal settings

Build command `npm ci && npm run build`, publish folder `dist`, build variable `VITE_API_BASE=https://<api>`.

**Render static site** (Settings):
- Redirects/Rewrites: source `/*`, destination `/index.html`, action **Rewrite** (deep links such as `/trips/local/5` must work).
- Headers, path `/*`: copy each line of `infrastructure/dev/security-headers.inc`, replacing `${RB_API_ORIGIN}` with the API origin. `dev-build.yml` adds the missing ones by itself on every website deploy (`scripts/render-security-headers.sh`).
  Add `Cache-Control: no-cache` for `/index.html` and `Cache-Control: public, max-age=31536000, immutable` for `/assets/*`.

**nginx image** (`infrastructure/dev/Dockerfile.web`): already does all of the above. Verified 14-Dec-2026 with nginx:
deep links return the app, `/assets/*` immutable, `index.html` no-cache, CSP and other headers on every response.

## 4. Monitoring

- `node scripts/dev-health-check.mjs` with `RB_DEV_API_URL`, `RB_DEV_ADMIN_URL`, `RB_DEV_OPERATOR_URL`, `RB_DEV_CUSTOMER_URL`.
  It checks https everywhere, API health UP, environment label `DEV`, http→https, portal deep links, security headers
  and CORS for each portal. Read-only.
- GitHub: Actions → `dev-health` → Run workflow (same check; uses the same names as repository **variables**).
  The 6-hourly timer works only once the file is on the default branch.
- Free Render services sleep when idle; the first request can take ~50 s. The check allows 60 s.
- Admin portal → SOS & Safety refreshes every 15 s and shows a banner for a new SOS.

## 5. Backups and restore test

Render free PostgreSQL has **no backups**. Take one before every risky change and at least weekly:

```sh
export RB_BACKUP_DB_URL='postgresql://<user>@<external-host>:5432/<db>?sslmode=require'
export PGPASSWORD='<from the Render dashboard>'      # type it; do not save it in files or chat
scripts/db/dev-db-backup.sh ./backups                # writes ridebokking-dev-<time>.dump and checks it
```

Prove it restores (into an **empty** scratch database; the script refuses a non-empty one):

```sh
createdb rb_restore_check
RB_RESTORE_DB_URL='postgresql://localhost/rb_restore_check' scripts/db/dev-db-restore-check.sh backups/<file>.dump
```

Both scripts were run on 14-Dec-2026 against the local testing database: backup 368 KB, restored row counts equal
to the source (users 14, payments 3, bus bookings 3, local rides 1), second restore refused.
Keep dump files private (they hold test users' data) and off GitHub.

## 6. Recovery: what to do when…

| Problem | Do this |
|---|---|
| Admin login says "Mobile number or password is wrong" on a new DB | No Super Admin yet: set the bootstrap variables (section 2), redeploy, sign in, then set `…ENABLED=false`. |
| App shows "Cannot reach the server" or "The server is taking too long" | 1) Open `<api>/actuator/health` in a phone browser: it must say UP. A sleeping free Render service can take up to a minute to wake; the app now pings it at start-up and retries each read once. 2) The DEV APK always uses its built-in HTTPS address (an address saved by an older local build is ignored). 3) Run `flutter test test/live_dev_api_test.dart --dart-define=RB_LIVE_API=<api>` for the app's own network calls against the server. |
| App splash never ends | Fixed 15-Dec-2026: start-up waits at most 6 s for settings and translations (they finish in the background) and at most 20 s to restore a signed-in session; then it opens, or shows **Try again** (the sign-in is kept). |
| BookTheBus shows no popular routes, search finds no buses, LocalRide says "No vehicle types are set up" | Not a connection problem: DEV data. The DEV seed adds only Hyderabad. A Super Admin adds cities, LocalRide fares (Pricing) and operators add routes and trips. |
| OTP never arrives | DEV has no SMS. Check `RB_OTP_MODE=TEST`. Super/Support Admin → "Verification Codes" shows the latest code. `503 OTP_DELIVERY_UNAVAILABLE` means mode is SMS without a provider. |
| Account locked | 5 wrong passwords lock for 15 minutes (stored in the DB). Wait, or use "Forgot password" (OTP), which sets a new password and clears the lock. |
| App shows "PRODUCTION" or "TESTING" on DEV | `SPRING_PROFILES_ACTIVE` is wrong. It must be `dev`. |
| Start-up fails: "OTP mode TEST is not allowed" | The production profile is active. Use `dev` on DEV. |
| Start-up fails: Razorpay live key refused | DEV accepts only `rzp_test_` keys. |
| Portal page reload gives 404 | Static-site rewrite `/*` → `/index.html` missing (section 3). |
| Portal cannot reach API (CORS error in the browser console) | Add the portal origin to `RB_CORS_ALLOWED_ORIGIN_PATTERNS`, redeploy. `dev-health-check` names the missing one. |
| Uploaded documents disappeared after deploy | Storage is LOCAL. Configure S3 (section 2); ask users to upload again. |
| Payment paid at Razorpay but shows pending | The webhook fixes it; the expiry job also asks Razorpay before failing. Check the webhook URL and secret. |
| Bad deploy | Render → service → Events → roll back to the previous deploy. Database changes are not rolled back: restore a backup if a migration damaged data. |
| Database expired or lost | Create a new database, set `RB_DB_*`, restore the latest dump with `pg_restore --no-owner --dbname=<new>`, redeploy. Without a dump, Flyway rebuilds an empty schema; use the bootstrap again. |
| Migration error "out of order" / checksum | Never edit an applied migration. Add a new `V<n>__…sql`. DEV seed files use numbers 9100+. |

## 7. Rebuild the whole stack from scratch (developer)

1. `git clone` the repository, `git checkout dev_141226`.
2. Backend tests: `cd backend && mvn -B test` (Linux: add `-Drb.test.pgtemplate=`). Expected: all pass (137 on 14-Dec-2026).
3. Run locally: `java -jar backend/target/ridebokking-backend-*.jar` (testing profile, embedded database, test accounts from the README).
4. Web: in each of `admin-web`, `operator-web`, `customer-web`: `npm ci && npx vitest run && npm run build`.
5. Mobile: `cd mobile-app && flutter pub get && flutter analyze && flutter test`.
6. End-to-end against the local backend: `node tests/e2e/platform-e2e.mjs` (API, 94 checks) and
   `cd tests/e2e && npm install && node browser-smoke.mjs` (all roles, phone/tablet/desktop; needs Chrome, see the file header).

## 8. Checks done and recommendations (14-Dec-2026)

**DEV-profile start-up check (local copy of the DEV setup, not Render):** fresh PostgreSQL, `SPRING_PROFILES_ACTIVE=dev`, OTP TEST mode
with generated codes, Super Admin bootstrap. Result: health UP; migrations V1 to V9 and V9100 applied; `app-config` says DEV with the
branding and splash defaults; the bootstrap Super Admin logged in; a new customer registered and logged in with a TEST OTP read through
`/api/dev/otp` (wrong or missing key gives 404); OTP send answered `sent=false, delivery=TEST`. With `SPRING_PROFILES_ACTIVE=production`
and `RB_OTP_MODE=TEST` the server refused to start, as designed. Missing `RB_JWT_SECRET` also stops start-up with a clear message.

**Build note:** always `mvn clean package`. A stale `target` folder kept the old `db/dev/V7` seed and broke the DEV start-up.
(Render builds from a fresh checkout, so it is not affected.)

**Storage recommendation:** Cloudflare R2 through the existing `S3` provider (`RB_STORAGE_S3_ENDPOINT=https://<account>.r2.cloudflarestorage.com`,
`RB_STORAGE_S3_REGION=auto`, private bucket, an access key limited to that bucket). Reasons: S3-compatible so no code change, no egress fees,
small free allowance. Limits: needs a Cloudflare account (your approval), the free allowance can change, the code was tested only against a
local stub and the AWS SigV4 example values, not a real bucket. AWS S3 works the same way with `RB_STORAGE_S3_REGION=<aws-region>`.
Local disk is fine for testing only; Render wipes it on every deploy.

**Razorpay test mode steps (after you approve):** in the Razorpay dashboard switch to Test Mode, create test API keys, add a webhook for
`https://<api>/api/public/payments/razorpay/webhook` with events `payment.captured`, `payment.failed`, `order.paid`, `refund.processed`,
`refund.failed` and a webhook secret; then set the four Razorpay variables in §2 on Render and redeploy. Live keys (`rzp_live_…`) are refused on DEV.
