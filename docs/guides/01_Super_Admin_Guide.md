---
title: Super Admin User Guide
subtitle: Every menu, configuration, workflow and permission of the Super Admin portal
guide: 01
---

# 1. Purpose and who uses it

The Super Admin runs the whole RideBooking platform: cities and services, bus operators, drivers, fares, payments,
refunds, settlements, languages, notifications, staff accounts, system settings and app releases. A Super Admin can see every city and
every record. Every change asks for a reason and is written to the audit log with the person's name, the time, the old value and the new value.

Who should have this role: the platform owner and one or two trusted deputies. Day-to-day city work belongs to City Admins
(guide 02) and customer help belongs to Support Admins (guide 03).

| Item | Value |
|---|---|
| Portal | The one Main Admin Portal (React web app); the same sign-in for every admin role |
| Login URL on the PC | `http://localhost:5173` (old `/super-admin` links lead here) |
| Login URL from a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:5173` (the start script prints the address) |
| Required role | `SUPER_ADMIN` |
| Test account (testing database only) | mobile `9000000001`, password in `README.md`, testing OTP `123456` |
| Backend APIs used | `/api/admin/**` (any admin), several are limited to `SUPER_ADMIN` with `@PreAuthorize` |

# 2. Signing in

![Super Admin sign-in page](images/admin-login-super-admin.jpg)

1. Open `http://localhost:5173`. The page says **Admin Portal** and **Admin sign in** (the same page for City and Support Admins).
2. Enter the 10-digit mobile number (it must start with 6, 7, 8 or 9) and the password. **Show** reveals the password.
3. Press **Sign in**. The button shows *Signing in…* and cannot be pressed twice.
4. Instead of a password you can choose **Sign in with OTP**: press **Send code**, type the 6-digit code (number keyboard on phones) and press
   **Verify and sign in**. A new code can be asked for after 30 seconds. Only a testing server shows the code on the page.
5. **Forgot password?** sends a code to the registered number and lets you set a new password (8 to 72 characters with at least one letter and one number).

![Sign in with OTP](images/admin-login-otp.jpg)

![Forgot password](images/admin-login-forgot.jpg)

What the portal checks:

* An account without the `SUPER_ADMIN` role is signed out again on this page and told which portal is theirs.
* After 5 wrong passwords in a row, password sign-in for that number pauses for 15 minutes (OTP sign-in and Forgot password still work).
* **Log out** (top right) ends the session on the server at once; the old token stops working immediately.

The page `http://localhost:5173` (all admin roles) accepts any of the three admin roles and shows links to the three portals.

![All admin roles page](images/admin-login-all-roles.jpg)

# 3. Screen layout

![Super Admin dashboard](images/super-dashboard.jpg)

* **Left menu**: 25 sections in five groups (Overview, People, Network, Operations, Money, Platform). A Super Admin sees all of them.
* **Top bar**: menu button (collapses the menu on small screens), *TESTING* badge on a testing server, theme (System, Light, Dark),
  accent colour, your name and role, **Log out**.
* **Pages** use the same parts: a title with a one-line explanation, filters, a table, and buttons that open a dialog. A dialog that changes data
  always has a **Reason** field.

# 4. Every menu and screen

## 4.1 Overview

### Dashboard (`/`)
Live platform numbers from `GET /api/admin/dashboard/summary`: users, suspended users, bus bookings, local rides, FriendlyRide trips,
revenue (successful payments, gross, refunded), refunds pending and completed, open SOS alerts, open tickets, open user reports,
drivers waiting for verification and operators waiting for approval. Numbers come straight from the database; nothing is invented.

### Reports (`/reports`)
![Reports](images/super-reports.jpg)

Business numbers by period (**From**, **To**). Tabs for LocalRide (rides requested, completed, cancelled, no driver, revenue, cancellation fees),
FriendlyRide (trips, seats offered, seats booked, platform fee) and bus analytics (bookings, revenue, occupancy, on-time).
**Download CSV** saves the table for Excel.

## 4.2 People

### Customers (`/customers`)
![Customers](images/super-customers.jpg)

Search by **Name or mobile** and **Status**. The header counts Total, Active, Suspended and Deleted accounts. Each row shows name, mobile,
roles, status and joining date. **Suspend** (reason required) signs the person out everywhere at once and blocks sign-in; **Reactivate** reverses it.
Only Super and Support Admins can suspend. A Super Admin account can be suspended only by another Super Admin.

### Drivers (`/drivers`)
![Drivers](images/super-drivers.jpg)

Tabs **Drivers** and **Documents waiting**. Filter by status (DRAFT, PENDING, MORE_INFO, APPROVED, REJECTED, SUSPENDED). **Open** shows the driver:

![Driver review dialog](images/super-drivers-open.jpg)

* Status, city, online state, settlement cycle, subscription, restrictions, review note.
* **Still needed from driver** and **Waiting for your review** are listed separately.
* Tabs: **Documents** (type, expiry, status, upload time, **Open file**, **Review**), **Vehicles**, **Earnings**.
* Buttons: **Decide driver** (APPROVE, REJECT or MORE_INFO with a note), **Suspend**, **Reinstate**, **Restrictions** (block only LocalRide or only FriendlyRide),
  **Ledger adjustment** (Super Admin only, amount plus reason).

Rules enforced by the backend: a driver can be approved only when the identity proof and driving licence are approved; approval gives the
`DRIVER` role; reject or more-info removes it. Document files are served only through the API to the driver or an admin of that city.

### Vehicles (`/vehicles`)
![Vehicles](images/super-vehicles.jpg)

Every vehicle is approved on its own. RC and insurance are needed for all types; a permit for the types in setting
`driver.vehicle.permit_required_types` (AUTO, CAB) and a fitness certificate for `driver.vehicle.fitness_required_types` (CAB).
**Decide vehicle**: APPROVE, REJECT, MORE_INFO or SUSPEND. A vehicle cannot be approved until its documents are approved.

### Bus Operators (`/operators`)
![Bus operators](images/super-operators.jpg)

Lists operators with contact, GST, status, resale permission, rating and registration date. **Status** changes PENDING to APPROVED, MORE_INFO,
REJECTED or SUSPENDED (reason required). A suspended operator takes no new bookings; confirmed trips are not cancelled silently.
**Staff** shows the operator's staff. The same page has **Corporate accounts** (add company, billing email, discount, add member).

## 4.3 Network

### Cities (`/cities`)
![Cities](images/super-cities.jpg)

**Add city** and **Edit**: **Country**, **State / UT**, **District** and **City name** are picked from lists (India: 36 states/UTs, all districts and
main cities; built into the portal, no internet service or key needed). Picking a city fills latitude and longitude; you can still adjust them.
If a city is not listed, choose *Other (type the name)*. Other countries are typed. Then code (unique, for example HYD), default language,
active, and three switches: **Bus**, **FriendlyRide**, **LocalRide**. District is required for a new Indian city; older cities keep their saved values.
After the district you can also pick the **Mandal / Tehsil** and **Village** (optional; official Local Government Directory lists, downloaded
for that district only). Picking a village fills its mandal and, if empty, the City name and code; villages have no map point, so check latitude
and longitude. Every list is searchable: click it and type a few letters. City pickers elsewhere (Service Areas, drivers, rides, bus operators,
and the operator portal's sign-up and routes) are searchable too.
Turning a service off stops new bookings only; confirmed trips are never cancelled silently.

### Service Areas (`/service-areas`)
![Service areas](images/super-service-areas.jpg)

LocalRide works only when pickup **and** drop are inside an active area of the same city. An area is a circle: **City**, name, centre latitude and longitude,
**radius km**, active. Example from the test data: *Hyderabad core*, centre 17.40, 78.47, radius 25 km; *Vijayawada city*, radius 12 km.

### Routes (`/routes`)
![Routes](images/super-routes.jpg)

Read-only list of bus routes (operator, from → to, distance and time, stops). Routes and stops are created by operators (guide 04).

### Pricing (`/pricing`)
![Pricing](images/super-pricing.jpg)

* **LocalRide fares**: one row per city and vehicle type (BIKE, AUTO, CAB). See section 5 and guide 07.
* **Bus price rules**: platform rules and the limits for operator rules (`bus.pricing.min_multiplier` 0.70, `bus.pricing.max_multiplier` 1.50).
* **Bus cancellation policy**: platform refund tiers (48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%). **Change tiers** needs a reason.
* FriendlyRide seat prices are set by drivers inside the cost-sharing cap (`friendlyride.max_price_per_km`).

## 4.4 Operations

### Bookings & Rides (`/bookings`)
![Bookings and rides](images/super-bookings.jpg)

Tabs for **Bus bookings**, **LocalRide rides** and **FriendlyRide trips**. **Open** shows the details. Admin actions:
**Cancel with override** for a bus booking (refund % chosen by the admin, reason required), **Cancel whole trip** (every passenger refunded 100%),
**Cancel ride** for a LocalRide ride (no fee) and **Cancel trip** for a FriendlyRide trip. All are audited. There is also a **Resale listings** view.

### SOS & Safety (`/sos`)
![SOS and safety](images/super-sos.jpg)

Open SOS alerts first. **Acknowledge** tells the user help has seen it; **Resolve** needs a note. The second table holds user reports
(UNSAFE_DRIVING, RUDE_BEHAVIOUR, HARASSMENT, FRAUD, NO_SHOW, OTHER): **Review** with REVIEWED, ACTION_TAKEN or DISMISSED and a note.

### Support Tickets (`/support`) and Chatbot (`/chatbot`)
Same screens as the Support Admin (guide 03). A Super Admin can also add, edit and delete chatbot answers.

## 4.5 Money

### Payments & Refunds (`/payments`)
![Payments](images/super-payments.jpg)

All payments with status, purpose, method and refunded amount; filters for **Status** and **Purpose**. **Details** shows the payment and its refunds.
A Super Admin can start a refund (amount up to the paid amount, reason required); Support Admins only view. Testing uses the SANDBOX simulator, so no real money moves.

### Settlements (`/settlements`)
![Settlements](images/super-settlements.jpg)

Money owed to drivers and bus operators. **Run settlement now** creates driver settlements for finished periods; **Update** moves a settlement
PENDING → PROCESSING → COMPLETED (bank reference) or FAILED (reason; the entries return to the next run). The bank transfer itself is done outside the app.
Operator settlements: **Create settlement** for a period (sales, commission at `bus.commission.percent`, refunds, net).

### Subscriptions (`/subscriptions`)
![Subscriptions](images/super-subscriptions.jpg)

Driver plans per vehicle type (amount, days, trial days, active). **Grant days** (FREE_ACCESS, CUSTOM or TRIAL) and **Cancel** need a reason.

### Bonuses (`/bonuses`)
![Bonuses](images/super-bonuses.jpg)

Bonus plans (ride target, bonus amount, minimum rating, dates, vehicle type, city). **Count rides now** evaluates; each eligible driver is
**Approved** or **Rejected** by a Super Admin. Approved bonuses are paid with the next settlement.

### Offers (`/offers`) and Insurance (`/insurance`)
![Offers](images/super-offers.jpg)

Promo codes for bus tickets (code, type, PERCENT or FLAT, limits, validity, use count). Seeded test codes: FIRST10, FAMILY, KRISHNA50, CASHBACK5, FESTIVE15.
Insurance lists partners only: a partner cannot be activated until its policy API is integrated (**BLOCKED**, see section 9).

## 4.6 Platform

### Languages (`/languages`)
![Languages](images/super-languages.jpg)

English, Telugu and Hindi are on. Edits are saved as drafts and users see them only after **Publish drafts**. **Make default**, city default language,
**Export JSON** and **Import JSON**. Details in guide 12.

### Notifications (`/notifications`)
![Notifications](images/super-notifications.jpg)

Message templates per code, channel (SMS, PUSH, EMAIL, IN_APP) and language, and a delivery log. In testing every SMS, push and email is written to the
server log only (provider `LOG_TEST`).

### Roles & Permissions (`/roles`)
![Roles and permissions](images/super-roles.jpg)

Lists accounts with roles and City Admin cities. **Edit roles** changes the admin roles of an existing account (reason required).
New admin accounts are made in **Admin User Management** (`/admin-users`), which also edits details and activates,
deactivates, suspends or resets access (see doc 10). **Create admin account** there:

1. Mobile number (10 digits), full name, optional email.
2. Role. For **City Admin** tick at least one city.
3. Reason (kept in the audit log). Press **Create account**.
4. The person receives an SMS (log only in testing) and sets their own password with **Forgot password?** on the admin portal. Nobody else ever knows it.

Driver and Operator roles cannot be given here (`ROLE_NEEDS_APPROVAL_FLOW`); they come only from the driver review and operator approval screens.

### Audit Logs (`/audit`)
![Audit logs](images/super-audit.jpg)

Who changed what and when: time, user, action, record, old → new value, reason and IP address. Filter by **Entity type** and **Entity id**.

### System Configuration (`/settings`)
![System configuration](images/super-settings.jpg)

Business settings that take effect at once without a new app version. **Change** opens a dialog with the description, the old value, the new value and a reason.

![Change a setting](images/super-settings-change.jpg)

# 5. Configuration fields and their meanings

All 61 settings are listed in guide 12. The ones a Super Admin uses most:

| Setting | Default | Meaning |
|---|---|---|
| `bus.seat_lock.minutes` | 10 | How long chosen seats are held before payment |
| `bus.max_seats_per_booking` | 6 | Seats allowed in one booking |
| `bus.commission.percent` | 10 | Platform commission on operator ticket revenue (settlements) |
| `bus.pricing.min_multiplier` / `max_multiplier` | 0.70 / 1.50 | Limits for dynamic bus prices |
| `bus.resale.enabled`, `fee_percent`, `min_price_percent`, `max_price_percent` | true, 5, 50, 100 | Ticket resale marketplace |
| `localride.match_radius_km` | 5 | Only drivers this close get a ride offer |
| `localride.offer_timeout_seconds` | 30 | Seconds a driver has to accept |
| `localride.max_match_attempts` | 5 | Drivers tried before NO_DRIVER |
| `friendlyride.max_price_per_km` | 3.0 | Cost-sharing cap for a seat |
| `friendlyride.platform_fee` | 0 | Must stay 0 (FriendlyRide is free at launch) |
| `driver.subscription.required_for_localride` | true | LocalRide drivers need an active plan to go online |
| `payment.methods.enabled` | UPI, DEBIT_CARD, CREDIT_CARD, NET_BANKING, CASH | Methods shown to customers |
| `payment.wallet.enabled` | false | Wallet stays off until built and approved |
| `support.emergency_number` | 112 | Number on the SOS screen |
| `app.latest_version`, `app.latest_build`, `app.apk_url`, `app.apk_sha256`, `app.release_notes`, `app.min_supported_version` | see guide 14 | App update notice |

LocalRide fare row fields (Pricing → LocalRide fares): base fare, per km, per minute, minimum fare, booking fee, peak multiplier and peak hours
(for example `08:00-11:00,17:00-21:00`), night multiplier with start and end, waiting per minute and free waiting minutes, discount %,
customer cancel fee, free cancel seconds, driver cancel penalty, service hours (start, end or all day), active.

# 6. Complete workflows with examples

**A. Open LocalRide in a new city (Warangal).**
1. Cities → Edit *Warangal* → tick **LocalRide** → reason "Launch LocalRide in Warangal".
2. Service Areas → **Add area**: City Warangal, name *Warangal Central*, centre 17.9689, 79.5941, radius 15 km.
3. Pricing → **Add / replace fare** for BIKE, AUTO and CAB with the rates and service hours.
4. Create a City Admin for Warangal (Admin Users → Create admin account → City Admin → tick Warangal).
5. Approve the first drivers of Warangal (Drivers → Open → review documents → Decide driver → APPROVE; Vehicles → Decide vehicle).
6. Customers in Warangal now see prices on the LocalRide screen. Audit Logs shows every step.

**B. Approve a new bus operator.** Bus Operators → filter PENDING → **Status** → APPROVED with a reason. The owner can now add layouts, buses,
routes and trips in the operator portal (guide 04).

**C. Refund a customer.** Payments & Refunds → find the payment by reference → **Details** → **Refund** → amount (₹) and reason. In testing the sandbox
completes the refund at once; with a real gateway it would follow the gateway's timing.

**D. Release a new APK.** System Configuration → change `app.latest_version` (for example 0.2.2), `app.latest_build` (5), `app.apk_url`,
`app.apk_sha256` and `app.release_notes`. Apps older than the version show *Update available* on next start (guide 14).

# 7. Backend and database data flow

```
Admin portal (browser) --HTTPS + JWT--> /api/admin/** (Spring Boot)
   JwtAuthFilter: loads the user and roles from the database on every call, checks the session is active
   @PreAuthorize: role check per endpoint (for example SUPER_ADMIN only)
   AdminScope: City Admins limited to their cities
   Service layer: validation, business rules, reason required
   AuditService: audit_logs row (actor, action, entity, old value, new value, reason, IP)
   PostgreSQL ridebokking_dev
```

Main tables touched by the Super Admin: `users`, `user_roles`, `admin_city_scopes`, `cities`, `service_areas`, `fare_configs`, `system_settings`,
`bus_operators`, `driver_profiles`, `verification_documents`, `vehicles`, `payments`, `refunds`, `settlements` (drivers), `operator_settlements`,
`subscription_plans`, `bonus_plans`, `bus_offers`, `languages`, `translations`, `notification_templates`, `audit_logs`.
Website and app read the same tables through the public APIs, so a change shows on their next search or start.

# 8. Permissions and security restrictions

* Only `SUPER_ADMIN` can: create staff accounts and change admin roles, change system settings and app releases, add or change offers and insurance partners,
  refund payments, make ledger adjustments, approve bonuses, edit chatbot answers.
* Every write needs a reason (`REASON_REQUIRED` otherwise) and is audited. You cannot suspend or change your own account (`SELF_ACTION`).
* Hiding a menu is never the only protection: the backend refuses a call without the right role with HTTP 403, and a call without a valid token with 401.
* Passwords are stored only as BCrypt hashes. Access tokens are short-lived; refresh tokens are tied to a server-side session that log out and suspension end at once.
* The portal shows no test codes or passwords on a production server.

# 9. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| *This account cannot use the admin portal* | The account has no admin role | Use the website or app, or ask a Super Admin to give the role |
| `LOGIN_LOCKED` | 5 wrong passwords in a row | Wait 15 minutes, use **Sign in with OTP**, or **Forgot password?** |
| `OTP_RESEND_WAIT` | A code was sent less than 30 s ago | Wait for the countdown |
| `PHONE_ALREADY_REGISTERED` (Create admin account) | The number already has an account | Use **Edit roles** on that account |
| `CITY_REQUIRED` | City Admin without a city | Tick at least one city |
| `ROLE_NEEDS_APPROVAL_FLOW` | Tried to give DRIVER or OPERATOR directly | Use driver review or operator approval |
| `REASON_REQUIRED` | Reason left empty | Type why you made the change |
| `DOCUMENTS_NOT_APPROVED` | Driver or vehicle decided before its documents | Review each document first |
| `REFUND_TOO_HIGH` | Refund more than the paid amount | Lower the amount |
| `INSURANCE_NOT_INTEGRATED` | Tried to activate an insurance partner | Not possible until a partner API exists |
| Page shows *No permission* | The role may not use that page | Sign in with the right role |
| Empty tables | Backend not running or wrong address | `START-RIDEBOKKING.ps1 -Status`, then check `http://localhost:8080/actuator/health` |

# 10. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Sign-in (password, OTP, forgot password, lock after wrong passwords), portal per role | IMPLEMENTED AND TESTED (backend `RoleLoginAndAccessIT`, admin web tests) |
| Create staff accounts, edit roles, City Admin city scopes | IMPLEMENTED AND TESTED |
| Cities, service areas, LocalRide fares and service hours, audit | IMPLEMENTED AND TESTED |
| Driver and vehicle review, suspend, restrictions | IMPLEMENTED AND TESTED |
| Operator approval, bus cancellation override, trip cancel | IMPLEMENTED AND TESTED |
| Settlements (driver), subscriptions, payments and refunds (sandbox) | IMPLEMENTED AND TESTED |
| Bonuses evaluation, corporate accounts, offers, reports CSV | IMPLEMENTED (no automated test for every path) |
| Automatic bank payouts for settlements | BLOCKED: needs a payout provider and approval; transfers are manual |
| Real payment gateway | BLOCKED: needs a merchant account and your approval (sandbox only) |
| Real SMS, email and push for notifications and SOS | BLOCKED: needs SMS (DLT), email and Firebase accounts; log only today |
| Travel insurance | BLOCKED: needs an authorised insurance partner |
| SOS and tickets by city for City Admins | PENDING: incidents and tickets have no city yet |
