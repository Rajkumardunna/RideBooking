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
| `RB_PAYMENT_PROVIDER` | `SANDBOX_SIMULATOR` (testing and DEV only) / `RAZORPAY` / `NONE` | `SANDBOX_SIMULATOR` |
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

## 4. Full server variable list (DEV cycles, 14-Dec-2026)

The DEV (Render) values and which are required are in `22_DEV_Runbook_and_Recovery_Guide.md` §2. Never put real values in documents or chat.

| Group | Variables |
|---|---|
| Core | `SPRING_PROFILES_ACTIVE` (testing / dev / production), `RB_ENV`, `RB_PORT`, `RB_DB_URL`, `RB_DB_USER`, `RB_DB_PASSWORD`, `RB_DB_EMBEDDED`, `RB_JWT_SECRET`, `RB_CORS_ALLOWED_ORIGIN_PATTERNS`, `RB_FORWARD_HEADERS_STRATEGY` (native), `RB_PUBLIC_CUSTOMER_WEB_URL` |
| OTP | `RB_OTP_MODE` (TEST / SMS / LOG / DISABLED), `RB_OTP_TEST_STRATEGY` (GENERATED / FIXED), `RB_OTP_TEST_CODE`, `RB_OTP_LENGTH`, `RB_OTP_VALID_MINUTES`, `RB_OTP_MAX_ATTEMPTS`, `RB_OTP_MAX_SENDS_PER_HOUR`, `RB_OTP_RESEND_COOLDOWN_SECONDS`, `RB_DEV_ACCESS_KEY` |
| First Super Admin | `RB_BOOTSTRAP_SUPER_ADMIN_ENABLED`, `_PHONE`, `_NAME`, `_PASSWORD_HASH` (BCrypt hash) |
| Payments | `RB_PAYMENT_PROVIDER`, `RB_RAZORPAY_KEY_ID`, `RB_RAZORPAY_KEY_SECRET`, `RB_RAZORPAY_WEBHOOK_SECRET` |
| Storage | `RB_STORAGE_PROVIDER` (DATABASE default / S3 / LOCAL), `RB_STORAGE_DB_MAX_MB` (DATABASE total limit, default 400), `RB_UPLOAD_DIR`, `RB_STORAGE_S3_ENDPOINT`, `_BUCKET`, `_REGION`, `_ACCESS_KEY`, `_SECRET_KEY` |
| Messages | `RB_SMS_PROVIDER`, `RB_EMAIL_PROVIDER`, `RB_SMTP_HOST`, `_PORT`, `_USERNAME`, `_PASSWORD`, `_FROM`, `RB_PUSH_PROVIDER`, `RB_FCM_SERVICE_ACCOUNT_JSON_BASE64` |
| Maps | `RB_GEOCODER`, `RB_GEOCODER_URL` |
| Chat translation | `RB_TRANSLATE_PROVIDER` (NONE / GOOGLE / AZURE), `RB_TRANSLATE_API_KEY`, `RB_TRANSLATE_AZURE_REGION` (Azure only). Off = quick replies still translated, typed text shown as typed. Admin switch: setting `chat.auto_translate`. |
| App push (build, GitHub repository variables) | `RB_FIREBASE_API_KEY`, `RB_FIREBASE_APP_ID`, `RB_FIREBASE_SENDER_ID`, `RB_FIREBASE_PROJECT_ID` (from the Firebase Android app). Empty = APK without push. |

New business settings: the **BRANDING** and **SPLASH** groups (see `10_Admin_Dashboard_Guide.md` and `24_Splash_and_Branding_Guide.md`).

### Bus convenience fee and GST (Admin > Settings, category BUS_FEES)

Both are **OFF** by default. Only Super Admin can change them (reason required, audit-logged). Changes apply to new bookings at once; booked tickets keep the fee they were sold with.

| Setting | Default | Meaning |
|---|---|---|
| `bus.convenience_fee.enabled` | false | Add a convenience fee to app/website bus bookings |
| `bus.convenience_fee.type` | PER_SEAT | PER_SEAT (Rs per seat), PER_BOOKING (Rs once), PERCENT (% of seat fares) |
| `bus.convenience_fee.value` | 0 | Rs, or % for PERCENT |
| `bus.convenience_fee.min` / `.max` | 0 / 0 | Smallest / largest fee per booking in Rs (0 = none) |
| `bus.convenience_fee.label` / `.note` | Convenience fee / - | Line name and small note shown to customers |
| `bus.convenience_fee.refund_on_customer_cancel` | false | Customer cancels: fee + its GST refunded at the ticket's refund % |
| `bus.convenience_fee.refund_on_admin_cancel` | true | Admin override cancel: fee refunded at the Admin's % |
| `bus.convenience_fee.refund_on_trip_cancel` | true | Operator/Admin cancels the trip: fee refunded in full |
| `bus.fee_gst.enabled` / `.percent` / `.label` | false / 18 / GST | GST on the fee. Ask a CA first. `.label` is used for a SINGLE line. |
| `bus.fee_gst.split` | CGST_SGST | SINGLE, CGST_SGST, IGST or AUTO (see below) |
| `bus.ticket_gst.enabled` / `.percent` / `.label` | false / 5 / ticket fare | GST on the ticket fare. Ask a CA first. |
| `bus.ticket_gst.applies_to` | ALL | ALL, AC or NON_AC buses |
| `bus.ticket_gst.base` | AFTER_DISCOUNT | AFTER_DISCOUNT (fare minus offers and points) or FULL_FARE |
| `bus.ticket_gst.split` | AUTO | AUTO: boarding city in `bus.gst.home_state` = CGST + SGST, other state = IGST |
| `bus.gst.home_state` | - | Home state as spelled in Admin > Cities; not set = AUTO shows CGST + SGST |
| `bus.gst.cgst_label` / `.sgst_label` / `.igst_label` | CGST / SGST / IGST | Names of the GST lines |
| `bus.fee_gst.gstin` | - | GSTIN printed on the ticket PDF when GST is on |

The fee is worked out on the seat fares before discounts. It is paid with the ticket but is RideBooking's money: it is not in `booking_passengers.paid_amount`, so operator settlements (sales − refunds − commission) never include it. Report: Admin > Settlements > "Bus convenience fee & GST" (`GET /api/admin/bus/fee-report?from&to`, Super Admin).

Ticket GST is refunded at the same % as the ticket and is also outside operator settlements. Admin > Bus > Operators > "GST" marks an operator that charges its own GST (e.g. a company): no ticket GST is added on its buses.

### Reward points (category LOYALTY)

`bus.loyalty.earn_percent` (1), `max_redeem_percent` (20), `expiry_days` (30), `referral_points` (100), `reset_after_use` (true: after a paid booking that used points, left-over points are cleared and earning starts again from zero; a full cancellation gives them back), `reset_note` (message before payment). Changing `expiry_days` affects points earned from then on.

### Promote my business page

Words and sample texts: Admin > Website content > Promote my business. Example ad (photo upload, title, one line, also used as the grey sample text): Admin > Ad plans > settings.

### Date of birth and birthday offer (Admin > Settings, category BIRTHDAY)

OFF by default. Bus tickets only.

| Key | Values | Default |
|---|---|---|
| `bus.birthday.enabled` | true / false | false |
| `bus.birthday.percent` | % off | 50 |
| `bus.birthday.max_discount` | Most ₹ off per ticket, 0 = no limit | 300 |
| `bus.birthday.tickets` | Tickets that get the discount, per birthday | 1 |
| `bus.birthday.window` | DAY or MONTH | DAY |
| `bus.birthday.date_used` | BOOKING (book on the birthday) or TRAVEL (travel on the birthday) | BOOKING |
| `bus.birthday.min_days_after_dob` | Days to wait after the date of birth is saved, 0 = no wait | 0 |
| `bus.birthday.budget_total` / `budget_used` | Total ₹ that may be given, 0 = no limit / given so far | 0 |
| `bus.birthday.paid_by` | PLATFORM (added back in the operator settlement) or OPERATOR | PLATFORM |
| `bus.birthday.return_on_customer_cancel`, `return_on_admin_cancel`, `return_on_trip_cancel` | Offer can be used again after a full cancellation | false, true, true |
| `bus.birthday.label`, `fare_note`, `signup_note`, `banner_title`, `banner_text`, `add_dob_title`, `add_dob_text` | Words shown; `{percent} {upto} {tickets} {name}` are filled in | |
| `account.dob.signup` | OPTIONAL, REQUIRED or OFF. REQUIRED stops sign-up from app versions without the date of birth field | OPTIONAL |
| `account.dob.locked`, `account.dob.locked_note` | Customer cannot change a saved date of birth | true |

Before turning it on, set `min_days_after_dob` to 1 or more. With 0, a person can enter today as the birthday and use the offer at once.
Refunds are a % of what was paid for the ticket, after the discount.

### Security settings (Super Admin, categories AUTH and ADS)

| Setting | Default | Meaning |
|---|---|---|
| `otp.show_admin_code_on_screen` | false | Show the code of Super/City/Support Admin accounts on the sign-in screen. Leave off; read codes in Admin > Verification codes |
| `auth.admin_two_step_enabled` | false | Admins need password and a code. Refuses to turn on while codes cannot reach admins |
| `auth.logout_others_on_password_change` | true | A password change signs out the person's other devices |
| `ads.upload_daily_limit` | 20 | Ad files one person can upload in 24 hours (Super Admin has no limit) |
| `ads.unused_upload_days` | 3 | Days before an ad file used by no ad is deleted; 0 = never |

Server variable `RB_ADMIN_TWO_STEP_OFF=true` (restart needed) turns 2-step off when admins are locked out, for example because SMS stopped. Remove it after signing in.

### Launch offer (Super Admin > Launch offer, category LAUNCH)

| Setting | Default | Meaning |
|---|---|---|
| `customer.booking.enabled` | true (DEV: false) | false = only Driver and Bus operator sign-up are shown, new bookings are refused |
| `launch.driver.enabled`, `launch.driver.slots` | true, 999 | Driver offer on, and how many drivers get it |
| `launch.driver.months.bike` / `.auto` / `.cab` | 7 / 5 / 4 | Free months by vehicle type |
| `launch.bus.enabled`, `launch.bus.slots`, `launch.bus.months` | true, 25, 3 | Bus offer |
| `launch.bus.count_by` | OPERATOR | OPERATOR = one spot per bus company, BUS = one spot per bus |
| `bus.subscription.monthly_fee`, `bus.subscription.from` | 599, day of the update | Monthly fee per bus and its first day. 0 = no fee |
| `launch.counts.enabled`, `launch.counts.rejected_enabled` | true, true | Sign-up counts, and the rejected count |
| `localride.first_ride_free.enabled`, `.max_amount` | false, 0 | First LocalRide free, paid by the driver; 0 = whole fare |
| `launch.*` texts, `localride.first_ride_free.*text` | | Words in English, `.te` and `.hi`; `-` = use English |

Driver prices are plans in Admin > Subscriptions.
