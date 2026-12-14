# RideBokking DEV Hosting — preparation branch

Branch: `dev-hosting-preparation`  
Base: `main` (left unchanged)  
Purpose: internet-accessible DEV environment for invited testers. This is **not production**.

## What the repository currently supports

- Java 21 / Spring Boot backend image: `infrastructure/Dockerfile.backend`.
- PostgreSQL schema migrations are managed by Flyway.
- Three Vite web apps: `admin-web`, `operator-web`, `customer-web`.
- Each web app reads its API origin from the build-time variable `VITE_API_BASE`.
- Backend's `testing` profile enables test data and fixed test OTP behaviour. Do not expose this profile publicly until test accounts, OTP behaviour, and access controls are reviewed.
- Backend CORS currently permits localhost/private-network origins only. Production profile does not currently read an environment-provided allowed-origin list. A hosted web deployment will fail browser API calls until this is addressed.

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
4. Add configurable CORS allow-list support and set it to the exact three web origins.
5. Confirm the backend can run with external PostgreSQL under a dedicated DEV profile without loading test seed data or enabling test-only OTP shortcuts.
6. Build and test all three static web images with `VITE_API_BASE=https://api.dev.<domain>`.
7. Configure HTTPS, firewall rules, backups, health monitoring, and a documented restore procedure.
8. Configure the Flutter testing APK's server URL and run remote-device smoke tests.

## Current status

No cloud VM, DNS, domain, or public endpoint has been created. No database has been migrated to a hosted server. This document records the code-level findings and deployment requirements only.
