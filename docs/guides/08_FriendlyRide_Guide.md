---
title: FriendlyRide Module Guide
subtitle: Publishing rides, seat requests, price negotiation, acceptance, booking and cancellation
guide: 08
---

# 1. Purpose and who uses it

FriendlyRide is intercity carpooling. A verified driver who is travelling from one city to another offers the empty seats of their car;
passengers share the fuel cost. It is **free at launch**: RideBooking takes no fee (`friendlyride.platform_fee` = 0) and passengers pay the driver directly.
The seat price is capped so that it stays cost sharing, not a taxi business.

| Who | Where | Role |
|---|---|---|
| Driver (car or cab) | Android app → Driver mode → My FriendlyRide trips | `DRIVER` with an approved CAR or CAB |
| Passenger | Android app → FriendlyRide, or website `http://localhost:5175/carpool` | `CUSTOMER` (guests can search) |
| Admin | Admin portal → Bookings & Rides → FriendlyRide; Cities (switch) | Super, City (trips from or to own cities), Support |

Test data: driver `9000000033` (car TS09TK0033) has open trips Hyderabad ↔ Vijayawada at ₹450 per seat. Customers `9000000020/21/22` can request seats.

# 2. Rules

| Rule | Value / setting |
|---|---|
| Who can publish | Approved driver, approved CAR or CAB, not FriendlyRide-restricted |
| Seats | 1 to (vehicle seats − 1) |
| Departure | At least 30 minutes and at most 60 days ahead |
| Cities | Both cities active with FriendlyRide on, and different (`SAME_CITY`) |
| Price cap | Road distance × `friendlyride.max_price_per_km` (₹3.0). Hyderabad → Vijayawada: max ₹974 per seat |
| Negotiation rounds | `friendlyride.max_counter_rounds` (6) |
| Offer expiry | `friendlyride.offer_expiry_minutes` (30) or departure, whichever is first |
| Platform fee | `friendlyride.platform_fee` = 0 (must stay 0 until a business and legal decision) |

# 3. Driver: publish a ride

![My FriendlyRide trips](images/app-driver-friendly-trips.jpg)

1. Driver mode → **My FriendlyRide trips** → **New trip**.
2. **From** city and **Pickup point**, **To** city and **Drop point**, **Departure**, **Seats**, **Price per seat**, **Notes** (up to 500 characters).
3. **Publish trip**. The server checks every rule above; a price above the cap is refused with `PRICE_ABOVE_COST_SHARE`.
4. The trip appears at once in search for customers and guests.

![New trip form](images/app-driver-friendly-new.jpg)

# 4. Passenger: search and request

1. Home → **FriendlyRide** → From, To, date, seats → **Search**. Results show open trips that day (India time) with enough seats, earliest first:
   departure, route, driver's first name and rating, vehicle, seats left and price. Your own trips and drivers you blocked are hidden. Phone numbers are never shown.

   ![Search](images/app-friendlyride.jpg)

   ![Results](images/app-friendlyride-results.jpg)

2. Open a trip → pickup, drop, notes and **Maximum allowed per seat** → choose **Seats** and **Your price per seat** → **Request seats**.

   ![Trip details](images/app-friendlyride-trip.jpg)

# 5. Negotiation and acceptance

```
Passenger: request (offer price) ──> PENDING ──driver accepts──> ACCEPTED (seats taken)
                                        │  └─driver rejects──> REJECTED
                                        └─driver counters──> COUNTERED ──passenger accepts──> ACCEPTED
                                                                  ├─passenger counters──> PENDING (next round)
                                                                  └─passenger cancels──> CANCELLED
Any open offer after 30 minutes or at departure ──> EXPIRED
```

Example (tested in `FriendlyRideIT`): passenger offers ₹300 → driver counters ₹350 → passenger counters ₹320 → driver accepts ₹320.
History saved: OFFER, COUNTER, COUNTER, ACCEPT. Both sides can read it (**Negotiation history**). A stranger asking for the history gets 404.

**Seat locking:** seats are taken only when a request is accepted, inside a database row lock on the trip (`SELECT … FOR UPDATE`), and the table has a check that
free seats stay between 0 and the total. When free seats reach 0 the trip becomes FULL. In the test, 8 requests accepted at the same moment on a 3-seat trip gave
exactly 3 accepted and 5 refused.

# 6. Travel day, cancellation and rating

* Driver: **Start trip** (open requests expire), **Complete trip**, or **Cancel trip** with a reason (accepted passengers are told).
* Passenger: cancel an accepted booking → the seats return to the trip.
* Admin: Bookings & Rides → FriendlyRide → **Open** → **Cancel trip** with a reason (audited). City Admins only for trips from or to their cities.
* After completion: passenger rates the driver; driver rates a passenger (`POST /api/rides/ratings`, rideType FRIENDLY).
* **Share trip** link for the driver or an accepted passenger.
* Payment: the passenger pays the agreed amount to the driver directly (cash or their own UPI). No payment passes through RideBooking.

# 7. Data flow

```
Driver app  ─ POST /api/driver/friendlyride/trips ───────────> fr_trips (OPEN)
Passenger   ─ GET  /api/friendlyride/search?fromCityId&toCityId&date&seats
            ─ POST /api/friendlyride/trips/{id}/requests ────> fr_seat_requests (PENDING) + fr_negotiations (OFFER)
Driver      ─ POST /api/driver/friendlyride/requests/{id}/accept|reject|counter ─> fr_negotiations, fr_trips.available_seats
Passenger   ─ POST /api/friendlyride/requests/{id}/accept|counter|cancel
Admin       ─ GET/POST /api/admin/friendlyride/trips/** (cancel with reason → audit_logs)
Safety      ─ user_blocks hides blocked drivers; ratings; trip_shares
```

# 8. Permissions and security

* Only the driver of a trip can answer its requests; only the passenger can accept a counter on their request.
* Search never returns phone numbers; blocked users never see each other.
* Admin cancel needs a reason and is audited; City Admin limited to their cities.

# 9. Common errors and troubleshooting

| Code | Meaning | Fix |
|---|---|---|
| `PRICE_ABOVE_COST_SHARE` | Price or counter above distance × ₹3 | Lower the price |
| `VEHICLE_NOT_FOR_FRIENDLYRIDE` | Bike or auto | Use an approved car or cab |
| `VEHICLE_NOT_APPROVED`, `DRIVER_NOT_APPROVED`, `DRIVER_RESTRICTED` | Driver or vehicle not cleared | Finish verification / contact support |
| `DEPARTURE_TOO_SOON`, `DEPARTURE_TOO_FAR` | Under 30 minutes or over 60 days ahead | Change the time |
| `INVALID_SEATS`, `SEATS_NOT_AVAILABLE` | Too many seats | Ask for fewer seats |
| `OWN_TRIP` | Requesting a seat on your own trip | Not allowed |
| `REQUEST_EXISTS` | You already have an open request on this trip | Wait for the answer |
| `TOO_MANY_ROUNDS` | More than 6 offers | Accept or cancel |
| `OFFER_EXPIRED` | 30 minutes passed | Make a new request |
| `TRIP_NOT_OPEN`, `TRIP_STARTED` | Trip full, started or cancelled | Choose another trip |
| `FRIENDLYRIDE_NOT_AVAILABLE` | Off in one of the cities | Admin → Cities |

# 10. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Publish with rules and price cap, search, request, counter, accept, expiry, history | IMPLEMENTED AND TESTED (`FriendlyRideIT`) |
| Seat locking under concurrent accepts | IMPLEMENTED AND TESTED |
| Start, complete, ratings, passenger cancel returns seats | IMPLEMENTED AND TESTED |
| Driver and admin trip cancel, share link | IMPLEMENTED (no automated test) |
| In-app payment between passenger and driver | Not offered by design while FriendlyRide is free |
| Women-only or preference filters | PENDING |
| Exact road distance for the cap | BLOCKED: needs a routing service; straight line × 1.3 now |
| Monetisation (fees) | BLOCKED by decision: needs a business and legal review |
