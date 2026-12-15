# RideBooking – AWS Deployment Plan and Production Architecture

Checked: 13-Dec-2026. **Nothing has been provisioned or purchased.** Prices are in MONTHLY_COST_ESTIMATE.md with sources; figures marked
**to verify** must be confirmed on the official AWS pricing pages (in the AWS India console, in INR) before approval.

## 1. Requirements taken from the code

| Need | What the code needs today |
|---|---|
| Java 21 Spring Boot | One process (in-memory rate limits, lockouts, settings cache, 12 scheduled jobs without locking) → **one backend instance** |
| PostgreSQL | Flyway V1–V6, 70 tables, row locks; any PostgreSQL ≥ 14 (CI runs 14, dev runs 18) |
| Redis | **Not used.** Needed only when running 2+ backend instances |
| 4 web front ends | Static files (Vite builds) for customer website, operator portal, admin portal (3 entry paths) |
| Android API traffic | JSON; LocalRide driver location every few seconds while online; ride status polling |
| Documents | Local disk folder (`RB_UPLOAD_DIR`), up to 5 MB per file |
| HTTPS, domain | Not in code; must be added at the proxy |
| Monitoring | `/actuator/health`; logs to stdout |

## 2. Options evaluated

### Option A – Lightsail, app server + Lightsail managed PostgreSQL (**recommended**)

```
Internet ─ DNS (Lightsail DNS zone) ─ Static IP ─ Lightsail instance 4 GB (Ubuntu LTS, Mumbai)
                                                   ├─ Nginx: TLS (Let's Encrypt), HTTP/2, static web apps, reverse proxy, limit_req
                                                   ├─ Spring Boot (systemd, 127.0.0.1:8080, -Xmx1536m)
                                                   └─ /var/lib/ridebokking/uploads (documents)
                                       private ─── Lightsail managed PostgreSQL, Standard 2 GB, public mode OFF
                                       nightly ─── Lightsail object storage bucket (private): pg_dump files + documents copy
```

### Option B – Lightsail single 8 GB server (app + PostgreSQL on the same host)

Cheapest per GB of RAM, but the database shares the disk, CPU and failure domain with the application; backups depend on snapshots + our own `pg_dump`.

### Option C – EC2 + RDS (the "suitable AWS alternative")

EC2 `t4g.medium` (4 GB, Graviton) or `t4g.large` (8 GB) + RDS PostgreSQL `db.t4g.micro/small` + EBS + public IPv4 + data transfer billed per GB.
Better long-term scaling (Auto Scaling, Multi-AZ RDS, ALB), more parts to manage, variable bills.

### Option D – Google Cloud Run + Cloud SQL (comparison only)

Fits stateless containers. RideBooking is **not stateless**: LocalRide matching runs every 5 s, seat holds and payments expire on timers; scale-to-zero would stop
those jobs and cold starts of Spring Boot add seconds. It would need `min-instances=1` with always-on CPU (billed 24×7), and Cloud SQL on top.
Documents would need Cloud Storage (code change). See cost comparison.

## 3. 4 GB vs 8 GB

| Profile | 4 GB server | 8 GB server |
|---|---|---|
| App only (Option A) | JVM heap 1.5 GB + metaspace/threads ~0.5 GB, Nginx < 100 MB, OS ~0.5 GB → ~2.6 GB used, ~1.4 GB headroom. **Enough for the pilot.** | Unneeded headroom |
| App + PostgreSQL (Option B) | Tight: PostgreSQL `shared_buffers` 512 MB + work memory; risk of out-of-memory under load | **Comfortable**: JVM 2 GB, PostgreSQL 1–1.5 GB shared_buffers |
| CPU | 2 vCPU (burstable in Lightsail – sustained high CPU uses burst credits) | 2 vCPU (bundle; **to verify**) |

**Expected pilot load (assumption):** ≤ 5,000 registered users, ≤ 300 daily active, ≤ 200 bus bookings/day, ≤ 50 drivers online at peak.
LocalRide location updates: 50 drivers × 1 request / 5 s = 10 requests/s at peak – light for one Spring Boot instance.
Monthly data transfer (assumption): ~2 KB per API call × ~3 M calls ≈ 6 GB + web assets ~10 GB → far below the bundle allowance
(Mumbai bundles include **half** the usual allowance, e.g. ~2 TB for the 4 GB bundle – to verify). Map tiles are served by the map provider, not by us.

## 4. Recommendation

**Option A** for UAT-validated pilot production, with a separate small Lightsail instance for UAT.

Reasons:
1. Fits the code as it is (one instance, local disk documents, no Redis) – no architecture change, no microservices.
2. Managed PostgreSQL gives automatic daily backups and point-in-time restore, a private endpoint, and keeps data safe if the app server fails or is rebuilt.
3. Fixed monthly bundles in Mumbai (low latency to Hyderabad, data in India), predictable bill within ₹12,000 including UAT, SMS and reserve (see cost file).
4. Clear upgrade path: Lightsail → EC2/RDS (export snapshot) when traffic or availability needs grow.

## 5. Production architecture (Option A) in detail

| Concern | Design |
|---|---|
| DNS | Lightsail DNS zone (free up to 3 M queries/month) or the registrar's DNS. Records: `@`/`www` → website, `api`, `operator`, `admin` → static IP |
| HTTPS | Let's Encrypt certificates via `certbot` on the instance, auto-renew timer; HTTP→HTTPS redirect; TLS 1.2+; HSTS after a week of clean operation |
| Reverse proxy | Nginx: per-host `server` blocks; static `dist/` folders with SPA fallback; `/api/` and `/ws/` → `127.0.0.1:8080`; `client_max_body_size 6m`; gzip; security headers (CSP for web apps, `X-Content-Type-Options`, `Referrer-Policy`); `proxy_set_header X-Forwarded-For $remote_addr` (overwrite, not append) |
| Backend | `java -Xmx1536m -jar` as systemd service user `ridebokking`, `Restart=on-failure`, binds to 127.0.0.1 only; firewall (Lightsail) allows 22 (owner IP only), 80, 443 |
| Client IP (gap G4) | Add `server.forward-headers-strategy: native` and trust only the local proxy, so rate limits and audit logs see the real client IP |
| PostgreSQL | Managed, Standard 2 GB, public mode **off**, TLS required, DB roles `rb_prod_owner` (migrations) and `rb_prod_app` |
| Redis | Not deployed. Add only when running 2+ backend instances (then move rate limits, lockouts, settings cache and job locks to Redis/PostgreSQL) |
| Object storage | Lightsail bucket (private, no public access), access key limited to that bucket; nightly encrypted `pg_dump` and documents copy |
| Secrets | `/etc/ridebokking/backend.env` owned by root, mode 600, loaded by systemd `EnvironmentFile`; master copy in the owner's password manager. Later: AWS Systems Manager Parameter Store (SecureString) |
| Logs | Backend stdout → journald (retention 14 days) + logrotate for Nginx; no secrets or OTPs logged in production (SMS sender must not log message text) |
| Monitoring | Lightsail metrics and alarms (CPU, burst capacity, status check failed, DB CPU/free storage) → email to owner; external HTTPS uptime check of `/actuator/health` every 5 min (provider choice = approval item) |
| Backups | §6 of ENVIRONMENT_STRATEGY.md: managed DB backups + PITR, nightly dumps (30 days), daily instance snapshots (7 kept) |
| Restore testing | Monthly restore of the latest dump into a temporary DB; quarterly full rebuild drill of the app server from snapshot |
| Health checks | `/actuator/health` (DB check included by Spring Boot); systemd watchdog via `ExecStartPost` curl; Nginx `proxy_next_upstream off` |
| Rate limiting | Two layers: Nginx `limit_req` (e.g. 10 r/s per IP on `/api/auth/`, 30 r/s general) and the app's own limits (20/min auth, 600/min API per IP, OTP 5/hour per phone, 30 s resend) |
| AuthN/AuthZ | Unchanged: JWT + server-side sessions, roles re-read per request, `@PreAuthorize`, city and operator scope |
| Payment webhooks (gap G2) | New endpoint `POST /api/payments/webhook/{provider}`: verify HMAC signature over the **raw body** with the webhook secret, reject if invalid, look up payment by provider order id, process **idempotently** (event id stored, duplicate events ignored), never trust amounts from the client |
| Idempotency and duplicate booking | Already built: `Idempotency-Key` on payment creation, seat row locks in fixed order, seat hold expiry, one active LocalRide per customer, FriendlyRide seat lock, late-payment auto-refund |

## 6. Single-server failure risks and mitigations

| Risk | Effect | Mitigation |
|---|---|---|
| App instance crash / OS failure | API and websites down | systemd restart; alarm; rebuild from daily snapshot (RTO ~1 h); DB unaffected (managed) |
| Availability Zone outage | Down until AWS recovers | Accepted for pilot; later Multi-AZ RDS + second instance |
| Disk loss | Documents since last copy lost | Daily snapshot + nightly bucket copy (RPO ≤ 24 h); later S3 adapter writes directly to the bucket |
| Burstable CPU exhausted | Slow responses | Alarm on burst capacity; move to the next bundle (resize via snapshot) |
| Bad deploy | Errors | Symlink rollback (§7 of ENVIRONMENT_STRATEGY.md) |
| Certificate expiry | HTTPS errors | certbot timer + alarm 14 days before expiry |

## 7. Scaling strategy (only when measured need appears)

1. Vertical: 4 GB → 8 GB app bundle; DB 2 GB → 4 GB.
2. Move documents to object storage via an S3 adapter (removes local disk state).
3. Add Redis (or PostgreSQL-based) shared state + job locking (ShedLock) → run 2 backend instances behind a load balancer.
4. Move to EC2 Auto Scaling + RDS Multi-AZ when availability targets require it.
No microservices are planned; modules stay in one deployable.

## 8. Cost-saving options

* Start UAT only during test cycles. **Note:** Lightsail bills an instance even when stopped – to save, snapshot and delete it between cycles, recreate from snapshot.
* Use the Lightsail free offers if eligible (new-account free months, 5 GB object storage free for a year – to verify on the pricing page).
* Keep email and push at the free tiers (SES low volume, FCM free).
* Prefer UPI flows (lower gateway fees) and server-side caching of geocoding results.
* Review the bill monthly; AWS Budgets alert at ₹10,000.

## 9. What must be approved before anything is created

AWS account (AWS India billing with GSTIN), domain, Lightsail resources, DNS changes, SMS/DLT, payment gateway, map provider, uptime-check service,
Play Console account. See the ordered list in HYDERABAD_PILOT_LAUNCH_PLAN.md §8.
