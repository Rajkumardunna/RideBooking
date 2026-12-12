---
title: LocalRide Module Guide
subtitle: City setup, service areas, Bike/Auto/Cab fares, service hours and the ride lifecycle
guide: 07
---

# 1. Purpose and who uses it

LocalRide gives bike, auto and cab rides inside one city. It joins three roles:

| Who | Where | What they do |
|---|---|---|
| Super Admin / City Admin | Admin portal `/super-admin` or `/city-admin` | Switch LocalRide on per city, draw service areas, set fares and service hours, approve drivers, monitor and cancel rides |
| Driver | Android app, Driver mode | Go online, accept offers, arrive, start with OTP, complete, collect cash |
| Customer | Android app or website `/ride` | Choose pickup and drop, compare prices, book, track, pay, rate |

Required roles: `SUPER_ADMIN` or `CITY_ADMIN` (own cities) for setup; `DRIVER` for driving; `CUSTOMER` for booking. Guests can see prices.

# 2. Setting up a city (admin)

## Step 1: switch LocalRide on
Admin portal → **Cities** → **Edit** → tick **LocalRide** → reason. In the test data LocalRide is on for Hyderabad and Vijayawada.

![Cities](images/super-cities.jpg)

## Step 2: service areas
**Service Areas** → **Add area**. An area is a circle with a centre and a radius. Pickup **and** drop must be inside an active area of the same city.

![Service areas](images/super-service-areas.jpg)

| Field | Meaning | Example |
|---|---|---|
| City | Only your cities for a City Admin | Hyderabad |
| Name | Shown in the admin list | Hyderabad core |
| Centre latitude / longitude | Middle of the circle | 17.40, 78.47 |
| Radius km | Size of the circle | 25 |
| Active | Off = not used | yes |

## Step 3: fares and service hours
**Pricing** → **LocalRide fares** → **Add / replace fare** (one row per city and vehicle type) or **Edit**.

![LocalRide fares](images/super-pricing.jpg)

| Field | Meaning | Test value BIKE / AUTO / CAB |
|---|---|---|
| Base fare | Charged at the start | 20 / 30 / 50 |
| Per km | Per kilometre | 6 / 12 / 16 |
| Per minute | Per minute of travel | 1 / 1.5 / 2 |
| Minimum fare | The trip part is never below this | 30 / 40 / 100 |
| Booking fee | Added to every ride | 8 / 10 / 20 |
| Peak multiplier, peak hours | Busy times, text like `08:00-11:00,17:00-21:00` | 1.25 |
| Night multiplier, night start, night end | Night hours, may cross midnight | 1.5, 23:00 to 05:00 |
| Waiting per minute, free waiting minutes | After the driver taps Arrived | 1 per minute after 3 minutes |
| Discount % | Promotional discount | 0 |
| Customer cancel fee, free cancel seconds | Fee after the free window | 15 / 25 / 50 after 120 s |
| Driver cancel penalty | Ledger penalty for the driver | 10 / 20 / 40 |
| Service hours (start, end) or all day | Outside these hours the type shows *Not running now* | all day |
| Active | Off hides the vehicle type | yes |

Every save asks for a reason and writes an audit entry. A City Admin can change only their own cities (`PUT /api/admin/localride/fares`).

## Step 4: drivers
Approve drivers and their vehicles of a LocalRide type (BIKE, AUTO, CAB) in **Drivers** and **Vehicles** (guide 02). Drivers need an active subscription
(setting `driver.subscription.required_for_localride`).

# 3. How the fare is calculated

```
trip  = (base + km × per_km + minutes × per_minute) × multiplier
trip  = at least the minimum fare
total = trip + waiting charge + booking fee − discount + unpaid cancellation fees   (rounded to whole rupees)
```

* The multiplier is the peak or night value; if both apply, only the **higher** one is used.
* Estimate distance = straight line × `maps.road_factor` (1.3); time from `maps.avg_city_speed_kmph` (22). The final fare uses the recorded route of the ride.
* The customer sees the full breakdown (base, distance charge, time charge, multiplier, minimum applied, waiting, booking fee, discount, previous dues, total).

**Verified example** (emulator, 12-Dec-2026 at 23:28, Hyderabad, Fateh Sultan Road → Andhra Colony, 5.9 km, 17 min, AUTO):
30 + 71.04 + 25.50 = 126.54 × 1.5 (night) = 189.81 + 10 booking fee = **₹200**. Bike showed ₹117 and Cab ₹288.

![Prices for the three vehicle types](images/app-localride-prices.jpg)

![Fare details and rate card](images/app-localride-fare-details.jpg)

# 4. Ride lifecycle

```
SEARCHING ──driver accepts──> ACCEPTED ──Arrived──> ARRIVED ──Start with OTP──> STARTED ──Complete──> COMPLETED
    │                            │                                                         │
    └─ no driver after 5 tries ─> NO_DRIVER        cancelled by customer / driver / admin ─> CANCELLED
```

1. **Estimate** (`POST /api/localride/estimate`): checks the city has LocalRide on, both points are in a service area, and service hours; returns prices for
   BIKE, AUTO, CAB with pickup ETA and nearby drivers.
2. **Book** (`POST /api/localride/rides`): ride SEARCHING. One active ride per customer.
3. **Matching**: the nearest **eligible** driver within `localride.match_radius_km` (5 km) gets the offer. Eligible = approved, online, not restricted,
   account active, approved active vehicle of that type, location fresher than 120 s, active subscription if required, not on another ride, not holding another offer,
   not offered this ride before, not blocked by the customer.
4. The driver has `localride.offer_timeout_seconds` (30) to accept; reject or timeout → next driver. After `localride.max_match_attempts` (5) → NO_DRIVER.
5. **Arrived** → waiting time starts. **Start** needs the customer's 4-digit OTP (shown only to the customer, only before start).
6. **Complete** → final fare. **Cash**: driver taps *Cash collected* → a CASH payment (purpose LOCAL_RIDE) and ledger entries RIDE_EARNING (+) and CASH_COLLECTED (−).
   **Online**: the customer pays after completion (sandbox in testing).
7. **Ratings** both ways (1 to 5, once, only after completion). **Share link** valid `localride.share_link_hours` (6), no phone numbers.

![Customer LocalRide screen](images/app-localride.jpg)

# 5. Cancellation rules

| Who | When | Result |
|---|---|---|
| Customer | While searching | Free |
| Customer | Within free cancel seconds (120) after a driver accepted | Free |
| Customer | Later, before start | Cancel fee saved as dues, added to the next completed ride and paid to the first driver as CANCELLATION_COMPENSATION |
| Customer | After start | Not allowed |
| Driver | Accepted or arrived | Driver cancel penalty in the ledger; the ride searches again without that driver |
| Admin | Any active ride | No fee; reason required; audited |

# 6. Monitoring (admin)

**Bookings & Rides** → LocalRide tab: ride, city, from → to, fare, payment, status, time. **Open** shows all offers made to drivers and the recorded route.
**Cancel ride** with a reason. **Reports** → LocalRide: rides requested, completed, cancelled, no driver, revenue and cancellation fees per day; **Download CSV**.

![Bookings and rides](images/city-bookings.jpg)

# 7. Data flow

```
Admin portal ─ PUT /api/admin/localride/fares ─> fare_configs (+ audit_logs)
            ─ /api/admin/service-areas ───────> service_areas
App/website ─ POST /api/localride/estimate ───> FareCalculator (fare_configs, service_areas, cities)
            ─ POST /api/localride/rides ──────> local_rides (SEARCHING) ─> MatchingService ─> ride_offers
Driver app  ─ GET  /api/driver/localride/offer, POST accept/reject/arrived/start/complete/cash-collected
            ─ POST /api/driver/location ──────> driver location + ride_location_points (route of a started ride)
Payments    ─ payments (purpose LOCAL_RIDE) ──> driver_ledger ─> settlements
Ratings     ─ ratings; share links ─ trip_shares
```

# 8. Permissions and security

* Fares and areas: Super Admin and City Admin (own cities). Support Admin can view and cancel rides, not change fares (403).
* Customers see only their own rides; drivers only rides offered to or accepted by them.
* The ride OTP is never sent to the driver's app; only the customer sees it.
* All prices come from the backend fare table; the apps never calculate their own price.

# 9. Common errors and troubleshooting

| Code | Meaning | Fix |
|---|---|---|
| `LOCALRIDE_NOT_AVAILABLE` | LocalRide off in the city | Cities → Edit |
| `PICKUP_OUTSIDE_SERVICE_AREA` / `DROP_OUTSIDE_SERVICE_AREA` | Point outside all active circles | Add or widen an area |
| `OUTSIDE_SERVICE_HOURS` | Vehicle type not running now | Check service hours |
| `VEHICLE_TYPE_NOT_AVAILABLE` | No active fare row for that type | Add the fare |
| `TRIP_TOO_SHORT` | Pickup and drop almost the same | Choose a real drop |
| `RIDE_ALREADY_ACTIVE` | The customer has an active ride | Finish or cancel it |
| `NO_DRIVER` | Nobody accepted after 5 drivers or none eligible | Check online, subscribed, approved drivers within 5 km |
| `WRONG_RIDE_OTP` | Start with a wrong OTP | Read the OTP from the customer's screen |
| `USE_CASH_WITH_DRIVER` / `PAYMENT_PROVIDER_NOT_CONFIGURED` | Online payment not possible | Pay cash; connect a gateway for Live |
| *No drivers nearby right now* | Seeded drivers' locations are older than 120 s | Open the driver app so it sends a fresh location |

# 10. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Fare formula, peak/night, minimum, waiting, discount, dues | IMPLEMENTED AND TESTED (`FareCalculatorTest` 8 tests) |
| Service areas, service hours, city switch | IMPLEMENTED AND TESTED |
| Matching with timeout and fallback, NO_DRIVER | IMPLEMENTED AND TESTED (`LocalRideIT`) |
| Full lifecycle with OTP, cash, ledger, ratings, share link, cancellation fees | IMPLEMENTED AND TESTED |
| Address search (RideBokking stops + OpenStreetMap Nominatim), map pins and route line | IMPLEMENTED; Nominatim used in the testing profile only |
| Live tracking | IMPLEMENTED by polling the ride every few seconds (WebSocket push not used for rides) |
| Road distance, real ETA and turn-by-turn route | BLOCKED: needs a routing service (OSRM self-hosted is free; Google is paid). Straight line × 1.3 now |
| Online ride payment with a real gateway | BLOCKED: sandbox only |
| Commission on rides | IMPLEMENTED but set to 0 % (subscription model) |
