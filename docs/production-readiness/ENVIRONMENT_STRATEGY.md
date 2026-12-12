# RideBokking – Four-Environment Strategy (DEV, QA, UAT, PROD)

Checked: 13-Dec-2026. Domain names below use the placeholder `<domain>` because no domain is registered yet (decision D3 in
HYDERABAD_PILOT_LAUNCH_PLAN.md). Nothing here has been provisioned.

## 1. Principles

1. **Four independent data stores.** DEV, QA, UAT and PROD never share a database, bucket, secret, signing key, SMS sender or payment account.
2. **Data never flows down to up.** Test data never enters UAT or PROD. Production data is never copied to DEV, QA or UAT (not even for debugging).
   Restore tests of production backups happen in a temporary, isolated restore instance that is deleted afterwards.
3. **Same code, different configuration.** One build of the backend jar and the web apps is promoted QA → UAT → PROD; only environment variables differ.
4. **Forward-only migrations.** Flyway runs the same migrations everywhere; test data scripts (`db/testdata`) load only in the `testing` profile.
5. **Secrets outside Git.** No password, key or token in the repository, documents or logs.

## 2. Overview

| | DEV | QA | UAT | PROD |
|---|---|---|---|---|
| Purpose | Daily development on the PC | Automated tests on every push | Acceptance testing by the owner, operators and drivers before release | Real customers |
| Where | Developer PC (Windows) | GitHub Actions runners (ephemeral) | AWS Lightsail Mumbai, small instance | AWS Lightsail Mumbai (see AWS_DEPLOYMENT_PLAN.md) |
| Spring profile | `testing` | `testing` | `uat` (**to be added**, gap G8) | `production` |
| Customer website | `http://localhost:5175` | built, not served | `https://uat.<domain>` | `https://<domain>` (`www`) |
| Operator portal | `http://localhost:5174` | built | `https://uat-operator.<domain>` | `https://operator.<domain>` |
| Admin portal | `http://localhost:5173/{super,city,support}-admin` | built | `https://uat-admin.<domain>/…` | `https://admin.<domain>/super-admin`, `/city-admin`, `/support-admin` |
| Backend API | `http://localhost:8080` | `localhost` inside the runner | `https://uat-api.<domain>` | `https://api.<domain>` |
| Android app | `com.ridebokking.test`, testing key | APK artifact from CI | `com.ridebokking.test` pointed at UAT, or Play internal track of the production app with a UAT build flavor (decision D6) | `com.ridebokking.app` (proposed), Play App Signing |
| Database | PostgreSQL 18 on PC, `ridebokking_dev` (never reset) and `ridebokking_it` (tests) | PostgreSQL 14 service container `ridebokking_it`, destroyed after the run | PostgreSQL on the UAT instance, `ridebokking_uat` | Lightsail managed PostgreSQL, `ridebokking_prod`, private |
| Redis | not used | not used | not used | not used in the pilot (only when 2+ backend instances, see AWS plan) |
| Test data | Yes (seeders, 9000000xxx accounts) | Yes (created and emptied per run) | No seeders. UAT-only accounts created by hand, numbers recorded in a UAT sheet | Never |
| SMS | Server log only (`LOG_TEST`), code shown on screen, `123456` for test accounts | Log only | Real DLT SMS **only to an allowlist of tester numbers** (needs code change) or log only until DLT is approved | Real DLT transactional SMS (after approval) |
| Payments | `SANDBOX_SIMULATOR` | `SANDBOX_SIMULATOR` | Payment gateway **test mode** keys (after adapter exists) | Gateway live keys (after approval and KYC) |
| Email / push | Log only | Log only | Log or SES sandbox / FCM test project | SES / FCM production (optional at pilot start) |
| Maps | OSM tiles + Nominatim (testing only) | none | Chosen provider, UAT key with low quota | Chosen provider, PROD key with budget alerts |
| Documents | `uploads/driver-docs` on PC | temp folder | UAT disk + UAT bucket | PROD disk + private PROD bucket |
| Backups | Not needed (never wipe; Git holds code) | None (ephemeral) | Weekly snapshot, 2 kept | Daily managed DB backup + PITR, nightly `pg_dump` to bucket, daily instance snapshot (§6) |

## 3. Secrets and environment variables

| Variable | DEV | QA | UAT | PROD | Stored in |
|---|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | testing (default) | testing | uat | production | env file |
| `RB_DB_URL`, `RB_DB_USER` | script | workflow | `jdbc:postgresql://localhost:5432/ridebokking_uat`, `rb_uat_app` | managed DB private endpoint, `rb_prod_app` | env file |
| `RB_DB_PASSWORD` / `RB_TEST_DB_PASSWORD` | Windows user variable | workflow constant (throwaway CI DB) | generated, UAT only | generated, PROD only | env file `chmod 600` (root) + offline password manager |
| `RB_JWT_SECRET` | testing key (allowed only in testing) | testing key | 64+ random chars, UAT only | 64+ random chars, PROD only | same |
| `RB_PAYMENT_PROVIDER` + gateway key id/secret/webhook secret | SANDBOX_SIMULATOR | SANDBOX_SIMULATOR | gateway test keys | gateway live keys | same |
| `RB_SMS_PROVIDER` + SMS API key, sender id, template ids | LOG | LOG | LOG or provider + allowlist | provider | same |
| `RB_EMAIL_PROVIDER`, `RB_PUSH_PROVIDER` | LOG | LOG | LOG / test | provider or NONE | same |
| `RB_GEOCODER`, map keys | nominatim | none | provider (UAT key) | provider (PROD key) | same / app build config |
| `RB_UPLOAD_DIR` | `uploads` | temp | `/var/lib/ridebokking/uploads` | `/var/lib/ridebokking/uploads` | env file |
| `RB_CORS_ORIGINS` (**new**, gap G3) | localhost | – | UAT web origins | PROD web origins | env file |
| `VITE_API_BASE` | unset (auto) | unset | `https://uat-api.<domain>` | `https://api.<domain>` | build command |
| Android signing | testing key (`%USERPROFILE%\.ridebokking-signing`, GitHub secrets) | same | same / upload key | **upload key** (new, separate), Play App Signing holds the app key | password manager + GitHub environment secrets with required reviewer |
| AWS access | – | – | IAM user `uat-deployer` | IAM user `prod-deployer`, MFA on root | AWS console |

Rules: production secrets are generated on the production server or in the password manager, never sent in chat or email, never printed in logs.
GitHub secrets for production go into a protected **GitHub Environment** (`production`) that requires the owner's approval to use.

## 4. Deployment process

| Step | DEV | QA | UAT | PROD |
|---|---|---|---|---|
| Trigger | Developer runs `START-RIDEBOKKING.ps1 -Rebuild` | Every push to `main` (`testing-build`) | Manual "Deploy UAT" workflow (to be written) after QA green | Manual "Deploy PROD" workflow with approval, only for a commit already accepted in UAT, tagged `vX.Y.Z` |
| Backend | local jar | tests only | copy versioned jar to `/opt/ridebokking/releases/<version>`, switch symlink, restart service, health check | same as UAT + pre-deploy DB backup |
| Web apps | Vite dev servers | build only | upload `dist/` to versioned folders, switch symlink | same |
| Android | local/CI APK | CI APK | Play internal testing or APK | Play closed → production, staged rollout |

## 5. Database migration strategy

1. Migrations are files `V<n>__*.sql`, never edited after merge; only new files are added (already the project rule).
2. **Expand → deploy → contract:** add new columns/tables first (old code still works), deploy code, remove old columns in a later release.
3. QA runs all migrations on an empty database every push. UAT runs them on UAT data. PROD runs them only after UAT accepted the same version.
4. Before PROD migration: manual managed-DB snapshot + `pg_dump`. The backend runs Flyway at start; if Flyway fails, the service does not start and the old
   release is started again (the schema change was rolled back by PostgreSQL's transactional DDL for most statements).
5. Production uses two DB roles: `rb_prod_owner` (owns schema, used only for migrations) and `rb_prod_app` (data access only). **Note:** today the backend uses one
   role for both; separating them needs a small configuration change (Flyway user/password properties) – planned, not done.
6. Keep migrations compatible with the PostgreSQL major version of the managed service (**to verify:** versions offered by Lightsail managed databases in Mumbai);
   QA should run on that same major version.

## 6. Backup and recovery

| Item | UAT | PROD | Retention |
|---|---|---|---|
| Database | Weekly instance snapshot | Managed DB automatic daily backup with point-in-time restore (**to verify** retention: Lightsail documents 7 days) + nightly `pg_dump -Fc` to private bucket | PITR window; dumps 30 days |
| Driver documents | Weekly snapshot | Daily instance snapshot + nightly `aws s3 sync`-style copy to private bucket (encrypted at rest) | 30 days |
| Configuration | snapshot | env file copy in password manager; Nginx/systemd files in Git (`infrastructure/`) | always |
| Restore test | – | **Monthly**: restore latest dump into a temporary DB, run row counts and a smoke login, delete it; record result in a restore log | 12 months of logs |

Targets for the pilot (**assumptions**, to be confirmed by the owner): RPO ≤ 24 h for documents, ≤ 5 min for the database (PITR); RTO ≤ 4 h.

## 7. Rollback strategy

* **Backend:** previous jar kept in `releases/`; switch symlink and restart (< 2 minutes). Allowed only when the previous version is compatible with the current
  schema – guaranteed by the expand/contract rule.
* **Database:** no automatic down-migrations. Bad data change → restore to point in time into a **new** DB instance, verify, then switch the connection string.
* **Web apps:** previous `dist` folder kept; switch symlink.
* **Android:** an installed APK/AAB cannot be downgraded. Halt the staged rollout in Play Console and ship a fix with a higher `versionCode`.
  Backend stays backward compatible with the previous app version (`app.min_supported_version` forces updates only when necessary).
* **Configuration (system settings):** every change has an audit entry with old and new value; revert from the admin portal.

## 8. Data isolation checks (run before each UAT/PROD release)

* PROD database has 0 users whose phone starts with `900000` and 0 rows with `users.test_account = true`.
* PROD env file has no `SANDBOX`, `LOG`, `testing` values; backend start log shows `rb.env=production`.
* UAT and PROD use different JWT secrets (tokens from one are rejected by the other).
* PROD Android build uses `com.ridebokking.app` and HTTPS only.
