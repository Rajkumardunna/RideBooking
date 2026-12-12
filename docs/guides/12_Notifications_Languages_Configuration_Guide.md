---
title: Notifications, Languages and System Configuration Guide
subtitle: Message templates and delivery, English/Telugu/Hindi texts, and every system setting
guide: 12
---

# 1. Purpose and who uses it

| Area | Where | Who changes it | Who can view it |
|---|---|---|---|
| Notifications (templates, delivery log) | Admin portal → **Notifications** | Super Admin | Support Admin |
| Languages and translations | Admin portal → **Languages** | Super Admin; City Admin sets the default language of own cities | – |
| System configuration (61 settings) | Admin portal → **System Configuration** | Super Admin, with a reason | City and Support Admin (view) |
| User's own language, theme, accent | App Profile, website Account | Each user | – |

Login: `http://localhost:5173/super-admin` (role `SUPER_ADMIN`).

# 2. Notifications

![Notifications](images/super-notifications.jpg)

## How a notification is sent

1. A module calls `NotificationService.notify(user, CODE, values)`, for example `BOOKING_CONFIRMED` with `{bookingRef}`, `{seats}`, `{departure}`.
2. For each active template with that code (one per channel), the user's language is used; if missing, **English** is used.
3. Values in `{braces}` are filled in. If there is no template at all, a plain in-app message is saved from the module's own text.
4. Each message is saved in `notifications` with channel, status (SENT or FAILED) and provider.

| Channel | Testing | Production |
|---|---|---|
| IN_APP | Saved, shown under **Alerts** in the app with unread count (`/api/notifications`) | Same |
| SMS, PUSH, EMAIL | Written to the server log, provider `LOG_TEST` (no real message leaves the PC) | A channel without a real provider is recorded as FAILED (no fake success) |

## Template codes (seeded)

| Code | Channels | When |
|---|---|---|
| BOOKING_CONFIRMED | IN_APP, PUSH, SMS | Bus booking paid |
| BOOKING_CANCELLED | IN_APP, PUSH | Customer, operator or admin cancelled |
| BOARDING_REMINDER | IN_APP, PUSH | 60 minutes before departure |
| TRIP_UPDATE | IN_APP, PUSH | Delay, status change, trip cancelled |
| WAITLIST_OFFER | IN_APP, PUSH | A seat became free |
| RESALE_SOLD, RESALE_BOUGHT | IN_APP | Ticket resale |
| PAYMENT_FAILED, REFUND_UPDATE | IN_APP | Payment and refund events |
| RIDE_UPDATE | IN_APP, PUSH | LocalRide status |
| DOCUMENT_UPDATE, SUBSCRIPTION_UPDATE, BONUS_UPDATE, SETTLEMENT_UPDATE | IN_APP | Driver events |
| SUPPORT_UPDATE | IN_APP | Reply or status on a ticket |
| SOS_ALERT | IN_APP, SMS | SOS raised (trusted contacts) |

**Edit a template** (Super Admin): Notifications → **Templates** → **Add** or **Edit**: code, channel, language, title, body with `{values}`, active, reason.
**Delivery log**: user, code, channel, status, provider, time; filters by status and channel.

# 3. Languages

![Languages](images/super-languages.jpg)

* Seeded languages: **English** (default), **Telugu** (తెలుగు), **Hindi** (हिन्दी). Other scheduled Indian languages can be added and switched on after their texts are reviewed.
* **Enable or disable** a language, **Set default** (Super Admin). **City default** language (Super or City Admin for own cities).
* **Translations**: every text has a key (letters, numbers, dot, dash, underscore). Changes are saved as **drafts**; **Publish** makes all drafts of a language visible
  to users at once (reason required, audited). **Export** downloads the texts; **Import** uploads up to 5,000 texts as drafts.
* Apps load texts from `/api/public/i18n/{lang}`; a missing text falls back to English. The Android app also contains its own English, Telugu and Hindi texts,
  so it works offline.
* Users choose the language in the app (Profile → Language) or on the website; it is saved on their account (`users.preferred_language`) and used for notifications.

![App update check and language settings in the profile](images/app-update-check.jpg)

# 4. System configuration

![System configuration](images/super-settings.jpg)

**Change a setting** (Super Admin): **Edit** → new value → reason → **Save**. The value is checked against its type (NUMBER, BOOLEAN, STRING, LIST) and its own rules
(for example the APK link must start with `https://`, accents must be from the approved list). The old and new value and the reason go to the audit log. Changes apply to
the next request; nothing needs a restart.

![Change setting dialog](images/super-settings-change.jpg)

## All settings (live values in the testing database on 12-Dec-2026)

| Category | Key | Value | Type | Meaning |
|---|---|---|---|---|
| APP | `app.apk_sha256` | - | STRING | SHA-256 checksum of the newest APK (64 letters and digits), shown to users so they can check the file |
| APP | `app.apk_url` | - | STRING | Download link of the newest APK. Must start with https:// (http:// is allowed in the testing environment only) |
| APP | `app.default_accent` | TEAL | STRING | Approved accents: TEAL, INDIGO, CORAL, AMBER, EMERALD |
| APP | `app.default_language` | en | STRING | Default language for new users |
| APP | `app.default_theme` | SYSTEM | STRING | LIGHT, DARK or SYSTEM |
| APP | `app.intro.everlasting_love.enabled` | true | BOOLEAN | Show the short EverlastingLove intro once per day |
| APP | `app.latest_build` | 1 | INT | Build number of the newest app (must go up with every release) |
| APP | `app.latest_version` | 0.1.0 | STRING | Newest app version, like 0.2.0. Apps older than this show an update notice |
| APP | `app.min_supported_version` | 0.1.0 | STRING | Older app versions are asked to update |
| APP | `app.release_notes` | - | STRING | What is new in the newest app version (shown in the update notice) |
| BIRTHDAY | `bus.birthday.budget_total` | 0 | DECIMAL | Total budget for birthday discounts (Rs). 0 = no budget |
| BIRTHDAY | `bus.birthday.budget_used` | 0 | DECIMAL | Budget already used (updated by the system) |
| BIRTHDAY | `bus.birthday.enabled` | false | BOOLEAN | Birthday-month discount. OFF at launch: Admin enables when the business is ready |
| BIRTHDAY | `bus.birthday.max_discount` | 300 | DECIMAL | Maximum birthday discount per ticket (Rs) |
| BIRTHDAY | `bus.birthday.percent` | 50 | DECIMAL | Birthday discount % on one ticket |
| BUS | `bus.commission.percent` | 10 | DECIMAL | Platform commission on operator ticket revenue (used in settlements) |
| BUS | `bus.max_seats_per_booking` | 6 | INT | Maximum seats in one booking |
| BUS | `bus.reminder.minutes_before` | 60 | INT | Boarding reminder is sent this many minutes before departure |
| BUS | `bus.seat_lock.minutes` | 10 | INT | How long selected seats are held for one customer before payment |
| BUS_PRICING | `bus.pricing.max_multiplier` | 1.50 | DECIMAL | Dynamic price can never go above base fare x this value |
| BUS_PRICING | `bus.pricing.min_multiplier` | 0.70 | DECIMAL | Dynamic price can never go below base fare x this value |
| BUS_RESALE | `bus.resale.buyer_hold_minutes` | 10 | INT | A listing is held for one buyer this long while they pay |
| BUS_RESALE | `bus.resale.close_minutes_before` | 0 | INT | Resale closes this many minutes before departure (0 = until departure) |
| BUS_RESALE | `bus.resale.enabled` | true | BOOLEAN | Ticket resale marketplace on/off |
| BUS_RESALE | `bus.resale.fee_percent` | 5 | DECIMAL | Platform fee taken from the resale price |
| BUS_RESALE | `bus.resale.max_price_percent` | 100 | DECIMAL | Highest resale price as % of the original fare (never above 100) |
| BUS_RESALE | `bus.resale.min_price_percent` | 50 | DECIMAL | Lowest resale price as % of the original fare |
| BUS_WAITLIST | `bus.waitlist.accept_minutes` | 30 | INT | Time a waitlisted customer gets to pay after a seat is offered |
| BUS_WAITLIST | `bus.waitlist.enabled` | true | BOOLEAN | Waitlist on/off |
| FRIENDLYRIDE | `friendlyride.max_counter_rounds` | 6 | INT | Maximum offers + counter-offers on one seat request |
| FRIENDLYRIDE | `friendlyride.max_price_per_km` | 3.0 | DECIMAL | Cost-sharing cap: seat price cannot be more than distance x this value |
| FRIENDLYRIDE | `friendlyride.offer_expiry_minutes` | 30 | INT | A price offer or counter-offer expires after this many minutes |
| FRIENDLYRIDE | `friendlyride.platform_fee` | 0 | DECIMAL | FriendlyRide is FREE during launch. Must stay 0 until a separate business + legal decision |
| INSURANCE | `bus.insurance.enabled` | false | BOOLEAN | Travel insurance. Stays OFF until an authorised insurance partner is integrated |
| LOCALRIDE | `driver.location_fresh_seconds` | 120 | INT | A driver location older than this is not used for matching |
| LOCALRIDE | `localride.commission_percent` | 0 | DECIMAL | Platform commission on ride fares (0 = subscription model only) |
| LOCALRIDE | `localride.match_radius_km` | 5 | DECIMAL | Only drivers within this distance of the pickup get the request |
| LOCALRIDE | `localride.max_match_attempts` | 5 | INT | After this many drivers, the ride becomes NO_DRIVER |
| LOCALRIDE | `localride.offer_timeout_seconds` | 30 | INT | A driver has this many seconds to accept before the next driver is tried |
| LOYALTY | `bus.loyalty.earn_percent` | 1 | DECIMAL | Points earned = this % of the amount paid (1 point = Rs 1) |
| LOYALTY | `bus.loyalty.expiry_days` | 365 | INT | Earned points expire after this many days |
| LOYALTY | `bus.loyalty.max_redeem_percent` | 20 | DECIMAL | Points can pay at most this % of a booking |
| LOYALTY | `bus.loyalty.referral_points` | 100 | INT | Points to the referrer after the new user's first confirmed booking |
| MAPS | `maps.avg_city_speed_kmph` | 22 | DECIMAL | Average city speed used for ETA estimates |
| MAPS | `maps.road_factor` | 1.3 | DECIMAL | Straight-line distance x this factor = estimated road distance (used until a Maps provider is set) |
| PAYMENT | `payment.methods.enabled` | UPI,DEBIT_CARD,CREDIT_CARD,NET_BANKING,CASH | STRING | Payment methods shown to customers (comma separated) |
| PAYMENT | `payment.timeout.minutes` | 15 | INT | Unpaid online payments fail after this many minutes |
| PAYMENT | `payment.wallet.enabled` | false | BOOLEAN | Wallet stays OFF until it is fully built and approved |
| SAFETY | `localride.share_link_hours` | 6 | INT | Trip share links stop working after this many hours |
| SAFETY | `support.emergency_number` | 112 | STRING | National emergency number shown on the SOS screen |
| SETTLEMENT | `settlement.monthly_day` | 1 | INT | Day of month for monthly settlements (1-28) |
| SETTLEMENT | `settlement.process_hour` | 10 | INT | Hour of day (India time, 0-23) when settlements are created |
| SETTLEMENT | `settlement.weekly_day` | MONDAY | STRING | Day of week for weekly settlements |
| SUBSCRIPTION | `driver.subscription.auto_trial` | true | BOOLEAN | Start the plan free trial automatically when a driver is approved |
| SUBSCRIPTION | `driver.subscription.notify_days_before` | 3 | INT | Send an expiry reminder this many days before the end |
| SUBSCRIPTION | `driver.subscription.required_for_localride` | true | BOOLEAN | LocalRide drivers need an active subscription (trial, paid or free access) to go online |
| SUPPORT | `support.phone` | (empty) | STRING | Customer support phone (empty = not shown) |
| VERIFICATION | `driver.auto_restrict_on_expiry` | true | BOOLEAN | Block new rides when a required document has expired |
| VERIFICATION | `driver.doc_expiry_alert_days` | 30 | INT | Warn drivers this many days before a document expires |
| VERIFICATION | `driver.vehicle.fitness_required_types` | CAB | STRING | Vehicle types that need a FITNESS document |
| VERIFICATION | `driver.vehicle.permit_required_types` | AUTO,CAB | STRING | Vehicle types that need a PERMIT document |

Note: `app.latest_version` is still 0.1.0 in the testing database; set it to the newest APK (0.2.2, build 5) together with `app.apk_url` and `app.apk_sha256` when the APK is published for phones (guide 14).

## Server-file settings (not in the admin portal)

| Setting | Testing | Meaning |
|---|---|---|
| `spring.profiles.active` | testing | `production` turns off test data, sandbox, fixed OTP and log-only senders |
| `rb.jwt.access-minutes`, `refresh-days` | 60, 30 | Token lifetimes |
| `rb.otp.length`, `valid-minutes`, `max-attempts` | 6, 5, 5 | OTP rules |
| `rb.payment.provider` | SANDBOX_SIMULATOR | Payment provider |
| `rb.geocoding.provider` | nominatim | Address search (OpenStreetMap, testing only) |
| `rb.upload.max-bytes` | 5 MB | Largest document upload |
| `RB_TEST_DB_PASSWORD` (Windows user variable) | hidden | Database password; never printed |
| `RB_JWT_SECRET` | required in production | Token signing key; production refuses to start without it |

# 5. Data flow

```
Admin portal ─ PUT /api/admin/settings/{key} ─> system_settings (+ audit_logs) ─> read by every module on each use
             ─ /api/admin/notification-templates ─> notification_templates
             ─ /api/admin/languages, /api/admin/translations ─> languages, translations (draft → publish)
Modules ─ NotificationService ─> notifications (IN_APP shown in Alerts; SMS/PUSH/EMAIL ─> ChannelSender: LOG_TEST in testing)
Apps    ─ /api/public/app-config (theme, accent, language, version, APK link) ; /api/public/i18n/{lang}
```

# 6. Permissions and security

* Only Super Admins change settings, templates, languages and translations (403 for others). City Admins only set their cities' default language.
* Secrets (database password, signing keys, JWT key) are never system settings and never shown in any portal.
* Every change has a reason and is audited.

# 7. Common errors and troubleshooting

| Code | Meaning |
|---|---|
| `INVALID_VALUE`, `VALUE_REQUIRED` | Value missing or does not match the setting's type or rule |
| `INVALID_URL`, `INVALID_CHECKSUM`, `INVALID_VERSION` | APK link not https, checksum not 64 hex characters, version not like 1.2.3 |
| `REASON_REQUIRED` | Reason missing |
| `INVALID_KEY` | Translation key with unsupported characters |
| `EMPTY_IMPORT`, `IMPORT_TOO_BIG` | Import file empty or above 5,000 texts |
| A user sees English instead of Telugu | Text not translated or not published yet |
| No SMS arrives | Expected in testing: SMS is written to the server log (`LOG_TEST`) |

# 8. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Template-based notifications with English fallback, in-app Alerts, delivery log | IMPLEMENTED AND TESTED |
| English, Telugu, Hindi with draft/publish, import/export, city default | IMPLEMENTED AND TESTED (`I18nIT`) |
| System settings with validation and audit | IMPLEMENTED AND TESTED (`AppConfigAndDashboardIT`) |
| Real SMS | BLOCKED: needs an SMS provider and DLT template registration |
| Push notifications | BLOCKED: needs a Firebase project and its key |
| Email | BLOCKED: needs a mail provider |
| More Indian languages | PENDING: need reviewed translations |
