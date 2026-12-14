# 05 – Database Documentation

Simple English. Last updated: 12-Dec-2026. Database: PostgreSQL (version 14 in testing, 17 planned for production).

## 1. How the database is created

- Tables are created by **Flyway scripts** in `backend/src/main/resources/db/migration`. They run automatically when the backend starts.
- A script is never changed after it has run. Changes are made with a new script.
- Hibernate checks at start-up that every Java entity matches its table (`ddl-auto=validate`). If they do not match, the backend does not start.
- **Test data** is created only in the testing environment: `db/testdata/V9001__testdata_cities.sql` plus three Java seeders
  (`CoreTestDataSeeder`, `BusTestDataSeeder`, `RideTestDataSeeder`). Production never runs them.
- Copies of the scripts for reading: `database/migrations/` (the backend uses the ones in `backend/`).

| Script | What it creates |
|---|---|
| `V1__core.sql` | Users, roles, OTP, sessions, audit log, settings, cities, service areas, City Admin scope, payments, refunds, languages, translations, notification templates, notifications |
| `V1_1__core_defaults.sql` | Default settings, 3 enabled + 19 ready languages, notification templates (en/te/hi) |
| `V2__bus.sql`, `V2_1__bus_defaults.sql` | All BookTheBus tables and bus settings |
| `V3__driver_rides.sql` | Driver, vehicle, documents, subscriptions, earnings, bonuses, settlements, FriendlyRide, LocalRide, ratings, trip sharing (19 tables, 20 settings) |
| `V4__support_i18n.sql`, `V4_1__chatbot_translations_seed.sql` | Support tickets, SOS, trusted contacts, block/report, chatbot answers and translations |

Rules used everywhere: money = `numeric(12,2)` in rupees; time = `timestamptz` (stored in UTC, shown in India time);
status columns are text (for example `CONFIRMED`); many tables have a `version` column so two changes at the same time cannot overwrite each other.

## 2. Tables

### Core (V1)
| Table | Purpose |
|---|---|
| `users` | Every person: phone (unique), name, gender, password hash, status ACTIVE/SUSPENDED/DELETED, language, theme, referral code, `test_account` flag |
| `user_roles` | Roles of a user (CUSTOMER, DRIVER, OPERATOR, SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN) |
| `otp_codes` | OTP hashes with expiry and wrong-try count |
| `user_sessions` | Each login/device: refresh-token hash, device, IP, last use, revoked time |
| `audit_logs` | Who changed what: actor, action, old value, new value, reason, IP, time |
| `system_settings` | Admin-controlled business settings (key, value, type, category) |
| `cities` | Cities, default language, which services are on |
| `service_areas` | LocalRide areas (centre + radius in km) |
| `admin_city_scopes` | Which cities a City Admin may manage |
| `payments` | Every payment: amount, method, provider, status, idempotency key (unique), refunded amount |
| `refunds` | Every refund with reason and status |
| `languages`, `translations` | Languages and translated texts (draft/published) |
| `notification_templates`, `notifications` | Message templates per language/channel, and every message sent with its delivery status |

### BookTheBus (V2)
| Table | Purpose |
|---|---|
| `bus_operators`, `operator_staff` | Operators (verification status, transfer support) and their staff with roles |
| `seat_layouts`, `layout_seats` | Seat plans: deck, row, column, seat type, window/aisle, ladies seat |
| `buses` | Buses with AC/non-AC, layout, amenities, GPS |
| `bus_routes`, `route_stops` | Routes and boarding/dropping points |
| `bus_trips` | Scheduled journeys: time, base fare, status, delay, last GPS position |
| `trip_seats` | One row per seat per trip: AVAILABLE/LOCKED/BOOKED, lock owner and expiry, frozen price. **Seat safety lives here** (row locks). |
| `pricing_rules` | Dynamic pricing rules within Admin limits |
| `bus_offers`, `offer_usages` | Offers/promo codes and how often each was used |
| `cancellation_rules` | Refund percentage by hours before departure |
| `corporate_accounts`, `corporate_members` | Company accounts |
| `bus_bookings`, `booking_passengers` | Booking (amounts, status) and one row per passenger (ticket number, QR token, boarding) |
| `boarding_scans` | Every QR scan (stops double boarding) |
| `saved_passengers`, `bus_search_history` | Customer conveniences |
| `resale_listings` | Ticket resale with lock/sold status |
| `waitlist_entries` | Waitlist with offer deadline |
| `loyalty_accounts`, `loyalty_transactions` | Reward points |
| `insurance_partners` | Partner list only (insurance is BLOCKED) |
| `bus_ratings`, `operator_settlements` | Ratings and operator payouts |

### Driver, FriendlyRide, LocalRide (V3)
| Table | Purpose |
|---|---|
| `driver_profiles` | Driver status, online flag, location, settlement cycle |
| `vehicles` | Vehicles with their own approval status |
| `verification_documents` | Uploaded documents, review status, expiry |
| `subscription_plans`, `driver_subscriptions` | Plans and each driver's subscription period |
| `driver_ledger` | Every earning, cash, fee, bonus, adjustment entry |
| `bonus_plans`, `driver_bonuses` | Monthly bonus plans and progress |
| `settlements` | Payouts to drivers with status |
| `fr_trips`, `fr_seat_requests`, `fr_negotiations` | FriendlyRide trips, seat requests and price talks |
| `fare_configs` | LocalRide fare rules per city and vehicle type |
| `local_rides`, `ride_offers`, `ride_location_points` | Rides, offers to drivers (with timeout), recorded route |
| `ratings` | Ratings for LOCAL and FRIENDLY rides (both directions) |
| `trip_shares` | Expiring share links for trusted contacts |

### Support and languages (V4)
| Table | Purpose |
|---|---|
| `support_tickets`, `ticket_messages` | Help tickets and their messages |
| `trusted_contacts` | Up to 5 contacts per user |
| `sos_incidents`, `sos_contact_alerts` | SOS events and the alerts sent to contacts |
| `user_blocks`, `user_reports` | Block and report |
| `chatbot_intents` | Chatbot keywords and answers per role and language |

Total: **69 tables** (core 15, bus 27, driver/rides 19, support 8).

## 3. Backups

See `14_Deployment_Guide.md` section D.

## 4. Migrations added in the DEV cycles (14-Dec-2026)

| Version | File | What it does | Rollback |
|---|---|---|---|
| V7 | `V7__auth_hardening.sql` | login lock-out columns and `email_verified` on `users`, table `email_verification_tokens`, AUTH OTP settings rows | additive; drop the added columns and table, delete the `otp.*` settings rows, then delete the V7 row from `flyway_schema_history` |
| V8 | `V8__payment_webhooks.sql` | table `payment_webhook_events` (processed Razorpay events, unique per event id) and lookup indexes on payments and refunds | additive; drop the table and two indexes, delete the V8 row |
| V9 | `V9__branding_splash_settings.sql` | adds BRANDING and SPLASH rows to `system_settings` (`ON CONFLICT DO NOTHING`) | `DELETE FROM system_settings WHERE category IN ('BRANDING','SPLASH')`, delete the V9 row |
| V9100 | `db/dev/V9100__dev_hyderabad_seed.sql` | DEV-only Hyderabad seed (applied only with the `dev` profile) | DEV only |

The DEV seed was renumbered from V7 to V9100 so it can never collide with core migrations again.
Always take a backup (`scripts/db/dev-db-backup.sh`) before a migration on DEV. Checked on 14-Dec-2026 against a fresh
PostgreSQL with the `dev` profile: V1 to V9 and V9100 all applied successfully.
