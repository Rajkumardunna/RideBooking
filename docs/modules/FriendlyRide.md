# FriendlyRide module (backend)

Intercity carpooling: a driver going from one city to another shares empty seats, and passengers share the cost.

Test run: 11-Dec-2026, `builds/reports/mvn-rides.log` — **FriendlyRideIT 5/5 passed** (all 23 ride tests passed, BUILD SUCCESS).

Code: `backend/src/main/java/com/ridebokking/friendlyride/`. Tables: `fr_trips`, `fr_seat_requests`, `fr_negotiations`.

---

## 1. Free at launch, cost sharing only

- `friendlyride.platform_fee` = 0 and no subscription is needed. Passengers pay the driver directly; the platform takes no money.
- Seat price is capped: **road distance × `friendlyride.max_price_per_km`** (3.0). Hyderabad → Vijayawada ≈ 312 km → max about Rs 936 per seat. This keeps it cost sharing, not a taxi business.

**Status:** COMPLETED (`tripCreationRulesAndSearch`: price 5000 refused with `PRICE_ABOVE_COST_SHARE`; a counter-offer above the cap is refused too).

## 2. Creating a trip (driver)

Only an **approved** driver with an **approved CAR or CAB** that is not FriendlyRide-restricted. Seats 1 to (vehicle seats − 1).
Departure at least 30 minutes and at most 60 days ahead. Both cities active with FriendlyRide on.

**Status:** COMPLETED (same test: unapproved vehicle refused, too many seats refused, valid trip created).

## 3. Search

`GET /api/friendlyride/search?fromCityId&toCityId&date&seats` — open trips on that day (India time) with enough seats, earliest first.
Shows driver first name, rating, vehicle and the price cap; never phone numbers. Your own trips and drivers you blocked are hidden.

**Status:** COMPLETED.

## 4. Seat requests and price negotiation

1. Passenger requests seats at the listed price or offers a price → `PENDING` (driver must answer).
2. Driver: accept, reject, or counter → `COUNTERED` (passenger must answer).
3. Passenger: accept, counter (back to `PENDING`), or cancel.
4. Max `friendlyride.max_counter_rounds` (6). Each offer expires after `friendlyride.offer_expiry_minutes` (30) or at departure, whichever is first → `EXPIRED`.
5. Every step is saved in `fr_negotiations` (OFFER, COUNTER, ACCEPT, REJECT, CANCEL, EXPIRE). Both sides can read the history.

**Status:** COMPLETED (`negotiationOfferCounterAcceptAndHistory`: 300 → 350 → 320 → accepted at 320, history `OFFER, COUNTER, COUNTER, ACCEPT`, stranger gets 404;
`offersExpireAndCannotBeAcceptedAfterwards`).

## 5. Seat locking

Seats are taken only on accept, inside a database row lock on the trip (`SELECT … FOR UPDATE`). The table also has a check
`available_seats between 0 and total_seats`. When seats reach 0 the trip becomes `FULL`. A passenger cancelling an accepted booking gives the seats back.

**Status:** COMPLETED (`seatsNeverGoNegativeUnderConcurrentAccepts`: 8 requests accepted at the same time on a 3-seat trip → exactly 3 accepted, 5 refused, 0 seats left, FULL).

## 6. Trip progress, cancel, ratings, share

- Driver: start (open requests expire), complete, cancel with reason (accepted passengers are told). Admin can cancel any trip with a reason (audited).
- Ratings (`POST /api/rides/ratings`, rideType `FRIENDLY`) only after the trip is completed: passenger → driver, driver → a chosen accepted passenger.
- Trip share link for the driver or an accepted passenger (`POST /api/rides/share`).

**Status:** COMPLETED for start/complete/ratings (`completedTripCanBeRatedByPassenger`) and seat return on passenger cancel. Driver/admin trip cancel and trip share for FriendlyRide IMPLEMENTED (not in automated tests).

## 7. Report / block hooks

`RideSafety` asks every `BlockCheck` bean whether two users blocked each other. Blocked drivers are hidden in search and cannot receive requests.
Reports go through the support module (safety reports).

**Status:** IMPLEMENTED (hook in place; depends on the support module's block list).

---

## APIs

Passenger: `GET /api/friendlyride/search`, `GET /api/friendlyride/trips/{id}`, `POST /api/friendlyride/trips/{id}/requests`, `GET /api/friendlyride/requests`,
`POST /api/friendlyride/requests/{id}/accept|counter|cancel`, `GET /api/friendlyride/requests/{id}/history`.
Driver: `POST|GET /api/driver/friendlyride/trips`, `GET /api/driver/friendlyride/trips/{id}/requests`, `POST /api/driver/friendlyride/requests/{id}/accept|reject|counter`,
`POST /api/driver/friendlyride/trips/{id}/start|complete|cancel`.
Admin: `GET /api/admin/friendlyride/trips`, `GET /api/admin/friendlyride/trips/{id}`, `POST /api/admin/friendlyride/trips/{id}/cancel` (City Admin: trips from or to own cities).

## Admin settings

`friendlyride.platform_fee` 0, `friendlyride.max_price_per_km` 3.0, `friendlyride.offer_expiry_minutes` 30, `friendlyride.max_counter_rounds` 6, `maps.road_factor`.

## Test data

Driver 9000000033 (car TS09TK0033) has 3 open trips: Hyderabad → Vijayawada tomorrow 07:00 (3 seats), Vijayawada → Hyderabad day after 16:00 (3 seats),
Hyderabad → Vijayawada in 3 days 06:00 (2 seats), Rs 450 per seat. Use customers 9000000020/21/22 to request seats.

## Limitations

- No in-app payment between passenger and driver (by design while free).
- Distance between cities is straight line × road factor; a maps provider would make it exact.
- No women-only / preference filters yet.
