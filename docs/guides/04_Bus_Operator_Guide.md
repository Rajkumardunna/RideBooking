---
title: Bus Operator User Guide
subtitle: Registration, buses, seat layouts, routes, trips, fares, bookings and boarding
guide: 04
---

# 1. Purpose and who uses it

The operator portal is where a bus company (a "travels") runs its BookTheBus business: seat layouts, buses, routes and stops, trips and schedules,
prices and cancellation rules, bookings, passenger lists, boarding scan, settlements, analytics and staff. An operator sees **only its own** buses,
routes, trips, fares and bookings; the operator id always comes from the signed-in person's staff record, never from the request.

| Item | Value |
|---|---|
| Login URL on the PC | `http://localhost:5174` |
| From a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:5174` |
| Required role | `OPERATOR` (given when a Super Admin approves the operator) plus a staff record of that operator |
| Staff roles inside an operator | OWNER, MANAGER, BOOKING_STAFF, BOARDING_STAFF |
| Test accounts (testing database only) | owner `9000000010` (Sri Krishna Travels), boarding staff `9000000011`, second operator owner `9000000012` (Coastal Express); password in `README.md`, OTP `123456` |

# 2. Becoming an operator (registration and approval)

1. Create a normal RideBooking account on the website (`http://localhost:5175/register`) or in the app (mobile OTP, name, password).
2. Open the operator portal and sign in with that account. Because you are not an operator yet, the portal shows **Register my travels**.
3. Fill in: **Travels name** (shown to customers), legal or company name, **contact phone**, email, **GST number** (15 letters and digits),
   and whether passengers may resell or transfer tickets. Press **Register**.
4. The status is PENDING. A Super Admin reviews it (admin portal → Bus Operators) and sets APPROVED, MORE_INFO or REJECTED with a reason.
5. When approved, you get the `OPERATOR` role and become the OWNER. **Check again** refreshes the status.

![Operator portal sign-in](images/operator-login.jpg)

The sign-in page says **Bus Operator sign in**, has **Show** password, **Sign in with OTP** and **Forgot password?**, and explains:
*New bus operator? Create a RideBooking account, then sign in here and choose Register my travels. RideBooking Admin approves new operators.
Staff: ask your owner to add your mobile number.* An account that is not an operator and has not registered is told so and stays on the registration page.

# 3. Menu by staff role

| Menu | OWNER | MANAGER | BOOKING_STAFF | BOARDING_STAFF |
|---|---|---|---|---|
| Account & Status | yes | yes | yes | yes |
| Analytics & Reports | yes | yes | – | – |
| Buses, Seat Layouts, Routes & Stops, Trips & Schedules, Prices & Cancellation | yes (change) | yes (change) | view | view |
| Bookings | yes | yes | yes | – |
| Boarding Scan | yes | yes | – | yes |
| Settlements, Staff | yes | yes | – | – |

The same staff roles are checked again on the server (`OperatorAccess` ANY, MANAGE, BOOKINGS, BOARDING, OWNER).

![Boarding staff sees a short menu](images/operator-boarding-staff-menu.jpg)

# 4. Screens step by step

## 4.1 Account & Status
![Account and status](images/operator-account.jpg)

Registration status, your staff role, rating and whether ticket resale is allowed. **Edit profile** changes contact phone, email and resale permission.

## 4.2 Seat Layouts (do this first)
![Seat layouts](images/operator-layouts.jpg)

A layout is the seat plan of a type of bus. It is designed once and reused for many buses. Saved layouts cannot be changed, because bookings depend on
them; create a new one instead.

1. **New layout** → **Layout name**, **Rows**, **Columns (incl. aisle)**, **Aisle column** (0 = first), **Decks** (1 or 2) and **Seat type**
   (SEATER, SLEEPER, SEMI_SLEEPER).
2. **Generate seats** draws the grid. Click a seat to change it: seat number (max 8 characters), deck (LOWER, UPPER), position (WINDOW, AISLE, MIDDLE),
   type, and **ladies seat** (only a woman passenger can book it; checked on the server).
3. Save. **View** shows the plan:

![A saved layout](images/operator-layout-view.jpg)

## 4.3 Buses
![Buses](images/operator-buses.jpg)

**Add bus**: registration number (for example `TS09TEST0001`, must be unique), bus name (for example *Volvo Multi-Axle Sleeper*), seat layout (sets capacity),
main seat type, **AC bus**, **GPS tracking device**, amenities (WIFI, CHARGING, WATER, BLANKET, READING_LIGHT, AC, GPS, ENTERTAINMENT…), **Active**.
An inactive bus cannot get new trips.

## 4.4 Routes & Stops
![Routes and stops](images/operator-routes.jpg)

**New route**: from city, to city, distance (km), duration (minutes), then stops: **boarding points** in the start city and **dropping points** in the end city,
each with name, address, minutes from start, latitude and longitude. **Stops** shows them:

![Stops of a route](images/operator-route-stops.jpg)

**Turn off** stops new trips on the route (trips already scheduled stay) and its stops no longer appear in address search; **Turn on** reverses it. Reason required.

## 4.5 Trips & Schedules
![Trips and schedules](images/operator-trips.jpg)

* **Add trip**: route, bus, departure (your local time, India), base fare (₹).
* **Create schedule** (many trips): first date, last date, departure time, base fare, weekdays. A bus cannot have two trips at the same time
  (`BUS_ALREADY_SCHEDULED`).
* Row actions: **Passengers** (list with seat, name, phone, boarding point, assistance, ticket number, boarded; **Print**),
  **Status** (SCHEDULED, BOARDING, DEPARTED, DELAYED with minutes and a message, ARRIVED), **Location** (latitude, longitude, only for buses with GPS),
  **Edit** (new departure only while no seat is booked; new base fare applies to new bookings only), **Unpublish** / **Publish**
  (hide from or show to customers; booked seats stay booked), **Cancel trip** (reason required).

![Passenger list](images/operator-trip-passengers.jpg)

Cancelling a trip refunds **every** passenger 100%, ends open resale listings and tells waitlisted customers. Trips are never cancelled silently.

## 4.6 Prices & Cancellation
![Prices and cancellation](images/operator-pricing.jpg)

* **Price rules** raise or lower the base fare: rule types WEEKEND, FESTIVAL, PEAK_SEASON, EARLY_BIRD, LAST_MINUTE, ROUTE, SEAT_CATEGORY, with a multiplier
  that must stay inside the Admin limits (0.70 to 1.50). Festival and peak-season rules need start and end dates; early bird uses *days before*;
  last minute uses *hours before*. Example: *Weekend +10%*, WEEKEND, multiplier 1.10.
* The price is **frozen** for a customer when the seats are held; later rule changes do not change it.
* **Cancellation tiers** (**Change tiers**): hours before departure and refund %. Example used by Coastal Express: 24 h 80%, 6 h 50%.
  Without your own tiers the platform tiers apply (48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%).

## 4.7 Bookings
![Bookings](images/operator-bookings.jpg)

Bookings of your trips only: reference, trip, seats, amount, status and time; filter by status or booking reference. **Details** lists each passenger with seat,
fare, refund and boarded state. Refunds follow your tiers; trip cancellation refunds 100%.

## 4.8 Boarding Scan
![Boarding scan](images/operator-boarding.jpg)

On the day of travel: choose the **Trip** (recommended), allow the camera, scan the passenger's ticket QR (or type its code). Results: *Boarded* (green),
*Already boarded* (`ALREADY_BOARDED`), *Not valid for this trip* or *Ticket not valid* (`TICKET_NOT_VALID`, for example the old QR of a resold ticket).
A ticket can board only once. QR codes contain only `RBT:` and a random token, never personal data.

## 4.9 Analytics & Reports, Settlements, Staff
![Analytics](images/operator-analytics.jpg)

* **Analytics**: bookings, revenue, cancelled tickets, occupancy, on-time and rating for a period, per route; **Download CSV**.
* **Settlements**: per period: ticket sales, commission (`bus.commission.percent`, 10%), refunds, net payable and status. RideBooking prepares them;
  the bank transfer is done outside the app.

  ![Settlements](images/operator-settlements.jpg)

* **Staff**: **Add staff** with a mobile number that already has a RideBooking account and a role (MANAGER, BOOKING_STAFF, BOARDING_STAFF);
  **Remove**. The owner cannot be removed. A person can be staff of only one operator.

  ![Staff](images/operator-staff.jpg)

# 5. Complete workflow example: Hyderabad → Vijayawada

1. Layout *40-seat AC seater*, 10 rows × 5 columns, aisle column 2, seats 1 and 2 ladies seats.
2. Bus `TS09TEST0001` *Krishna AC Seater*, AC, GPS, layout above.
3. Route Hyderabad → Vijayawada, 275 km, 330 minutes; boarding Ameerpet (0 min) and LB Nagar (30 min); dropping Benz Circle (320 min) and Vijayawada Bus Stand (330 min).
4. Schedule 13-Dec-2026 to 11-Jan-2027, every day, 07:00, base fare ₹650; price rule Weekend ×1.10.
5. Customers search Hyderabad → Vijayawada on the website or app and see the trip (₹715 on a weekend day), choose seats, pay (sandbox), get one QR per passenger.
6. The booking appears under Bookings; on the travel day staff open the passenger list and scan QR codes; status BOARDING → DEPARTED → ARRIVED.
7. After the period, a Super Admin creates the settlement: sales minus 10% commission minus refunds.

# 6. Backend and database data flow

```
Operator portal --JWT--> /api/operator/** --> OperatorAccess (staff record → operator id, staff role)
   layouts: seat_layouts, layout_seats       buses: buses            routes: bus_routes, route_stops
   trips: bus_trips, trip_seats              rules: pricing_rules, cancellation_rules
   bookings: bus_bookings, booking_passengers, boarding_scans, resale_listings, waitlist_entries
   settlements: operator_settlements         staff: operator_staff   audit: audit_logs
Customers read the same trips through /api/public/bus/** and /api/bus/** (search, seats, booking, payment).
```

Seat holds use database row locks (`SELECT … FOR UPDATE`) in seat order, so two customers can never book the same seat. Holds expire after
`bus.seat_lock.minutes` (10); a background job frees them every 30 seconds.

# 7. Permissions and security

* `/api/operator/**` needs the `OPERATOR` role (or `SUPER_ADMIN`) **and** a staff record; otherwise *You are not staff of any bus operator* (403).
* One operator can never read or change another operator's trips, buses, bookings or tickets (tested in `BusBookingIT` and `RoleLoginAndAccessIT`).
* Staff-role limits are checked on the server, not just in the menu.
* Status changes, cancellations, price rules, tiers and staff changes are audited.

# 8. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| *You are not staff of any bus operator* | Account not approved or not added as staff | Register my travels, or ask the owner to add you |
| `BUS_EXISTS` | Registration number already used | Check the number |
| `BUS_ALREADY_SCHEDULED` | The bus has a trip at that time | Pick another bus or time |
| `MULTIPLIER_OUT_OF_LIMIT` | Price rule outside 0.70 to 1.50 | Change the multiplier |
| `DATES_REQUIRED` | Festival or peak-season rule without dates | Add start and end dates |
| `TRIP_NOT_EDITABLE` / `TRIP_HAS_BOOKINGS` | Departure change after seats were booked | Cancel the trip (full refunds) or keep the time |
| `ROUTE_INACTIVE` | Route turned off | Turn it on first |
| `GPS_NOT_ENABLED` | Location update for a bus without GPS | Tick GPS on the bus |
| `ALREADY_BOARDED`, `TICKET_NOT_VALID` | Second scan, or old QR of a resold ticket | Ask for the current ticket |
| `ALREADY_OPERATOR_STAFF` | Person works for another operator | They must leave that operator first |
| Customers see *No buses* | No trip that day, trip unpublished, already departed, or route off | Check Trips & Schedules; the app offers *Next buses* with a real date |

# 9. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Operator registration and admin approval | IMPLEMENTED AND TESTED |
| Layouts, buses, routes and stops, trips, schedules, publish and unpublish, edit, cancel with 100% refund | IMPLEMENTED AND TESTED (`BusBookingIT`, `BusRouteTripAdminIT`, end-to-end script) |
| Price rules with limits, price freeze, cancellation tiers | IMPLEMENTED AND TESTED |
| Boarding scan with duplicate prevention | IMPLEMENTED AND TESTED |
| Operator isolation | IMPLEMENTED AND TESTED |
| Analytics CSV, settlements view, staff management | IMPLEMENTED (not every path has an automated test) |
| Live bus tracking | IMPLEMENTED: location is shown only for buses with GPS and an update under 15 minutes old; updates are entered in the portal (no GPS device integration) |
| Excel and PDF exports beyond CSV | PENDING |
| Bank transfer of settlements | BLOCKED: needs a payout provider and approval |
| Travel insurance | BLOCKED: needs an authorised partner |
