# RideBooking – Android (Google Play) and Website Production Release

Checked: 13-Dec-2026. **Nothing has been published.** Publishing needs the owner's approval (decision list in HYDERABAD_PILOT_LAUNCH_PLAN.md).

## 1. App identities

| | Testing app (today) | Production app (proposed) |
|---|---|---|
| Package (`applicationId`) | `com.ridebokking.test` – keep unchanged | **`com.ridebokking.app`** (decision D5; permanent once published) |
| App name | RideBooking (testing) | RideBooking |
| Signing | fixed testing key (`%USERPROFILE%\.ridebokking-signing`, GitHub secrets). Never sign production with it | Google **Play App Signing** holds the app signing key; we keep only an **upload key** (new, separate) |
| Distribution | APK file to testers | Android App Bundle (AAB) via Play Console |
| Server | user-editable (default `http://10.0.2.2:8080`) | fixed `https://api.<domain>`, not editable |
| Network | cleartext HTTP allowed | HTTPS only |
| Version | 0.2.2 (build 5) | starts at 1.0.0 (build ≥ 100 recommended to separate from testing builds) |

Both apps can be installed side by side because the package names differ.

## 2. Code changes needed before the first AAB (not done; planned)

1. Gradle **product flavors** `testing` (applicationId `com.ridebokking.test`) and `production` (`com.ridebokking.app`); the `namespace` stays.
2. Per-flavor `network_security_config.xml`: production `cleartextTrafficPermitted="false"`.
3. API base URL by `--dart-define=RB_API_BASE=https://api.<domain>`; hide **Server address** in production builds.
4. Production `signingConfig` using the upload key from GitHub **environment** secrets (`production` environment with required reviewer).
5. Workflow job `release-aab` (manual): `flutter build appbundle --flavor production --release --dart-define=...`, record SHA-256, upload as artifact
   (uploading to Play stays manual at first).
6. Release notes, version bump rule (`pubspec.yaml` and `app_update.dart` stay in sync – existing test).
7. Optional: `firebase_messaging` for push (production Firebase project).

## 3. Signing key protection

* Upload key: generated once (keytool), stored encrypted in the password manager + offline copy; GitHub secret only in the `production` environment.
* If the upload key is lost or leaked, Play Console allows an upload-key reset (the app signing key stays with Google).
* The testing key is never used for production; the production key is never used for testing builds.
* Never commit `.jks`, passwords or `key.properties`; never print them in CI logs (the current workflow already decodes to `$RUNNER_TEMP` and deletes it).

## 4. Google Play tracks

| Track | Use | Gate |
|---|---|---|
| Internal testing | Owner + team, up to 100 testers, minutes to publish | Smoke test against UAT/PROD |
| Closed testing | Pilot operators, drivers, friendly customers | **Personal developer accounts created after 13-Nov-2023 must run a closed test with ≥ 12 testers opted in for 14 continuous days before production access** ([Google Play Help](https://support.google.com/googleplay/android-developer/answer/14151465)). Organisation accounts (with D-U-N-S) are reported exempt – to verify |
| Open testing | Optional public beta | – |
| Production | Hyderabad pilot users | Staged rollout 5 % → 20 % → 50 % → 100 %, halt if crash rate or errors rise |

**Recommendation:** register the Play account as an **organisation** (company with D-U-N-S) – needed anyway for the business name, payments and trust; budget 2–4 weeks
for verification.

## 5. Store listing and policy items

* **Privacy policy URL** (public page on the website) – must describe: phone, name, email, precise location (customers for pickup; drivers while online),
  driver documents (ID, licence, RC, insurance), payment metadata (no card data stored), support messages, SOS location sharing with trusted contacts, retention, deletion.
* **Data safety form**: Personal info (name, phone, email), Location (precise, foreground), Photos/files (driver documents), Financial info (purchase history; card details
  handled by the gateway), App activity, Device IDs (session device id). Data encrypted in transit (HTTPS – production only), deletion available.
* **Account deletion**: the app already has *Delete account* (anonymises personal data, keeps booking/payment records for accounting). Play also requires a
  **web link** to request deletion – add a page on the website.
* **Location permission**: foreground only today (no background location) – keep it that way unless drivers need background tracking (then a declaration video is required).
* **Content rating** questionnaire, target audience 18+, **ads**: none.
* **Financial features declaration** if wallet/loans – not applicable (wallet off).
* Terms of service, refund and cancellation policy, grievance officer contact (IT Rules), and the operator/driver terms – legal review needed.

## 6. App update and rollback

* Play handles updates for the production app; the in-app update check (`app.latest_version`, `app.min_supported_version`) remains for forcing updates.
* Staged rollout + **halt** is the rollback; Android cannot downgrade – ship a fixed build with a higher `versionCode`.
* The backend stays compatible with the previous app version for at least one release.
* Testing APK updates continue through the existing CI artifact + `app.apk_url` flow (no change).

## 7. Website and portals production build

```bash
# per app (customer-web, operator-web, admin-web), from a tagged commit
npm ci
VITE_API_BASE=https://api.<domain> npm run build      # tsc --noEmit && vite build → dist/
```

* Served by Nginx from versioned folders, one host each: `<domain>`/`www`, `operator.<domain>`, `admin.<domain>` (admin keeps `/super-admin`, `/city-admin`, `/support-admin`).
* Backend must allow those origins (gap G3: configurable CORS origins).
* HTTPS with Let's Encrypt, HSTS, CSP; `robots.txt` blocks indexing of the operator and admin hosts.
* Before release: upgrade `react-router-dom` (high-severity advisories, gap G6) and Vite/Vitest, re-run all web tests.

## 8. Custom domain and HTTPS

1. Choose and register the domain (decision D3) – e.g. a `.in` domain (₹600–1,100/year).
2. DNS: `A` records for `@`, `www`, `api`, `operator`, `admin`, `uat*` → the Lightsail static IPs (PROD and UAT separately).
3. Certificates by certbot on each server; auto renewal; alarm 14 days before expiry.
4. Email DNS: SPF, DKIM (SES), DMARC.

## 9. Release checklist (Android)

- [ ] Production flavor, HTTPS only, fixed API URL, server-address setting hidden
- [ ] Upload key created and backed up; Play App Signing enrolled
- [ ] AAB built in CI from a tag; SHA-256 recorded
- [ ] Internal track smoke test (sign-up with real OTP, bus booking with gateway test mode in UAT)
- [ ] Closed test (12 testers × 14 days if personal account)
- [ ] Privacy policy, terms, deletion page live; Data safety and content rating done
- [ ] Owner approval to publish (decision D11)
