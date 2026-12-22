# 10 – Admin Dashboard Guide

Simple English. For Super Admin, City Admin and Support Admin.

## 1. Open the dashboard

1. Start the backend (see `README.md`).
2. In a command window: `cd admin-web`, then `npm install` (first time only), then `npm run dev`.
3. Open **http://localhost:5173** in Chrome or Edge.
4. Sign in with your mobile number and password.

The yellow **TESTING** badge means: test data, sandbox payments (no real money), and
SMS/push/email are only written to the server log.

Test accounts (testing only, password `Test@12345`):
Super Admin `9000000001`, City Admin (Hyderabad) `9000000002`, Support Admin `9000000003`.

## 2. Who sees what

The menu shows only the pages your role may use. The server checks again, so hiding is
not the only protection.

| Area | Super Admin | City Admin | Support Admin |
|---|---|---|---|
| Dashboard, Reports | Yes | Yes (own cities) | Dashboard only |
| Customers, Drivers, Vehicles | Yes | Yes (own cities) | Yes (Support: suspend / restrict only) |
| Bus Operators | Yes | – | Yes (view) |
| Cities, Service Areas, Pricing | Yes | Yes (own cities) | – |
| Routes | Yes | Yes | Yes |
| Bookings & Rides | Yes | Yes (own cities) | Yes |
| SOS & Safety, Support Tickets, Chatbot | Yes | – | Yes (chatbot view only) |
| Payments & Refunds | Yes (refund) | – | Yes (view) |
| Settlements | Yes (run / update) | View (own cities) | – |
| Offers, Insurance | Yes | – | – |
| Languages | Yes | City default language only | – |
| Subscriptions, Bonuses | Yes | View; bonus plans for own cities | – |
| Notifications, Audit Logs | Yes | – | Yes |
| Roles & Permissions | Yes | – | – |
| System Configuration | Yes (change) | View | View |

## 3. The reason box

Every sensitive change (suspend a user, change a setting, refund, change roles, edit a city)
asks for a **reason**. The reason, your name, the old value, the new value and the time are
saved in **Audit Logs**. You cannot save without a reason.

## 4. Pages

### Dashboard
Numbers for users, bookings, rides, revenue, refunds, open SOS and open tickets, and a chart
of today's payments.

### Customers
Search by name or mobile, filter by status. **Suspend** logs the person out on all devices at
once. Their confirmed bookings are not cancelled. **Reactivate** lets them log in again.
Accounts marked *test account* exist only in the testing database.

### Admin User Management (`/admin-users`, Super Admin only)
One Main Admin Portal for every admin role: Super Admin, City Admin and Support Admin all sign in at the same address
(the admin site's `/`). The role decides the dashboard and the menu. The old addresses `/super-admin`, `/city-admin` and
`/support-admin` only lead to that same sign-in page.

This page lists admin accounts only (Super, City, Support Admin) with role, cities, status and created date. Filters:
name or mobile, role, status. Actions (each needs a reason and is written to the audit log):

| Action | What happens | Audit action |
|---|---|---|
| **Create admin account** | Mobile, full name, optional email, role (City Admin needs at least one city). No password is typed or shown: the person sets their own with **Forgot password?** (OTP to their own mobile) on the admin portal | `STAFF_ACCOUNT_CREATED` |
| **Edit details** | Full name and email. The mobile number is the sign-in identity and is read-only | `STAFF_DETAILS_CHANGED` |
| **Roles & cities** | Same role editor as Roles & Permissions (one role system); City Admin cities | `USER_ROLES_CHANGED` |
| **Deactivate** | Account switched off (for example, the person left); signed out everywhere; cannot sign in | `STAFF_DEACTIVATED` |
| **Suspend** | Blocked while something is checked; signed out everywhere; cannot sign in | `USER_SUSPENDED` |
| **Activate** | Back to active; signs in with the existing password | `USER_REACTIVATED` |
| **Reset access** | Current password stops working and every session ends; the person sets a new password with Forgot password (OTP). Nothing is shown to the Super Admin | `STAFF_ACCESS_RESET` |
| **Change mobile** | Changes the sign-in mobile number (also on Customers/Drivers lists, Super Admin only). A code goes to the NEW number and must be entered; the number must not belong to another account; reason required. Old number stops working, every session ends, old number gets an SMS notice; password stays. Changing your own number also needs your current password, then you sign in again | `USER_PHONE_CHANGED` |

You cannot deactivate, suspend or reset your own account. Server rules (not only hidden menus): every endpoint above is
`SUPER_ADMIN` only (`/api/admin/users/admins`, `/staff`, `/{id}/details`, `/{id}/roles`, `/{id}/deactivate`,
`/{id}/reset-access`; suspend and activate of an admin account are refused for anyone but a Super Admin). Customer
registration always creates a CUSTOMER account only. Tests: `AdminUserManagementIT`, `RoleLoginAndAccessIT`,
`admin-web/src/test/adminusers.test.tsx`.

### Roles & Permissions (Super Admin)
Click **Edit roles** to give or remove Super Admin, City Admin or Support Admin on any existing account.
New admin accounts are created in **Admin User Management**.
A City Admin must have at least one city. Driver and Operator roles cannot be given here:
they come from the driver approval and operator approval screens.

### Cities
Add a city (Super Admin) or edit it. Switches: city active, BookTheBus on, FriendlyRide on,
LocalRide on, default language. **Turning a service off stops new bookings only.**
Confirmed trips are not cancelled.

### Service Areas
LocalRide works only when both pickup and drop are inside an active area. An area is a
circle: a centre point and a radius in kilometres.

### Payments & Refunds
Three tabs: *Payments*, *Refunds*, *Daily reconciliation*. Filter by status and purpose. **Details** shows the provider references and refunds.
Super Admin can **Refund** part or all of a payment. The form does not allow more than the
amount left to refund. *Daily reconciliation* shows totals for a day (India time) and payments
that have been waiting for more than 30 minutes (check these with the payment provider).

### Refunds tab
All refunds. Online refunds complete through the provider. Cash refunds stay *PENDING*; after
the money is really paid back, Super Admin clicks **Mark paid**.

### Notifications
*Templates*: the message text per code, channel (in-app, push, SMS, email) and language.
Placeholders like `{bookingRef}` are filled automatically. *Delivery log*: every message and
its status. In testing, the provider shows **LOG_TEST (not really sent)**.

### Audit Logs
Filter by record type (USER, SETTING, PAYMENT, CITY …) and id.

### System Configuration
All business settings (payment timeout, enabled payment methods, intro screen, map factors,
and settings added by each module). Only Super Admin can change them. The value is checked
by type (number, true/false) before saving.

### Theme
Top bar: choose System / Light / Dark and an accent colour (Teal, Indigo, Coral, Amber, Emerald).
The choice is saved in this browser.

## 5. "Not available yet"

If a page or panel says **"Not available yet"**, the server does not offer that feature yet.
The dashboard never pretends: it shows that message instead of empty or invented data.

## 6. Module sections

### Drivers
*Drivers* tab: filter by status (DRAFT, PENDING, MORE_INFO, APPROVED, REJECTED, SUSPENDED); **Open** a
driver to see name, phone, city, subscription and missing documents.
1. Review each document (**Open file** shows it; only JPG/PNG/PDF are stored): APPROVE, REJECT or
   MORE_INFO. Reject and More info need a reason the driver sees.
2. **Decide driver**: APPROVE works only when identity + driving licence are approved; it gives the
   DRIVER role. Reject / more info removes it.
3. **Suspend / Reinstate**, **Restrictions** (block only LocalRide or only FriendlyRide), and
   **Ledger adjustment** (Super Admin, plus or minus ₹) – all need a reason.
4. *Earnings* tab: totals and ledger for a day, week or month.
*Documents waiting* tab: every submitted document, oldest first. Test: driver 9000000034 is PENDING.

### Vehicles
Each vehicle is approved on its own (APPROVE / REJECT / MORE_INFO / SUSPEND) after its RC and
insurance (and permit / fitness where needed) are approved. A driver cannot go online until the
active vehicle is approved.

### Subscriptions
Plans per vehicle type (price, days, trial days) – Super Admin adds/edits with a reason.
**Grant days** gives FREE_ACCESS / CUSTOM / TRIAL days to a driver; **Cancel** ends a subscription.
Paid renewal works only with a payment provider (sandbox in testing).

### Bonuses
Bonus plans: ride target, amount, minimum rating, dates, vehicle type, city. **Drivers → Count rides
now** evaluates the plan; Super Admin approves or rejects each ELIGIBLE driver. Approved bonuses are
paid with the next driver settlement.

### Settlements
*Driver settlements*: **Run settlement now** (DAILY / WEEKLY / MONTHLY); move each PENDING →
PROCESSING → COMPLETED (bank reference) or FAILED (reason; entries go to the next run).
*Bus operator settlements*: create one for an operator and a finished period, then update status.
The bank transfer is manual – automatic payout is **BLOCKED** (no payout provider).

### Pricing
*LocalRide fares* per city and vehicle: base, per km, per minute, minimum, booking fee, peak hours and
multiplier, night window and multiplier, waiting charge, discount, cancellation fee and free window,
driver penalty. *Bus price rules*: platform rules (Super Admin) and all operators' rules.
*Bus cancellation tiers*: platform refund tiers (used when an operator has none).

### Bookings & Rides
*Bus bookings*: filter by status, operator, reference. **Cancel with override** (Super / Support Admin)
refunds any 0–100% for chosen passengers, with a reason. **Cancel whole trip** (Super / City Admin)
refunds every passenger 100%. *LocalRide rides*: status, fare, payment, offers sent to drivers, route
points; **Cancel ride**. *FriendlyRide trips*: seats, seat requests and price negotiation; **Cancel
trip**. *Ticket resale*: listings for a trip id.

### Bus Operators
Approve / reject new operators; suspend or re-approve (reason required). **Staff** lists the operator's
staff. *Corporate accounts* tab: companies with discount %, billing email, members.

### Offers
Promo codes: type, PERCENT or FLAT discount, maximum discount, minimum amount and passengers,
operator, dates, total and per-customer limits, cashback (points). Test codes: FIRST10, FAMILY,
KRISHNA50, CASHBACK5, FESTIVE15.

### Banner Ads: turn all ads off or on (Super Admin only)
The **All ads** box at the top of Banner Ads hides every ad at once (top banner and Offers row, app and
website) and brings them back. It asks for a reason and is saved in the audit log. The banners are not
changed: after turning on, only those that are Active and inside their dates show. Paid ads are hidden too
and their end dates do not move. New ad sales have their own switch ("Promote my business" in Ad plans).
Setting: `ads.banners_enabled` (default true, migration V33).

### Insurance – BLOCKED
The page shows a red **BLOCKED – insurance is not sold** banner. There is no authorised insurance
partner and no policy API. Partners can be listed but cannot be activated.

### SOS & Safety
*SOS alerts*: open alerts first, last location (map link), trusted contacts alerted.
**Acknowledge**, then **Resolve** with what was done. In testing, contact SMS is **not really sent**
(LOG_TEST). *User reports*: review as REVIEWED, ACTION_TAKEN or DISMISSED with a note.

### Support Tickets
Filter by status, category, "mine". Open a ticket to read the thread, **Send reply**, **Assign to me**,
change status (OPEN, IN_PROGRESS, RESOLVED, CLOSED) and priority (LOW … URGENT).

### Chatbot
Answers per role, topic and language with keywords. **Test the chatbot** asks a question as any role.
Super Admin adds / edits / deletes answers (reason required).

### Languages
*Languages*: enable / order / make default (Super Admin). *Translations*: search texts, **Add / edit
text** (saved as draft), **Publish drafts** (reason), **Export JSON**, **Import JSON** (drafts).
*City default language*: City Admin changes it for their own cities.

### Reports
*Bus operators*: bookings, revenue, cancellations, occupancy, on-time % per operator for any dates.
*Platform summary*: the dashboard numbers.

### Routes
Bus routes are created by operators. Admin sees the public popular routes; a full admin list of all
routes is **not available yet** (needs a server endpoint).

### Branding and splash (Super Admin only – Settings)

Settings in the **BRANDING** and **SPLASH** groups control the text and animation the apps show at start-up.
Each change needs a reason and is written to the audit log. City Admin and Support Admin cannot change them.

| Setting | Meaning | Default |
|---|---|---|
| `branding.app_name` | App name on the splash | RideBooking |
| `branding.tagline` (+ `.te`, `.hi`) | Line under the services | `-` = built-in "Every journey has a purpose." |
| `branding.devotional` (+ `.te`, `.hi`) | Devotional line | `-` = built-in "May God's blessings travel with you." |
| `branding.devotional.enabled` | Show the devotional line at all | true |
| `branding.journey_tagline` (+ `.te`, `.hi`) | Closing line | `-` = built-in "YOUR JOURNEY. YOUR DESTINATION." |
| `splash.animation.enabled` | Animation on/off | true |
| `splash.animation.duration_ms` | 1500–6000 | 2600 |
| `splash.animation.vehicles` | Any of CAR, BUS, BIKE, AUTO, in order | CAR,BUS,BIKE,AUTO |
| `splash.animation.route_style` | DASHED, SOLID or GLOW | DASHED |
| `splash.animation.reduced_motion` | STATIC or FADE | STATIC |
| `splash.animation.low_end_fallback` | SIMPLE or STATIC | SIMPLE |

`-` means "use the built-in translated text". Text is limited to 120 characters and may not contain `<` or `>`.
Phones pick up a change the next time they load the app settings.

### Date of birth and birthday offer

- **Turn on, change %, limits and words:** Settings, category BIRTHDAY (Super Admin). List of settings: `15_Configuration_Guide.md`.
- **Correct a customer's date of birth:** Users > "Date of birth" (Super Admin, Support Admin). A reason is needed and the change is in the audit log.
- **What RideBooking owes operators for birthday discounts:** Settlements, column "Birthday offers".

### Menu change (DEV cycles)

**Routes** is shown only to Super Admin and City Admin (the API allows only those roles). **Verification Codes** (`/verification-codes`) shows OTP codes only on DEV/testing servers in TEST OTP mode.
