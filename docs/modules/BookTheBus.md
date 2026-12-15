# BookTheBus – Bus Ticket Booking (Backend)

Simple English guide to the bus module of RideBooking.
Status words: **COMPLETED** (built and proved by an automated test), **IMPLEMENTED** (built, compiles, not yet covered by an automated test), **PENDING** (not built yet), **BLOCKED** (cannot be finished without something from outside).

Last updated: 11 Dec 2026.

## 1. What it does

Customers search buses, pick seats on a seat map, add passengers, pay, and get one e-ticket (ticket number + QR code) per passenger. Operators manage buses, routes, trips, staff and boarding. Admin approves operators and controls offers, pricing limits, cancellation rules and settlements.

## 2. Where the code is

| Part | Location |
|---|---|
| Database tables | `backend/src/main/resources/db/migration/V2__bus.sql` |
| Default settings + platform refund tiers | `backend/src/main/resources/db/migration/V2_1__bus_defaults.sql` |
| Entities | `backend/src/main/java/com/ridebokking/bus/domain/` |
| Repositories | `bus/repo/BusRepositories.java` |
| Business logic | `bus/service/` |
| REST APIs | `bus/web/` (public, customer, operator, admin) |
| Background jobs | `bus/service/BusSchedulers.java` |
| Testing data | `testdata/BusTestDataSeeder.java` (testing profile only) |
| Tests | `backend/src/test/java/com/ridebokking/bus/BusBookingIT.java` |

## 3. Feature status

| Feature | Status | Evidence / note |
|---|---|---|
| Search with filters (AC, seat type, time, price, operator, rating, amenities) and sorting | COMPLETED | Test `ladiesSeatNeedsFemalePassengerAndSearchFindsTrip` finds the trip |
| Alternative dates, popular routes, recent searches, nearby boarding points, compare | IMPLEMENTED | APIs exist; no automated test yet |
| Seat map (deck, berth, window/aisle, ladies seats, booked gender) | COMPLETED | Used by `priceIsFrozenAfterBooking` |
| Seat locking with database row locks and expiry | COMPLETED | `concurrentDoubleBookingOnlyOneWins`, `expiredLockIsReleased` |
| Ladies-only seats checked on the server | COMPLETED | `ladiesSeatNeedsFemalePassengerAndSearchFindsTrip` |
| Booking with several passengers, fare breakdown | COMPLETED | `bookingHappyPathWithSandboxPayment` |
| Saved passengers, senior/disability assistance, lower-berth preference | IMPLEMENTED | Fields and APIs exist |
| Payment (sandbox) and confirmation, one ticket + QR per passenger | COMPLETED | `bookingHappyPathWithSandboxPayment` (also QR PNG download) |
| Payment failure releases seats | COMPLETED | `paymentFailureReleasesSeats` |
| Late payment after the seat hold ended → automatic full refund | COMPLETED | `lateSuccessAfterLockLostIsRefundedAutomatically` |
| Dynamic pricing (weekend, festival, peak, early bird, last minute, route, seat type) inside Admin limits | COMPLETED | `priceIsFrozenAfterBooking` (limit refusal also tested) |
| Price frozen when seats are held / booked | COMPLETED | `priceIsFrozenAfterBooking` |
| Offers / promo codes (first booking, family, operator, festival, cashback as points) | IMPLEMENTED | Seeded codes FIRST10, FAMILY, KRISHNA50, CASHBACK5, FESTIVE15 |
| Cancellation by time tiers, full or partial | COMPLETED | `partialCancellationRefundsByTier` (30 h before → 75%) |
| Operator cancels a trip → 100% refund for everyone | COMPLETED | `operatorTripCancellationRefundsInFull` |
| Admin cancellation override (any %, reason required, audited) | IMPLEMENTED | `POST /api/admin/bus/bookings/{id}/cancel` |
| Ticket resale marketplace (gender rule, price limits, fee, one buyer, old QR invalid, new QR) | COMPLETED | `resaleRulesAndQrSwap` |
| Seller payout after resale | IMPLEMENTED (status RELEASED); bank transfer BLOCKED | Needs a real payout provider account |
| Waitlist with time-limited seat offers | COMPLETED | `waitlistOfferFlow` |
| Boarding QR scan with duplicate prevention | COMPLETED | `duplicateQrBoardingIsRejected` |
| Operator isolation (no access to other operators' trips, buses, tickets) | COMPLETED | `operatorsCannotSeeOrChangeOtherOperatorsData` |
| Trip status, delay, GPS location, live tracking, boarding reminders | IMPLEMENTED | Tracking shows location only when the bus has GPS and the last update is under 15 minutes old |
| Loyalty points, referral reward on first booking, points expiry | IMPLEMENTED | |
| Birthday discount | IMPLEMENTED, **OFF by default** | Setting `bus.birthday.enabled=false`; budget and maximum controlled by Admin |
| Corporate accounts, discount, invoices | IMPLEMENTED | Seeded "Test Corp Pvt Ltd (TEST)" with 9000000022 as admin |
| Ratings after the trip, operator average | IMPLEMENTED | |
| Operator analytics and settlements | IMPLEMENTED | Bank transfer of settlements is outside the app |
| Travel insurance | **BLOCKED** | No authorised insurance partner. Only the partner list exists; a partner cannot be activated until its policy API is integrated. The app says insurance is not available. |
| Real notifications (SMS/push) | BLOCKED (core) | Testing log senders only, no real provider configured |

## 4. Important rules (how they are enforced)

- **No double booking**: seat rows are locked with `SELECT ... FOR UPDATE` in seat-number order; only one customer can hold a seat.
- **Seat hold time**: setting `bus.seat_lock.minutes` (10). A background job frees expired holds every 30 seconds.
- **Payment**: Idempotency-Key header is required. Cash is not allowed for bus tickets. If the seats are lost before the payment arrives, the payment is refunded in full automatically.
- **Price freeze**: the seat price is saved when the seat is held and never changes for that booking.
- **Cancellation**: refund % comes from the operator's own tiers, else platform tiers (48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%). A listed-for-resale ticket cannot be cancelled. Boarded tickets cannot be cancelled.
- **Operator trip cancellation**: every confirmed ticket is refunded 100%, open resale listings end, waitlist customers are told. Trips are never cancelled silently; a reason is required and audited.
- **Resale**: only if the operator allows passenger transfer; price between `bus.resale.min_price_percent` (50%) and 100% of the original fare; platform fee `bus.resale.fee_percent` (5%); male ticket → male buyer, female ticket → female buyer; the old QR stops working when the transfer succeeds.
- **QR codes** contain only `RBT:` + a random token (no personal data). Only the current ticket holder can see or download it.
- **Operator isolation**: the operator id always comes from the caller's staff record, never from the request.
- **Audit**: operator approval, offers, pricing rules, cancellation tiers, cancellations, trip status changes, settlements and corporate changes are written to the audit log with actor, old value, new value and reason.

## 5. APIs

Public (no login): `POST /api/public/bus/search`, `GET /api/public/bus/alternative-dates`, `/popular-routes`, `/nearby-boarding-points`, `/trips/{id}`, `/compare`, `/trips/{id}/seats`, `/offers`.

Customer (`/api/bus`): `POST /operators/register`, `POST /search`, `GET /searches/recent`, `GET /trips/{id}/seats`, `POST /trips/{id}/lock`, `POST /trips/{id}/unlock`, `POST /bookings/quote`, `POST /bookings`, `POST /bookings/{id}/pay`, `GET /bookings`, `GET /bookings/{id}`, `GET /tickets`, `GET /tickets/{passengerId}/qr.png`, `GET /bookings/{id}/tracking`, `POST /bookings/{id}/cancel/preview`, `POST /bookings/{id}/cancel`, `POST /bookings/{id}/rating`, `GET|POST /saved-passengers`, `DELETE /saved-passengers/{id}`, `POST /trips/{id}/waitlist`, `GET /waitlist`, `DELETE /waitlist/{id}`, `GET /resale`, `GET /resale/mine`, `POST /resale`, `DELETE /resale/{id}`, `POST /resale/{id}/buy`, `GET /loyalty`, `GET /corporate`, `GET /corporate/{id}/invoice`, `GET /insurance`.

Operator (`/api/operator`): `GET /me`, `PUT /profile`, `GET|POST /staff`, `DELETE /staff/{id}`, `GET|POST /layouts`, `GET|POST /buses`, `PUT /buses/{id}`, `GET|POST /routes`, `GET|POST /trips`, `POST /trips/bulk`, `GET /trips/{id}/passengers`, `POST /trips/{id}/status`, `POST /trips/{id}/location`, `POST /trips/{id}/cancel`, `POST /boarding/scan`, `GET /bookings`, `GET|POST /pricing-rules`, `PUT /pricing-rules/{id}`, `GET|PUT /cancellation-policy`, `GET /analytics`, `GET /settlements`.

Admin (`/api/admin/bus`): `GET /operators`, `GET /operators/{id}/staff`, `POST /operators/{id}/status`, `GET|POST /offers`, `PUT /offers/{id}`, `GET|POST /pricing-rules`, `PUT /pricing-rules/{id}`, `GET|PUT /cancellation-policy`, `GET /bookings`, `GET /bookings/{id}`, `POST /bookings/{id}/cancel`, `POST /trips/{id}/cancel`, `GET /resale`, `GET /analytics`, `GET|POST /settlements`, `POST /settlements/{id}/status`, `GET|POST /corporate`, `PUT /corporate/{id}`, `POST /corporate/{id}/members`, `GET /corporate/{id}/invoice`, `GET|POST /insurance-partners`.

Payment completion uses the core payment APIs (`/api/payments/{ref}/verify`, and in testing `/api/payments/{ref}/sandbox/complete`).

## 6. Testing data (testing environment only)

- Operator 1 "Sri Krishna Travels (TEST)" – owner 9000000010, boarding staff 9000000011, allows resale. Routes HYD→VJA (2 buses daily), HYD→BLR, HYD→TPTY (every second day).
- Operator 2 "Coastal Express (TEST)" – owner 9000000012, resale not allowed, own refund tiers (24 h 80%, 6 h 50%). Routes VJA→VSKP, MAA→BLR.
- Trips for the next 30 days (165 trips), weekend price rule ×1.10 for operator 1.
- Offers: FIRST10, FAMILY, KRISHNA50, CASHBACK5, FESTIVE15.
- Sample bookings for 9000000020 (2 passengers, HYD→VJA) and 9000000021 (VJA→VSKP).
- Password for all test accounts: `Test@12345`. These accounts and data are never created in production.

## 7. Test results

See section 8 of the final report / `builds/reports/mvn-bus*.log`. Test class: `BusBookingIT` (13 tests).

## 8. Known limits

- Seeding 165 trips adds about 2 minutes to test start-up.
- No automated tests yet for offers, loyalty, corporate, ratings, analytics and tracking (marked IMPLEMENTED above).
- Real SMS/push, real payment gateway, payout provider and insurance partner are not connected.
