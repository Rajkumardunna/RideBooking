# 02 – Functional Requirements

Simple English. Source: the RideBooking Master Development Prompt (11-Dec-2026).
Each requirement has an ID. `03_Feature_Implementation_Report.md` gives the status of each ID.

## ACC – Accounts and roles
- ACC-1 Register with mobile number and OTP.
- ACC-2 Login with password or OTP; logout.
- ACC-3 Forgot password with OTP.
- ACC-4 Sessions and device history; log out a device.
- ACC-5 Roles: Customer, Driver, Bus Operator, Super Admin, City Admin, Support Admin. One account can be customer + driver.
- ACC-6 Driver access only after separate verification and approval.
- ACC-7 Permissions enforced on the server. City Admin sees only assigned cities.
- ACC-8 Account suspension.
- ACC-9 Privacy and account deletion.

## BUS – BookTheBus
- BUS-1 Search: from/to, journey + return date, passengers, AC/Non-AC, seater/sleeper/semi-sleeper, departure time, price range, operator, rating, amenities, popular routes, recent searches, alternative dates, nearby boarding points, operator comparison.
- BUS-2 Sort: lowest price, earliest departure, shortest duration, highest rated.
- BUS-3 Operators: registration, verification, buses, routes, schedules, seat layouts, prices, bookings, cancellations, passenger lists, boarding, settlements, reports. Staff roles Owner/Manager/Booking/Boarding.
- BUS-4 Seats: real layout, window/aisle, ladies seats, statuses Available/Selected/Locked/Booked, temporary lock with configurable time, no double booking, payment check before confirm/release.
- BUS-5 Passengers: many per booking, saved passengers, one payment, ticket per passenger, family discount, partial cancellation, senior/disability/wheelchair help, lower berth preference.
- BUS-6 Booking flow: search → bus → seats → passengers → boarding/dropping → offers → fare breakdown → pay → confirm → QR e-ticket → confirmation message.
- BUS-7 Boarding: points, QR check, no duplicate QR use, reminders, GPS tracking where available, trip status, delay messages.
- BUS-8 Amenities: only those the operator really provides.
- BUS-9 Cancellation/refund: customer, operator, trip cancellation; time-based rules; charges; refund status; admin override with reason; full audit.
- BUS-10 Ticket resale: rules in spec §7 (until departure, operator transfer support, lower price, admin fee/limits, platform payment, single sale, no cancel during resale, old QR invalid, new ticket for buyer, seller paid after transfer, same-gender rule, eligibility, transaction-safe locking).
- BUS-11 Waitlist: join, priority, detect free seat, notify, deadline, pay before confirm, expiry, next customer.
- BUS-12 Offers: first booking, festival, route, operator, family/group, promo codes, cashback, minimum amount, usage limits, expiry. Admin controlled.
- BUS-13 Loyalty: points, referral, festival rewards, expiry, redemption. Birthday discount 50% — built but OFF until Admin enables it (budget, validity, maximum).
- BUS-14 Insurance only through an authorised partner; never claim cover without a valid policy.
- BUS-15 Corporate and group booking: accounts, employees, bulk, discounts, invoices, special prices, reports.
- BUS-16 Operator analytics: bookings, revenue, cancellations, refunds, ratings, occupancy, on-time, route performance, settlements.
- BUS-17 Dynamic pricing: normal/weekend/festival/peak/early-bird/last-minute/route/seat category; Admin limits; confirmed prices never change.

## FR – FriendlyRide
- FR-1 Driver creates trip (from, to, date/time, seats, seat price); passengers request seats; driver accepts/rejects; confirmation; live seats.
- FR-2 Price negotiation: offer, accept/reject, counter-offer, acceptance, history, expiry.
- FR-3 Free during launch; cost-sharing only.
- FR-4 Safety: verified drivers/vehicles, passenger verification, trip sharing, SOS, report/block, support, incidents.

## LR – LocalRide
- LR-1 Bike/Auto/Cab inside the service area only (pickup and drop).
- LR-2 Driver online/offline; admin suspension/restrictions.
- LR-3 Automatic nearest eligible driver matching, ETA, request timeout, accept/reject.
- LR-4 Fare = base + distance + time; minimum, per km, per minute, peak, night, waiting, discounts, cancellation fee, booking fee; separate per vehicle type; estimate before, final after.
- LR-5 Ratings both ways, completed trips only.
- LR-6 Driver earnings: daily/weekly/monthly, rides, cash/online, subscription, bonuses, refunds, adjustments, settlement history.
- LR-7 Monthly bonuses per vehicle type, admin controlled; only eligible completed rides.
- LR-8 Settlements: driver chooses daily/weekly/monthly; admin fixes processing day/time; statuses.
- LR-9 Separate customer/driver cancellation policies, admin controlled.

## SUB – Driver subscriptions
- SUB-1 Admin: monthly amount, free trial, custom duration, individual free access, start/expiry, renewal, payment history, expiry notices, suspension rules. No rebuild needed. FriendlyRide stays free.

## PAY – Payments
- PAY-1 UPI, debit/credit card, net banking, cash on ride. Wallet off until approved.
- PAY-2 Sandbox first. Verification, history, failed payments, refunds, reconciliation, idempotency, no duplicate payment. No card/CVV stored.

## SUP – Chatbot and support
- SUP-1 Role-based chatbot (customer, driver, admin topics).
- SUP-2 Support tickets; emergency incident tracking; never claim guaranteed emergency response.

## GPS – Tracking
- GPS-1 Live driver location, pickup/destination, route, ETA, trip status, bus tracking, trusted-contact sharing, admin monitoring, privacy controls.

## VER – Driver and vehicle verification
- VER-1 Documents: identity, licence, RC, insurance, permits, fitness.
- VER-2 Submit, review, approve, reject, ask more info, resubmit, expiry alerts, suspension. Driver and vehicle approved separately.

## ADM – Admin dashboard
- ADM-1 … ADM-25: the 25 sections listed in spec §15. All important settings configurable. Disabling a service never silently cancels confirmed trips. Sensitive changes audited with actor, old, new, reason, time.

## LANG – Languages and themes
- LANG-1 English, Telugu, Hindi; ready for all 22 Scheduled Languages.
- LANG-2 Admin manages languages, translations, default, city-wise language, publishing.
- LANG-3 Light/dark, approved accents, admin default, user choice. No hard-coded user text.

## NOT – Notifications
- NOT-1 Push, SMS, email, in-app; language templates; delivery tracking; all event types in spec §17.

## UI – Design
- UI-1 Premium design, clear navigation, loading/error/empty states, validation, accessibility, animations; separate navigation per role.

## SEC – Security and reliability
- SEC-1 Everything in spec §19.

## APK – Testing APK
- APK-1 Separate backend, database, sandbox payments, test notifications, test accounts and sample data. Package `com.ridebokking.test`. Unit, integration and UI tests. No Live APK.

## DOC – Documentation
- DOC-1 The 18 documents in `docs/`, simple English, kept up to date, honest statuses.
