# 15 – Configuration Guide

Simple English. Last updated: 11-Dec-2026.

There are **two kinds of settings**.

## 1. Server settings (environment variables)

Set when the backend starts. Changing them needs a backend restart, not an app rebuild.
Full list with comments: `.env.example`.

| Variable | Meaning | Testing value |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `testing` or `production` | `testing` (default) |
| `RB_PORT` | Backend port | 8080 |
| `RB_DB_URL`, `RB_DB_USER`, `RB_DB_PASSWORD` | Production PostgreSQL | not used (embedded) |
| `RB_JWT_SECRET` | Token signing key (≥ 64 chars) | built-in testing key |
| `RB_PAYMENT_PROVIDER` | `SANDBOX_SIMULATOR` / `RAZORPAY` | `SANDBOX_SIMULATOR` |
| `RB_SMS_PROVIDER`, `RB_EMAIL_PROVIDER`, `RB_PUSH_PROVIDER` | `LOG` (testing) or a real provider | `LOG` |
| `RB_UPLOAD_DIR` | Folder for driver documents | `uploads` |

Testing-only option: `--rb.db.embedded-data-dir=D:\DevTools\pgdata\app` (where the embedded database keeps its files).

## 2. Business settings (Admin dashboard, live)

Stored in the `system_settings` table. Super Admin changes them in
**Admin → System Configuration**. A reason is required and the change is audited.
They work at once — **no app rebuild, no restart**.

Core settings (modules add more; the Admin page lists all with descriptions):

| Key | Default | Meaning |
|---|---|---|
| `payment.methods.enabled` | UPI,DEBIT_CARD,CREDIT_CARD,NET_BANKING,CASH | Methods shown |
| `payment.wallet.enabled` | false | Wallet stays off until approved |
| `payment.timeout.minutes` | 15 | Unpaid payments fail after this |
| `maps.road_factor` | 1.3 | Road distance estimate = straight line × this |
| `maps.avg_city_speed_kmph` | 22 | For ETA estimates |
| `app.intro.everlasting_love.enabled` | true | Short EverlastingLove intro once per day |
| `app.default_language` | en | Default language |
| `app.default_theme` / `app.default_accent` | SYSTEM / TEAL | Default look |
| `app.min_supported_version` | 0.1.0 | Older apps asked to update |
| `support.emergency_number` | 112 | Shown on the SOS screen |

Module settings (bus seat lock minutes, resale fee, waitlist deadline, fare rules, subscription
rules, bonus and settlement rules …) are listed in `docs/modules/*.md`.

## 3. Other admin-controlled data (tables, not settings)

Cities and service on/off per city, service areas, operators, routes, prices and pricing rules,
offers, cancellation rules, fare configs, subscription plans, bonus plans, languages and
translations, notification templates, chatbot answers.

Rule: switching a service **off** stops **new** bookings only. Confirmed trips are never cancelled silently.
