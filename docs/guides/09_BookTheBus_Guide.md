---
title: BookTheBus Module Guide
subtitle: The complete operator-to-customer bus booking workflow
guide: 09
---

# 1. Purpose and who uses it

BookTheBus sells intercity bus tickets with seat selection. It connects four parties:

| Who | Where | Part in the workflow |
|---|---|---|
| Super Admin | Admin portal `/super-admin` | Approves operators, sets price limits, platform cancellation tiers, offers, resale rules, settlements |
| Bus operator (owner, manager, booking and boarding staff) | Operator portal `http://localhost:5174` | Layouts, buses, routes, trips, prices, bookings, boarding |
| Customer | Android app and website `http://localhost:5175` | Search, seats, passengers, payment, tickets, cancellation, resale, waitlist |
| Support Admin | Admin portal `/support-admin` | Looks up bookings, cancels with override, answers tickets |

# 2. End-to-end workflow

```
 1 Operator registers ─> 2 Super Admin approves ─> 3 Layout ─> 4 Bus ─> 5 Route + stops ─> 6 Trips / schedule (+ price rules, tiers)
                                                                                                   │ published
 7 Customer searches ─> 8 Chooses bus ─> 9 Seats held (10 min, price frozen) ─> 10 Boarding/dropping ─> 11 Passengers ─> 12 Pay
                                                                                                                     │ success
 13 Booking CONFIRMED + one ticket and QR per passenger ─> 14 Reminder 60 min before ─> 15 Boarding scan ─> 16 Trip status ─> 17 Settlement
       │ (optional) cancel with tier refund / resell ticket / operator cancels trip → 100% refund / waitlist offer
```

## Steps 1–6: operator side (details in guide 04)

![Seat layout](images/operator-layout-view.jpg)

1. Register the travels in the operator portal; 2. Super Admin approves (Bus Operators → Status → APPROVED).
3. Seat layout (decks, rows, aisle, seat types, ladies seats); 4. Bus (registration, layout, AC, GPS, amenities).
5. Route with boarding and dropping points; 6. Trips (single or schedule), base fare, price rules, cancellation tiers; **Publish**.

![Trips and schedules](images/operator-trips.jpg)

## Steps 7–13: customer side (details in guide 06)

![Search results](images/app-bus-results.jpg)

7. Search by from, to, date and passengers (website also has a return date). Filters: AC, seat type; sorting by earliest and others. Date chips show the cheapest
   price per day. When a day has no bus, **Next buses** shows the next real date with trips.
8. Choose a bus. 9. Choose up to 6 seats: they are **held** for `bus.seat_lock.minutes` (10) and the seat price is **frozen**.
10. Boarding and dropping point. 11. Passenger name, age, gender (ladies seats need a female passenger), assistance, saved passengers; promo code; reward points.
12. Pay online (sandbox in testing; an `Idempotency-Key` makes repeated taps safe; cash is not allowed for bus tickets).
13. Confirmed: one ticket number and QR per passenger.

![Seat map](images/app-bus-seats.jpg)

![Confirmed booking with QR codes](images/app-bus-ticket.jpg)

## Steps 14–17: travel day and after

14. Boarding reminder `bus.reminder.minutes_before` (60) minutes before departure (in-app; SMS and push are log-only in testing).
15. Staff scan QR codes in **Boarding Scan**; a ticket boards once; old QR codes of resold tickets are refused.
16. Operator updates the status SCHEDULED → BOARDING → DEPARTED (or DELAYED with minutes and a message) → ARRIVED, and the location for GPS buses.
17. Settlement for the period: ticket sales − commission (`bus.commission.percent`, 10%) − refunds = net payable (bank transfer outside the app).

# 3. Prices

* **Base fare** per trip, set by the operator.
* **Rules** (operator): WEEKEND, FESTIVAL, PEAK_SEASON, EARLY_BIRD, LAST_MINUTE, ROUTE, SEAT_CATEGORY, each a multiplier.
  **Admin limits**: the result stays between base × `bus.pricing.min_multiplier` (0.70) and base × `bus.pricing.max_multiplier` (1.50).
* Example (test data): Hyderabad → Vijayawada AC seater base ₹650; on Sunday 13-Dec-2026 the weekend rule ×1.10 gives **₹715**; Monday 14-Dec shows ₹650.
* **Offers**: promo codes made by the Super Admin (first booking, family/group, operator, festival, cashback as points), limits checked at booking.
* **Loyalty**: 1 % of the amount as points (1 point = ₹1), up to 20 % of a booking, expire after 365 days; referral 100 points after the friend's first booking.
* **Birthday discount**: built, **off** by default (`bus.birthday.enabled` = false).

# 4. Cancellation, resale and waitlist

| Case | Rule |
|---|---|
| Customer cancels | Refund % from the operator's tiers, else platform tiers: 48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%. Partial cancellation per passenger. Boarded or listed-for-resale tickets cannot be cancelled |
| Operator cancels the trip | Every confirmed ticket refunded 100%, resale listings end, waitlist told; reason required and audited |
| Admin override | Super or Support Admin cancels a booking with any refund % and a reason |
| Resale | Operator must allow transfer; price 50–100 % of the fare; 5 % platform fee; same-gender buyer; listing held 10 minutes for one buyer; old QR stops working, buyer gets a new QR; seller payout recorded (bank transfer BLOCKED) |
| Waitlist | Full bus → join waitlist; when a seat frees up, an offer valid 30 minutes |

Example (tested): booking 30 hours before departure cancelled → 75 % refund under the platform tiers.

# 5. Data flow and tables

```
Operator portal ─/api/operator/**─> seat_layouts, layout_seats, buses, bus_routes, route_stops, bus_trips, trip_seats,
                                     pricing_rules, cancellation_rules, operator_staff
Customer       ─/api/public/bus/** (search, trip, seats, next-available, offers) and /api/bus/**
                 trip_seats (locked rows) ─> bus_bookings + booking_passengers ─> payments ─> tickets (QR token)
                 bus_search_history, saved_passengers, loyalty_accounts/transactions, offer_usages, resale_listings, waitlist_entries
Boarding       ─/api/operator/boarding/scan ─> boarding_scans
Admin          ─/api/admin/bus/** ─> bus_operators, bus_offers, pricing limits, cancellation_rules, operator_settlements, corporate_accounts
Jobs           ─ BusSchedulers: free expired holds every 30 s, reminders, waitlist offers, resale holds
```

# 6. Permissions and security

* Double booking is impossible: seat rows are locked in seat-number order (`SELECT … FOR UPDATE`); only one customer can hold a seat (tested with concurrent requests).
* Ladies seats, seat limits, offer rules and price limits are checked on the server, not only in the apps.
* QR codes contain `RBT:` + a random token only; only the current holder can see or download them.
* Operators are isolated from each other; the operator id comes from the staff record.
* Admin and operator changes (approval, offers, rules, tiers, cancellations, trip status, settlements, corporate) are audited.

# 7. Common errors and troubleshooting

| Code | Meaning |
|---|---|
| `TRIP_NOT_BOOKABLE`, `TRIP_DEPARTED`, `TRIP_CLOSED` | Unpublished, departed or closed trip |
| `SEAT_NOT_AVAILABLE`, `SEAT_NOT_HELD`, `BOOKING_EXPIRED` | Seat taken or hold over; choose again |
| `LADIES_SEAT`, `TOO_MANY_SEATS`, `NO_SEATS` | Seat rules |
| `OFFER_*` | Promo code not valid (expired, limit, minimum amount, first booking only, other operator or route) |
| `POINTS_NOT_ENOUGH` | Not enough reward points |
| `NOT_CANCELLABLE`, `LISTED_FOR_RESALE`, `ALREADY_BOARDED` | Cancellation not possible |
| `RESALE_DISABLED`, `TRANSFER_NOT_SUPPORTED`, `RESALE_PRICE_OUT_OF_LIMIT`, `RESALE_GENDER_UNSUPPORTED`, `LISTING_BUSY` | Resale rules |
| `WAITLIST_DISABLED`, `SEATS_AVAILABLE`, `ALREADY_WAITLISTED` | Waitlist rules |
| `TICKET_NOT_VALID` | Scan of an old or wrong QR |
| *No buses on <date>* | No published trip that day; the app shows the next real date |

# 8. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Search, filters, sorting, seat map, seat locking, ladies seats, booking, sandbox payment, QR tickets | IMPLEMENTED AND TESTED (`BusBookingIT` 13 tests, end-to-end script) |
| Payment failure releases seats; late payment refunded | IMPLEMENTED AND TESTED |
| Dynamic prices with limits, price freeze | IMPLEMENTED AND TESTED |
| Cancellation tiers, operator trip cancel 100 %, admin override | IMPLEMENTED AND TESTED |
| Resale with QR swap, waitlist, boarding scan | IMPLEMENTED AND TESTED |
| Next buses, publish/unpublish, trip edit, route on/off | IMPLEMENTED AND TESTED |
| Offers, loyalty, corporate accounts and invoices, ratings, analytics, tracking | IMPLEMENTED (not all covered by automated tests) |
| Return date | IMPLEMENTED on the website; PENDING in the app |
| Reschedule to another date | PENDING |
| Real payments, seller payouts, SMS/push reminders | BLOCKED: gateway, payout provider, SMS and Firebase accounts needed |
| Travel insurance | BLOCKED: authorised partner needed |
