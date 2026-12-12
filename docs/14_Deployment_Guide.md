# 14 – Deployment Guide

Simple English. Last updated: 11-Dec-2026.

## A. Testing environment on one Windows PC (what we use now)

1. Tools: Java 21 (`D:\DevTools\jdk21`), Maven, Node.js. PostgreSQL is **not** needed.
2. Start the backend:
   ```
   powershell -File scripts\run-backend.ps1
   ```
   - It builds the backend (first time) and starts it on port 8080.
   - It starts its own PostgreSQL. Data folder: `D:\DevTools\pgdata\app` (kept between runs).
   - It loads test data and test accounts (see `README.md`).
   - Log: `builds\reports\backend-run.log`.
   - First start takes several minutes on this PC.
3. Check it works: open `http://localhost:8080/actuator/health` → `{"status":"UP"}`.
4. Dashboards: in `admin-web` and `operator-web` run `npm install` once, then `npm run dev`.
5. Phone: install the Testing APK; set *Settings → Server address* to `http://<PC IP>:8080`.
   The phone and PC must be on the same Wi-Fi. Allow port 8080 in Windows Firewall if needed.

### Why the database folder is on D:
On this PC, PostgreSQL files created under `C:\Users\...` disappear while the database is
being created (security software). On `D:` it works. Do not change it to a `C:\Users` folder.

### Reset the testing database
Stop the backend, delete `D:\DevTools\pgdata\app`, start again. All test data is created again.

## B. Testing environment with Docker (another machine)

`infrastructure/docker-compose.testing.yml` – backend + PostgreSQL 17 + Redis. Set
`RB_TEST_DB_PASSWORD` and `RB_JWT_SECRET` first.

## C. Production (NOT done yet – needs approval)

Follow `18_Build_And_Release_Guide.md` part "Live release". Short version:

1. AWS setup as in `infrastructure/README.md`.
2. Create the production database (empty). Flyway creates tables at first start.
   Production never loads the `db/testdata` folder.
3. Put secrets in AWS Secrets Manager: `RB_DB_URL`, `RB_DB_USER`, `RB_DB_PASSWORD`,
   `RB_JWT_SECRET`, payment gateway keys, SMS/email/push keys.
4. Run the container with `SPRING_PROFILES_ACTIVE=production`.
5. Create the first Super Admin account (one-time admin script, to be written before Live).
6. Configure cities, operators, prices from the Admin dashboard.

## D. Backups

Production: RDS automatic daily backups (keep 30 days) + point-in-time recovery. Test a restore every month.
Testing PC: copy the `D:\DevTools\pgdata\app` folder while the backend is stopped.
