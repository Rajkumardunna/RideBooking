# Testing Team Handover – RideBooking DEV

Simple English. Branch `dev_141226`. Written 14-Dec-2026.
DEV is a **test environment**: test people, test phones, test money only. Never use a real customer's details.
This handover gives no passwords or codes. Your test lead gives you sign-in details privately.

## 1. Where to test

| What | Address |
|---|---|
| Customer website | _to be filled in by the test lead (https)_ |
| Admin portal | `<admin site>/` – one sign-in for Super, City and Support Admin; the role decides the dashboard and menu (old `/super-admin` etc. links lead there) |
| Bus operator portal | _to be filled in (https)_ |
| Android app | DEV APK – version **0.3.0**, build **6**, package **com.ridebokking.test**. The SHA-256 of the APK file is published with each build. |

Every screen shows a yellow **DEV** badge. If you see TESTING or PRODUCTION on the DEV addresses, stop and report it.
The first request after a quiet period can take up to a minute (free hosting wakes up).

## 2. Getting an account (six roles)

| Role | How the account is made |
|---|---|
| Customer | Register in the app or on the customer website with your test mobile number. |
| Driver | Register as a customer in the app, then "Drive with RideBooking": city, vehicle, documents. A City Admin or Super Admin approves the documents. |
| Bus Operator (owner) | Register a customer account, sign in to the operator portal with it and register the company (choose the base city); Super Admin or the City Admin of that city approves. The owner then adds staff (Manager, Booking staff, Boarding staff) in the operator portal. |
| City Admin, Support Admin | Super Admin creates it (Admin Users → Create admin account). You then use "Forgot password" on the admin portal to set your own password. |
| Super Admin | Given by the project owner only. |

**One-time codes (OTP):** DEV does not send SMS. A Super Admin or Support Admin opens **Verification Codes** (`/verification-codes`) in the admin
portal to read the latest code for your number, or your test lead gives you the DEV test code. The app tells you
"DEV test mode: no SMS is sent". Codes expire after 5 minutes; after 5 wrong tries ask for a new one.

**Lockout:** 5 wrong passwords lock the account for 15 minutes. "Forgot password" unlocks it.

## 3. Payments

- DEV uses the built-in **payment simulator** (you choose success or failure on a test payment screen; no real money moves) until Razorpay test mode is set up. Then only **Razorpay test mode** is used and the screen says "Test payment: no real money moves".
- Use Razorpay's published test cards / test UPI only. Never enter a real card, UPI PIN or bank login.
- If online payment is not configured yet, only Cash (and wallet, where offered) appears. That is expected.
- A payment is "paid" only after the server confirms it; closing the Razorpay window leaves the booking unpaid.

## 4. What to test (check each on phone, tablet and desktop width)

**BookTheBus** – search, seat choice, passenger details, pay, ticket, cancel and refund, boarding scan (boarding staff),
operator trips/prices/bookings/settlements, admin routes and refunds.

**LocalRide** – pick pickup and drop on the map (or a saved place), see prices, book, driver accepts, ride OTP,
start, complete, pay, rate the driver, share the trip link (open it in a private window: no sign-in needed),
report/block the driver. Live status updates by itself.

**FriendlyRide** – driver offers a trip, passenger requests a seat, driver confirms, trip starts and ends, ratings.
A blocked person must never be matched with the one who blocked them.

**Safety** – trusted contacts (max 5), SOS with location (on DEV the contact SMS is only recorded, status "TEST_ONLY"),
admin SOS page shows the new SOS within 15 seconds, acknowledge and resolve.

**Accounts and admin** – each role sees only its own menu; City Admin sees only assigned cities; Support Admin cannot
change settings or other admins; notifications; logged-in devices (log out another device); email verification link.

## 5. Known limits on DEV (do not report these as bugs)

| Limit | Why |
|---|---|
| No real SMS | Indian SMS needs DLT registration. Codes come from the admin Verification Codes page. |
| No push notifications on phones yet | Needs a Firebase project. In-app notifications work. |
| Emails only if the project owner has set up SMTP | Otherwise the verification link is read on the Verification Codes page. |
| Uploaded documents may disappear after a new release | Until durable storage is approved. Upload again. |
| Customer website has no bus resale, waitlist, corporate or insurance pages | Resale is in the Android app. |

## 6. Reporting a bug

Write: the address or app version/build, your role, the phone or browser and screen size, the steps, what you expected,
what happened, the time (IST), and a screenshot. For payments add the booking/ride reference (never card details).
For a security problem (seeing another person's data, a page your role should not open) report it privately to the
test lead, not in a shared group.

## 7. Evidence from development (14-Dec-2026, cloud test machine)

Backend 137/137 tests, admin web 49, operator web 32, customer web 35, Flutter 51 tests, API end-to-end 94/94,
browser smoke test 243 page views over 6 roles × 3 screen sizes with 0 problems. These ran against a local testing
server, **not** the hosted DEV addresses, and no physical Android phone was used. Your testing on DEV and on real
phones is the first check of the hosted system.

## 8. Final completion round (14-Dec-2026)

New to test: the **Journey Begins** start-up animation (logo glow, car, bus, bike and auto driving out on routes to location pins, then the brand text).
Check it on a slow phone and with Android "Remove animations" turned on (it should show the final screen without movement).
Super Admin can change the brand text and the animation in **Settings → BRANDING / SPLASH**; other admins cannot.

Updated evidence (local cloud machine, not hosted DEV, no physical phone): backend 153/153, admin web 49, operator web 32,
customer web 35, Flutter 65, API end-to-end 94/94, browser smoke 243 page views with 0 problems, and a start-up check with the DEV
settings (database migrations, first Super Admin login, TEST OTP register and login).
