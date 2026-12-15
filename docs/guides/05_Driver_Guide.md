---
title: Driver User Guide
subtitle: Registration, document verification, vehicles, subscriptions, ride requests, earnings and trips (Android app)
guide: 05
---

# 1. Purpose and who uses it

Drivers use the RideBooking Android app in **Driver mode** to give LocalRide rides (bike, auto, cab inside a city) and to offer FriendlyRide carpool
seats between cities. Every driver is a normal customer account first; the `DRIVER` role is given only after an admin has checked the documents.

| Item | Value |
|---|---|
| Where | Android app `com.ridebokking.test` (testing build), Driver mode. There is no driver web portal |
| Server address in the app | Profile → Server address: emulator `http://10.0.2.2:8080`, phone `http://<PC Wi-Fi address>:8080` |
| Required role | `DRIVER` (after approval). Registration starts as a `CUSTOMER` |
| Test accounts (testing database only) | bike `9000000030`, auto `9000000031`, cab `9000000032`, carpool car `9000000033`, pending review `9000000034`; password in `README.md`, OTP `123456` |

# 2. Signing in

![App sign-in](images/app-login.jpg)

Drivers and customers use the same sign-in screen: **Password** or **OTP** tab, mobile number, **Forgot password?**, **Create account**,
**Explore as guest**. The backend role decides where you land: approved drivers open the **Driver dashboard**. The OTP boxes open the number
keyboard and accept typing, pasting and Android's SMS code suggestion.

# 3. Registering as a driver

1. Create an account (mobile OTP → name → password with a letter and a number) and sign in.
2. Profile → **Drive with RideBooking** → choose your **city**.
3. **Add vehicle**: type (BIKE, AUTO, CAB, CAR), registration number (cleaned automatically, for example `ts 09 ua 4321` → `TS09UA4321`), model, colour, seats.
4. Upload documents. Each needs a clear photo or PDF (JPG, PNG or PDF, checked by the file's content), a document number and an expiry date
   (not needed for identity proof):

| Document | For | Needed when |
|---|---|---|
| Identity proof (any government ID; Aadhaar is not asked for) | Driver | Always |
| Driving licence | Driver | Always |
| Vehicle RC | Vehicle | Always |
| Insurance | Vehicle | Always |
| Permit | Vehicle | AUTO and CAB (setting `driver.vehicle.permit_required_types`) |
| Fitness certificate | Vehicle | CAB (setting `driver.vehicle.fitness_required_types`) |

5. **Submit for review**. Status becomes PENDING.

![Registration status while documents are checked](images/app-driver-onboarding.jpg)

The status screen shows *x of y documents approved · z waiting for review*. Each document has one state: **Not uploaded**, **Pending review**,
**Approved**, **Rejected** (with the reason), **Resubmission required** (with the reason) or **Expired**. *Still needed* lists only what you must upload
or upload again. Uploading a document of the same type again replaces the old one. Nothing is approved automatically: a City or Super Admin approves each
document, then the driver, then each vehicle (guide 02).

# 4. Driver dashboard

![Driver dashboard](images/app-driver-home.jpg)

* **Go online / Go offline**. Going online checks on the server: driver approved, not restricted, account active, an approved active vehicle of a
  LocalRide type, an active subscription (when `driver.subscription.required_for_localride` is true) and your location. If something is missing the app
  lists it (`GET /api/driver/online/check`).
* Today's earnings, rides today, rating, subscription state.
* Menu: **Earnings**, **Ride history**, **My FriendlyRide trips**, **Vehicles and documents**, **Subscription**, **Bonuses**, **Settlement cycle**,
  **Help and support**, and the red **SOS** button.
* Bottom bar: **Drive**, **Alerts**, **Profile** (Profile has the *Driver mode* switch to go back to customer screens).

# 5. LocalRide ride requests (step by step)

1. Go online near your area. Keep the app open so your location stays fresh (a location older than 120 seconds is not used for matching).
2. A ride offer appears with pickup, drop, distance, vehicle type and fare. You have **30 seconds** (`localride.offer_timeout_seconds`) to **Accept** or
   **Reject**. No answer or reject → the next nearest eligible driver within 5 km gets it.
3. After accepting: drive to the pickup, tap **Arrived**. Waiting time is charged after the free minutes (3 for the test fares).
4. Ask the customer for the **4-digit ride OTP** and tap **Start** with it. A wrong OTP is refused (`WRONG_RIDE_OTP`).
5. At the drop tap **Complete**. The final fare uses the recorded route and time.
6. Cash ride: tap **Cash collected** (safe to tap twice). Online ride: the customer pays in the app.
7. Rate the customer (1 to 5) after completion.

Cancelling after accepting adds a **driver cancel penalty** to your ledger (₹10 bike, ₹20 auto, ₹40 cab in the test fares), and the ride searches again
without you.

# 6. Vehicles and documents, subscription, bonuses

![Vehicles and documents](images/app-driver-documents.jpg)

* **Vehicles and documents**: your documents and vehicles with states; **Add vehicle**; upload again when asked. The first approved vehicle becomes active.
* **Subscription**: LocalRide drivers need an active plan. A free trial starts once when you are approved (test plans: monthly with 15 trial days).
  Paid renewal online only; cash is refused. A reminder comes 3 days before the end; at expiry you are taken offline.

  ![Subscription](images/app-driver-subscription.jpg)

* **Bonuses**: plans with a ride target, amount, minimum rating and dates; progress bar. Approved bonuses are paid with your next settlement.

  ![Bonuses](images/app-driver-bonuses.jpg)

# 7. Earnings, ledger and settlements

![Earnings](images/app-driver-earnings.jpg)

* **Earnings**: Daily, Weekly or Monthly: balance to be settled, completed rides, ride earnings, cash collected, online payments, bonuses,
  subscription paid, refunds and penalties, adjustments; then the ledger entries and settlements.
* Ledger entry types: RIDE_EARNING (+fare), CASH_COLLECTED (−fare, cash is already with you), COMMISSION (only if `localride.commission_percent` > 0;
  default 0), CANCELLATION_COMPENSATION (+, when a customer cancels late), DRIVER_CANCEL_PENALTY (−), SUBSCRIPTION, BONUS, ADJUSTMENT (Super Admin, with reason).
* **Settlement cycle**: Daily, Weekly (Monday) or Monthly (day 1); created at 10:00 India time when your balance is positive. A Super Admin marks it PROCESSING,
  then COMPLETED with the bank reference, or FAILED (the amount goes to the next run). Bank transfers are made by RideBooking staff outside the app.

  ![Settlement cycle](images/app-driver-settlement-cycle.jpg)

# 8. FriendlyRide trips (car or cab drivers)

![My FriendlyRide trips](images/app-driver-friendly-trips.jpg)

1. **My FriendlyRide trips** → **New trip**: from city and pickup point, to city and drop point, departure (30 minutes to 60 days ahead), seats
   (1 to vehicle seats − 1), price per seat, notes.

   ![New FriendlyRide trip](images/app-driver-friendly-new.jpg)

2. The price cannot be more than distance × ₹3.0 per km (`friendlyride.max_price_per_km`; Hyderabad → Vijayawada max about ₹974). Otherwise
   `PRICE_ABOVE_COST_SHARE`.
3. The trip appears in search at once. Requests arrive with the passenger's offered price: **Accept**, **Reject** or **Counter** (up to 6 rounds; each offer
   expires after 30 minutes or at departure).
4. Accepting takes the seats inside a database lock, so a trip can never be overbooked; at 0 seats it becomes FULL.
5. **Start** (open requests expire), **Complete**, or **Cancel** with a reason (accepted passengers are told). Passengers pay you directly; RideBooking takes nothing.

Only approved drivers with an approved CAR or CAB that is not FriendlyRide-restricted can publish (`VEHICLE_NOT_FOR_FRIENDLYRIDE`, `DRIVER_RESTRICTED`).

# 9. Backend and database data flow

```
Driver app --JWT--> /api/driver/** (start, vehicles, documents, submit, online, location, subscription, earnings, bonuses)
                    /api/driver/localride/** (offer, accept, reject, arrived, start, complete, cash-collected, cancel)
                    /api/driver/friendlyride/** (trips, requests, accept, reject, counter, start, complete, cancel)
Tables: driver_profiles, vehicles, verification_documents (files stored under random names in uploads/driver-docs),
        driver_subscriptions, subscription_plans, driver_ledger, driver_bonuses, settlements,
        local_rides, ride_offers, ride_location_points, ratings, fr_trips, fr_seat_requests, fr_negotiations
Admin review: /api/admin/drivers/**, /api/admin/vehicles/** (City Admin limited to the driver's city)
```

# 10. Permissions and security

* `/api/driver/**` checks the signed-in person; a customer who has not started registration gets *Please start driver registration first* (`NOT_A_DRIVER`).
* Driver APIs never accept another driver's id; files are served only to the owner or an admin of that city, with `no-store` headers.
* Drivers cannot approve their own documents, change fares or see customers' phone numbers (trip share links show first name, vehicle and location only).
* Admin suspension or restriction takes effect on the next request; suspension signs you out.

# 11. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| `VEHICLE_NOT_APPROVED` | Going online without an approved vehicle | Wait for vehicle approval |
| `SUBSCRIPTION_REQUIRED` | No active plan | Renew or ask an admin for free days |
| `DRIVER_RESTRICTED`, `DRIVER_SUSPENDED` | Admin blocked LocalRide/FriendlyRide or the account | Contact support |
| `DOC_EXPIRED` / auto restriction | A required document expired | Upload the renewed document |
| `FILE_TYPE_NOT_ALLOWED`, `FILE_TOO_LARGE` | Not JPG/PNG/PDF, or too big | Take a smaller photo |
| `EXPIRY_REQUIRED` | Expiry date missing | Enter the date on the document |
| `GO_OFFLINE_FIRST` | Changing the vehicle while online | Go offline first |
| `WRONG_RIDE_OTP` | OTP does not match | Ask the customer to read it again |
| `OFFER_EXPIRED` | 30 seconds passed | Wait for the next offer |
| No ride offers | Location older than 120 s, outside 5 km, or another driver nearer | Keep the app open; move closer to the centre |
| `PRICE_ABOVE_COST_SHARE` | Seat price above the cap | Lower the price |

# 12. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Registration, documents with states, admin approval, separate vehicle approval | IMPLEMENTED AND TESTED (`DriverIT`, emulator check) |
| Online/offline checks, matching, offer timeout, OTP start, complete, cash, ledger, ratings | IMPLEMENTED AND TESTED (`LocalRideIT`) |
| Subscriptions (trial, admin grant, expiry blocks online) | IMPLEMENTED AND TESTED |
| Settlements | IMPLEMENTED AND TESTED |
| FriendlyRide trips, negotiation, seat locking | IMPLEMENTED AND TESTED (`FriendlyRideIT`) |
| Bonuses, document expiry job | IMPLEMENTED (no automated test) |
| Online subscription renewal | IMPLEMENTED with the sandbox; real payments BLOCKED (needs a gateway) |
| Push notifications for ride offers when the app is closed | BLOCKED: needs Firebase; offers arrive while the app is open |
| Bank payout of settlements | BLOCKED: manual transfer, no payout provider |
| Turn-by-turn navigation and road distance | BLOCKED: needs a routing service; straight-line × 1.3 is used |
| Screenshot of a live ride offer | Not captured for this guide (it needs a real ride request between two devices) |
