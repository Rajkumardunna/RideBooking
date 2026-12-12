# 09 – Bus Operator Guide (Operator dashboard)

Simple English. Last updated: 12-Dec-2026. Testing build.

The Operator dashboard is a website for bus companies ("operators") and their staff.
Address in testing: **http://localhost:5174** (start it with `npm run dev` in `operator-web`).
The orange **TESTING** badge means sandbox payments and test data – never use real customer data.

## 1. Sign in

1. Open the dashboard and sign in with your RideBokking mobile number and password.
2. The dashboard asks the server who you are (`GET /api/operator/me`).
   - **You are staff of an approved operator** → the dashboard opens with the menu for your role.
   - **You are not staff of any operator** → you see **Operator registration**. Press *Register my travels*, fill in the name, contact phone, optional legal name / email / GST, and whether passengers may resell tickets. Admin must approve it.
   - **Registration pending / rejected / suspended** → you see the server's message. Press *Check again* after Admin approves.

Test accounts (password `Test@12345`): owner of "Sri Krishna Travels (TEST)" 9000000010, its boarding staff 9000000011, owner of "Coastal Express (TEST)" 9000000012.

## 2. Staff roles – who sees what

| Page | Owner | Manager | Booking staff | Boarding staff |
|---|---|---|---|---|
| Account & Status | ✔ (edit profile) | ✔ | ✔ | ✔ |
| Analytics & Reports, Settlements, Staff | ✔ | ✔ | – | – |
| Buses, Seat Layouts, Routes & Stops (view) | ✔ | ✔ | ✔ | ✔ |
| Add / change buses, layouts, routes, trips, price rules | ✔ | ✔ | – | – |
| Trips: status, delay, bus location, passenger list | ✔ | ✔ | ✔ | ✔ |
| Cancel a trip | ✔ | ✔ | – | – |
| Bookings | ✔ | ✔ | ✔ | – |
| Boarding Scan | ✔ | ✔ | – | ✔ |
| Change cancellation refund tiers | ✔ | – | – | – |

The menu hides what your role cannot do. The server checks the same rules again, and you only ever see **your own** operator's data.

## 3. Step by step: from nothing to selling tickets

1. **Seat Layouts → New layout.** Give a name, rows, columns (the aisle counts as a column), the aisle column, single or double deck, and seat type. Press *Generate seats*. Click any seat to rename it, change seater/sleeper, window/aisle, mark **ladies only**, or remove it. Save (at most 80 seats). Saved layouts cannot be changed because bookings depend on them – make a new one instead.
2. **Buses → Add bus.** Registration number (e.g. TS09UB1234), name, layout, main seat type, AC, GPS device, amenities.
3. **Routes & Stops → New route.** From city, to city, distance, duration, then stops: at least one **boarding point** and one **dropping point**, each with minutes from the start (and optional address / map location).
4. **Trips & Schedules.** *Add trip* for one departure, or *Create schedule* for many: route, bus, first and last date (up to 3 months), departure time (India time), weekdays, base fare.
5. **Prices & Cancellation.** Optional rules: weekend, festival, peak season (need dates), early bird (days before), last minute (hours before), route, seat category. The multiplier (1.10 = +10%) must stay inside Admin's limits. The price is **frozen** for a customer once seats are held.

## 4. Running a trip

- **Status:** Trips → *Status*: SCHEDULED, BOARDING, DELAYED (with delay minutes), DEPARTED, ARRIVED, plus an optional message to passengers.
- **Location:** Trips → *Location* (latitude/longitude). Customers see live tracking only if the bus has GPS and the last update is under 15 minutes old.
- **Passenger list:** Trips → *Passengers*: seat, name, gender/age, phone, boarding point, assistance needs, ticket number, boarded time. *Print* prints the list.
- **Boarding Scan:** choose today's trip, then scan the passenger's QR. USB/Bluetooth scanners type into the box automatically. On phones with Chrome you can also press *Use camera*. Results:
  - **BOARDED** (green) – let the passenger in.
  - **DUPLICATE** (yellow) – this ticket already boarded.
  - **WRONG TRIP** / **INVALID** (red) – ticket for another trip, cancelled, resold (old QR no longer works) or not a RideBokking ticket.
- **Cancel trip** (owner/manager): needs a reason. **Every confirmed passenger gets a 100% refund** and is told at once. Trips are never cancelled silently.

## 5. Bookings, cancellations and refunds

- **Bookings** lists your trips' bookings, filter by status or reference; *Details* shows passengers, fares, offer and refunds.
- Passenger cancellations use your **refund tiers** (Prices & Cancellation → Cancellation refunds). Without own tiers, platform tiers apply: 48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%. Only the owner changes tiers; a reason is required and audited. Cancelling earlier can never give a smaller refund.

## 6. Money

- **Analytics & Reports:** bookings, revenue, cancellations, refunds, occupancy, on-time %, rating, revenue per route (chart + table), *Download CSV*.
- **Settlements:** periods prepared by RideBokking with sales, commission, refunds and net payable. The bank transfer itself is done outside the app (no payout provider is connected).

## 7. Staff

Owner / manager: **Staff → Add staff** with the person's mobile number (they must already have a RideBokking account) and role (Manager, Booking staff, Boarding staff). *Remove* takes away access at once. A person can be staff of only one operator.

## 8. Not available yet / blocked

- Editing or deleting a route or a seat layout, and changing an existing trip's bus or fare: no server API yet.
- Real SMS / push to passengers: BLOCKED (testing uses log-only senders).
- Bank payout of settlements: BLOCKED (no payout provider).

Developed by Rajkumardunna.
