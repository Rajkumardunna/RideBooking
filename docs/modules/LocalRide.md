# LocalRide module (backend)

Bike, auto and cab rides inside one city.

Test run: 11-Dec-2026, `builds/reports/mvn-rides.log` — **LocalRideIT 6/6 and FareCalculatorTest 8/8 passed** (all 23 ride tests passed, BUILD SUCCESS).

Code: `backend/src/main/java/com/ridebokking/localride/` and `.../ride/` (ratings, trip share). Tables: `fare_configs`, `local_rides`, `ride_offers`, `ride_location_points`, `ratings`, `trip_shares`.

---

## 1. Fares (Admin, per city + vehicle type)

**How the fare is calculated (`FareCalculator`):**

```
trip  = (base + km × per_km + minutes × per_minute) × multiplier
trip  = at least the minimum fare
total = trip + waiting charge + booking fee − discount + unpaid cancellation fees   (rounded to whole rupees)
```

- Multiplier: peak (e.g. 1.25 in `08:00-11:00,17:00-21:00`) or night (e.g. 1.5 from 23:00 to 05:00). If both apply, the **higher** one is used, not both.
- Waiting: after `free_waiting_minutes`, `waiting_per_minute` per minute (time between "arrived" and "start").
- Distance for the estimate: straight line × `maps.road_factor`. Time: from `maps.avg_city_speed_kmph`. Final distance: the recorded route of the ride.
- The customer sees the full breakdown (`fare.baseFare`, `distanceCharge`, `timeCharge`, `multiplier`, `minimumApplied`, `waitingCharge`, `bookingFee`, `discount`, `previousDues`, `total`).

Admin API: `GET /api/admin/localride/fares`, `PUT /api/admin/localride/fares` (create or update, reason required, audited, City Admin only for own cities).

**Status:** COMPLETED (FareCalculatorTest: normal, minimum fare, peak, night across midnight, higher multiplier wins, waiting, discount + dues, bad peak text ignored; LocalRideIT admin fare test).

## 2. Service area check

Pickup **and** drop must be inside an active service area of the same city, and the city must have LocalRide switched on.
Errors: `PICKUP_OUTSIDE_SERVICE_AREA`, `DROP_OUTSIDE_SERVICE_AREA`, `LOCALRIDE_NOT_AVAILABLE`.

**Status:** COMPLETED (`estimateRejectsPointsOutsideTheServiceArea`: far pickup, Hyderabad→Vijayawada drop, drop just outside the 25 km circle).

## 3. Booking and automatic driver matching

1. `POST /api/localride/estimate` → prices for BIKE/AUTO/CAB with pickup ETA and number of nearby drivers.
2. `POST /api/localride/rides` → ride `SEARCHING`. One active ride per customer.
3. `MatchingService` offers the ride to the **nearest eligible** driver within `localride.match_radius_km` (5 km).
   Eligible = approved, online, not restricted, account active, approved active vehicle of that type, fresh location,
   active subscription (if required), not on another ride, not holding another offer, not offered this ride before, not blocked by the customer.
4. The driver has `localride.offer_timeout_seconds` (30) to accept. No answer or reject → next nearest driver.
5. After `localride.max_match_attempts` (5) offers, or when no driver is left → `NO_DRIVER` and the customer is told.

**Status:** COMPLETED (`matchingPicksNearestEligibleDriverThenNextOnTimeoutThenNoDriver` — skips offline, unsubscribed, unapproved-vehicle, wrong-type and suspended drivers;
`driverRejectMovesToNextDriverAndMaxAttemptsGivesNoDriver`).

## 4. Ride lifecycle

`ACCEPTED` → driver `arrived` → driver `start` with the customer's 4-digit ride OTP → `STARTED` → driver `complete` → `COMPLETED` with final fare.
The OTP is shown only to the customer, only before the ride starts. Live tracking: the customer polls `GET /api/localride/rides/{id}` (driver position + ETA).

**Payment.**
- CASH: the driver taps "cash collected" → a CASH payment is created and completed in `PaymentService` (purpose `LOCAL_RIDE`) → ledger `RIDE_EARNING` (+fare) and `CASH_COLLECTED` (−fare). Safe to tap twice.
- Online: `POST /api/localride/rides/{id}/pay` after completion (purpose `LOCAL_RIDE`) → ledger `RIDE_EARNING`.

**Status:** COMPLETED for cash (`fullLifecycleWithOtpCashLedgerRatingsAndShare`: wrong OTP refused, route recorded, final fare ≥ minimum, exactly 2 ledger entries).
Online ride payment IMPLEMENTED but BLOCKED by no payment provider being configured (`PAYMENT_PROVIDER_NOT_CONFIGURED`).

## 5. Cancellation rules

| Who | When | Result |
|---|---|---|
| Customer | While searching | Free |
| Customer | Within `free_cancel_seconds` (120) after a driver accepted | Free |
| Customer | Later (before start) | `customer_cancel_fee` saved as dues; added to the customer's next completed ride; paid to that driver as `CANCELLATION_COMPENSATION` |
| Customer | After start | Not allowed |
| Driver | Accepted/arrived | `driver_cancel_penalty` ledger entry; ride searches again without that driver |
| Admin | Any active ride | No fee; reason required and audited |

**Status:** COMPLETED (`cancellationFeeRules`: 0 / 0 / 25 fee, dues shown in estimate, charged once on the next ride, compensation to the first driver, driver penalty −20 and re-match to another driver).

## 6. Ratings and trip share

- `POST /api/rides/ratings` — customer rates driver and driver rates customer, 1–5, **only after completion**, once per ride. The driver's average is updated.
- `POST /api/rides/share` — secret link `/api/public/share/{token}` for a trusted contact, valid `localride.share_link_hours` (6). Shows status, driver first name, vehicle and live location. Never shows phone numbers. Ends when the ride is cancelled.

**Status:** COMPLETED (lifecycle test: rating before completion refused, second rating refused, both directions saved; public link works without login and contains no phone numbers).

## 7. Admin monitoring

`GET /api/admin/localride/rides?status=`, `GET /api/admin/localride/rides/{id}` (ride + all offers + recorded route), `POST /api/admin/localride/rides/{id}/cancel`. City-scoped.

**Status:** COMPLETED for ride detail with route (lifecycle test). List and admin cancel IMPLEMENTED.

---

## All LocalRide APIs

Customer: `POST /api/localride/estimate`, `POST /api/localride/rides`, `GET /api/localride/rides`, `GET /api/localride/rides/{id}`, `POST /api/localride/rides/{id}/cancel`, `POST /api/localride/rides/{id}/pay`.
Driver: `GET /api/driver/localride/offer`, `POST /api/driver/localride/offers/{id}/accept|reject`, `GET /api/driver/localride/current`, `GET /api/driver/localride/rides`,
`POST /api/driver/localride/rides/{id}/arrived|start|complete|cash-collected|cancel`.
Shared: `POST /api/rides/ratings`, `GET /api/rides/ratings/me`, `POST|GET /api/rides/share`, `DELETE /api/rides/share/{id}`, `GET /api/public/share/{token}`.

## Admin settings

`localride.match_radius_km` 5, `localride.offer_timeout_seconds` 30, `localride.max_match_attempts` 5, `localride.commission_percent` 0, `localride.share_link_hours` 6,
plus `maps.avg_city_speed_kmph`, `maps.road_factor`, and every field of each fare row.

## Test fares (Hyderabad and Vijayawada)

| Type | Base | /km | /min | Min | Booking | Cancel fee | Driver penalty |
|---|---|---|---|---|---|---|---|
| BIKE | 20 | 6 | 1 | 30 | 8 | 15 | 10 |
| AUTO | 30 | 12 | 1.5 | 40 | 10 | 25 | 20 |
| CAB | 50 | 16 | 2 | 100 | 20 | 50 | 40 |

Peak 1.25 (08–11, 17–21), night 1.5 (23–05), 3 free waiting minutes.

## Limitations

- Distance and ETA are straight-line estimates (no maps provider connected). Real road distance needs a maps API key — PENDING approval.
- Live tracking is by polling the ride API; WebSocket push for rides is not added in this module.
- Seeded drivers must refresh their location (open the driver app) to be matched in manual tests.
