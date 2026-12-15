# RideBooking DEV Hosting — preparation

Branch: `dev_141226`  
Base: `main` (left unchanged)  
Purpose: internet-accessible DEV environment for invited testers. This is **not production**.

## What the repository currently supports

- Java 21 / Spring Boot backend image: `infrastructure/Dockerfile.backend`.
- PostgreSQL schema migrations are managed by Flyway.
- Three Vite web apps: `admin-web`, `operator-web`, `customer-web`.
- Each web app reads its API origin from the build-time variable `VITE_API_BASE`.
- Backend's `testing` profile enables test data and fixed test OTP behaviour. Do not expose this profile publicly until test accounts, OTP behaviour, and access controls are reviewed.
- Backend CORS supports a comma-separated `RB_CORS_ALLOWED_ORIGIN_PATTERNS` allow-list. Local testing retains localhost/private-network origins; hosted DEV/production must set the exact web origins through this variable.

## Proposed DEV topology

Use one Linux VM with Docker Compose:

- Caddy: HTTPS reverse proxy and automatic certificate renewal.
- Backend: existing Java 21 container.
- PostgreSQL: separate container with a named persistent volume.
- Admin, Operator, Customer: three static web containers.
- Hostnames (to be configured after a domain is available):
  - `admin.dev.<domain>`
  - `operator.dev.<domain>`
  - `app.dev.<domain>`
  - `api.dev.<domain>`

The Android testing APK must use the HTTPS API hostname in its Server address setting.

## Persistent data and recovery requirements

- PostgreSQL data must live in a named Docker volume (not the container writable layer).
- Database backups must be copied off the VM on a schedule and restore-tested.
- Compose services must use `restart: unless-stopped` and health checks.
- VM boot must start Docker and the Compose stack automatically.
- Do not run `docker compose down -v`; that deletes the database volume.
- Store all secrets in a server-side `.env` file with restrictive permissions. Never commit it.

## Blockers before a safe first deployment

1. Choose and provision a VM host. A free VM may be reclaimed or unavailable; no free-tier promise is made here.
2. Register/choose a domain and point DNS records to the VM.
3. Decide the DEV authentication/OTP approach. The current testing profile's fixed test OTP is unsuitable for an internet-facing public endpoint.
4. Set `RB_CORS_ALLOWED_ORIGIN_PATTERNS` to the exact three hosted web origins and verify browser preflight/API calls.
5. Confirm the backend can run with external PostgreSQL under a dedicated DEV profile without loading test seed data or enabling test-only OTP shortcuts.
6. Build and test all three static web images with `VITE_API_BASE=https://api.dev.<domain>`.
7. Configure HTTPS, firewall rules, backups, health monitoring, and a documented restore procedure.
8. Configure the Flutter testing APK's server URL and run remote-device smoke tests.

## Current status

No cloud VM, DNS, domain, or public endpoint has been created. No database has been migrated to a hosted server. This document records the code-level findings and deployment requirements only.

## Deployment files prepared on `dev_141226`

- `docker-compose.dev.yml` — DEV stack for PostgreSQL, backend, three web apps, and Caddy.
- `Dockerfile.web` and `nginx.conf` — reusable Vite static-web image and SPA routing.
- `Caddyfile` — HTTPS host routing for the four DEV hostnames.
- `.env.example` — names of the server-side settings required before deployment.

From this directory on a Linux host with Docker Compose installed, copy `.env.example` to `.env`, replace every example hostname and secret, then validate with:

```sh
docker compose --env-file .env -f docker-compose.dev.yml config
```

Do not run `docker compose up` on a public server until the pre-deployment security checks below are complete. Do not commit the real `.env`.

## Important deployment gates still open

- A real VM, DNS records, and domain are still required. Ports 80 and 443 must reach the VM.
- The current compose file selects the production Spring profile to avoid the testing profile's embedded database, test fixtures, and fixed test OTP. It does **not** make OTP delivery production-ready.
- SMS/email/push providers are currently set to `NONE`; account registration or recovery flows that require those channels will not work until a provider is integrated and verified.
- Review production startup validation and payment configuration before starting the stack. The sandbox payment simulator must never be exposed as a real payment flow.
- Validate the backend image health check in a clean Docker build; the existing backend Dockerfile's health check uses `wget`, which must be present in its runtime image.
- Backups must be copied off the VM and restore-tested. The named PostgreSQL volume is persistent but is not itself a backup.
- The Flutter testing APK still needs its Server address changed to the final HTTPS API URL, then rebuilt and remotely smoke-tested.
