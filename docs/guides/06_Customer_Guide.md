---
title: Customer User Guide
subtitle: Registration, search, BookTheBus, FriendlyRide, LocalRide, booking, payment, cancellation and support (app and website)
guide: 06
---

# 1. Purpose and who uses it

Customers book three services with one account:

* **BookTheBus**: intercity bus tickets with seat selection and an e-ticket (QR code) per passenger.
* **FriendlyRide**: shared car rides between cities; passengers share the fuel cost and pay the driver directly.
* **LocalRide**: bike, auto or cab inside a city with a price shown before booking.

| Item | Value |
|---|---|
| Android app | RideBooking (testing build `com.ridebokking.test`, version 0.2.2) |
| Website on the PC | `http://localhost:5175` |
| From a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:5175`; app server address `http://<PC Wi-Fi address>:8080` |
| Required role | `CUSTOMER` (every account has it). Guests can browse and search without an account |
| Test accounts (testing database only) | `9000000020`, `9000000021`, `9000000022`; password in `README.md`, OTP `123456` |

Customers are never offered a role choice. Admin and operator roles cannot be obtained by signing up.

# 2. Create an account and sign in

**App**

![Sign in](images/app-login.jpg)

1. **Create account** → enter your mobile number → **Send OTP** → type the 6-digit code (number keyboard opens by itself) →
   name, optional email, password (8 to 72 characters with at least one letter and one number) → done.

   ![Create account](images/app-register.jpg)

2. Later: **Password** tab, or **OTP** tab → **Get OTP** → code. A new code can be asked for after 30 seconds; codes are valid for 5 minutes and work once.
3. **Forgot password?** → code → new password.
4. **Explore as guest** lets you search everything; you are asked to sign in only when you book, and your seats or pickup and drop are kept.

![Sign in with OTP](images/app-login-otp.jpg)

**Website**: **Create account** (`/register`), **Sign in** (`/login`, password or code), **Forgot password** (`/forgot`).

![Website sign-in](images/web-login.jpg)

![Website registration](images/web-register.jpg)

After 5 wrong passwords in a row, password sign-in pauses for 15 minutes; OTP sign-in and Forgot password still work.

# 3. Home screen

![App home](images/app-home.jpg)

Greeting, map with **Where are you going?** (LocalRide), **Book a ride** tiles (LocalRide, BookTheBus, FriendlyRide), **Your trips**, **Recent searches**,
**Popular routes** and **Offers**. Bottom bar: **Home**, **My trips**, **Alerts**, **Profile**. On first start each day a short welcome shows the day's journey quote
(English, Telugu or Hindi to match the app language).

![Website home](images/web-home.jpg)

The website home has the same three services as tabs, with **From**, **To**, **Journey date**, optional **Return** date and **Passengers**.

# 4. BookTheBus step by step

1. Home → **BookTheBus** → **From** and **To** (tap to choose a city or a recent/popular route) → **Today**, **Tomorrow**, **Day after** or a date → passengers → **Search buses**.

   ![Bus search](images/app-bus-search.jpg)

2. Results show operator, bus, AC/seat type, departure and arrival, duration, rating, amenities, seats left and price. Date chips along the top show the
   cheapest price per day. Sort (Earliest and others) and filter (AC, Seater, Sleeper).

   ![Bus results](images/app-bus-results.jpg)

   If no bus runs that day the app says **No buses on <date>** and offers **Next buses: <date> · <count> from <price>**, taken from the operators' real schedule.

   ![No buses, next buses](images/app-bus-no-buses.jpg)

3. Tap a bus → **Choose seats**: Free, Selected, Booked, Ladies (only a woman passenger), Held. Up to 6 seats per booking.

   ![Seat map](images/app-bus-seats.jpg)

4. **Continue** holds the seats for 10 minutes at the price shown (the price is frozen). Choose the **boarding** and **dropping** point.
5. Passenger details (name, age, gender; saved passengers fill in one tap); optional assistance (senior, disability) and lower-berth preference;
   optional promo code (for example FIRST10 in testing) and reward points.
6. **Pay**. Payment methods come from the admin setting (UPI, cards, net banking). In testing a **Test payment** screen opens: choose success or failure.
   No real money moves and no card or UPI details are asked.
7. Success: the booking is **Confirmed** and each passenger gets a ticket number and QR code (My trips). Failure: the seats are released. If payment arrives after the hold
   ended, the money is refunded automatically.

![Ticket with QR codes](images/app-bus-ticket.jpg)

**On the ticket:** **Track bus** (location when the bus has GPS and was updated in the last 15 minutes), **Cancel tickets**, and **Sell this ticket**
(resale) if the operator allows it.

**Website:** the same flow at `/bus/search`, `/bus/trip/<id>` and `/trips/bus/<id>`.

![Website bus results](images/web-bus-results.jpg)

![Website seat map](images/web-bus-trip-seats.jpg)

# 5. FriendlyRide step by step

1. Home → **FriendlyRide** → From city, To city, date, seats → **Search**.

   ![FriendlyRide search](images/app-friendlyride.jpg)

2. Results show departure, route, driver's first name and rating, vehicle, seats left and price per seat (never phone numbers).

   ![FriendlyRide results](images/app-friendlyride-results.jpg)

3. Open a trip: pickup, drop, notes, **maximum allowed per seat** (cost-sharing cap). Choose seats and **Your price per seat**, then **Request seats**.

   ![FriendlyRide trip](images/app-friendlyride-trip.jpg)

4. The driver accepts, rejects or counters. You can accept a counter, counter again (up to 6 rounds) or cancel. Each offer expires after 30 minutes.
5. When accepted, the seats are yours. Pay the agreed amount to the driver directly; RideBooking charges nothing.
6. After the trip, rate the driver.

Website: `/carpool`.

![Website FriendlyRide](images/web-carpool.jpg)

# 6. LocalRide step by step

1. Home → **Where are you going?** (or the LocalRide tile). Set the **pickup** and **drop**: type an address (suggestions from RideBooking stops and OpenStreetMap),
   **Use my location**, saved places (Home, Work), recent places, or tap the map.

   ![LocalRide map](images/app-localride.jpg)

2. The app shows the distance and time and a price for **Bike**, **Auto** and **Cab** with how many drivers are nearby. A vehicle type outside its service hours
   shows *Not running now*.

   ![LocalRide prices](images/app-localride-prices.jpg)

3. The **i** button shows **Fare details**: base fare, distance charge, time charge, multiplier (peak or night), booking fee, total, and the city's rate card.

   ![Fare details](images/app-localride-fare-details.jpg)

4. Choose **Cash** or **Online** → **Book ride**. The nearest eligible driver gets the request; if nobody accepts after 5 drivers the ride ends as *No driver*.
5. Track the driver on the map; **Share trip** sends a link (valid 6 hours) showing driver first name, vehicle and live location.
6. When the driver arrives, tell them your **4-digit ride OTP** to start. At the end pay (cash to the driver, or online in the app) and rate the driver.

Cancellation: free while searching and for 2 minutes after a driver accepts; later, the city's cancel fee is added to your next ride; not possible after start.

Website: `/ride`.

![Website LocalRide](images/web-localride.jpg)

# 7. My trips, cancellation and resale

![My trips](images/app-my-trips.jpg)

* **My trips** has tabs **Bus**, **FriendlyRide**, **LocalRide** with status (Confirmed, Cancelled, Completed…).
* **Cancel tickets** (bus): choose passengers; the app shows the refund before you confirm. Refund % follows the operator's tiers, or the platform tiers
  (48 h 90%, 24 h 75%, 12 h 50%, 4 h 25%, under 4 h 0%). If the operator cancels the trip you get 100%.
* **Ticket resale**: list a confirmed, not-boarded ticket for 50 % to 100 % of the fare; a 5 % platform fee applies; a male ticket goes to a male buyer and a female
  ticket to a female buyer; when it sells, your old QR stops working and the buyer gets a new one.
* **Waitlist** on a full bus: when a seat frees up you get an offer and 30 minutes to pay.

Website: `/trips`.

![Website My trips ticket](images/web-trip-bus-ticket.jpg)

# 8. Profile, safety and support

![Profile](images/app-profile.jpg)

Profile: personal information, saved passengers, saved places, payment history, reward points, devices and sessions (sign out other devices), change password,
language (English, తెలుగు, हिन्दी), theme, accent colour, faith-inspired quotes switch, server address (testing), version and **update check**, Safety, Help and support,
About (shows "Developed by isA617"), Log out, Delete account.

![Profile help section](images/app-profile-help.jpg)

* **Safety**: *In danger? Call 112*, **Send SOS** (alerts the safety team and up to 5 trusted contacts with your location; not an emergency service),
  trusted contacts.

  ![Safety and SOS](images/app-sos.jpg)

* **Help and support**: help assistant (chatbot) and **My tickets** (create a ticket, reply, see answers).

  ![Help and support](images/app-support.jpg)

Website account and support: `/account`, `/support`.

![Website account](images/web-account.jpg)

![Website support](images/web-support.jpg)

# 9. Backend and database data flow

```
App / website --JWT--> /api/auth/** (register, login, otp, refresh, logout, password reset)
                       /api/public/** (search, trips, seats, fares, app-config: no login needed)
                       /api/bus/** (hold seats, quote, book, pay, tickets, cancel, resale, waitlist, saved passengers, loyalty)
                       /api/friendlyride/** (search, requests, counter, accept, cancel)
                       /api/localride/** (estimate, book, track, cancel, pay)
                       /api/payments/** (verify; sandbox complete in testing)
                       /api/support/**, /api/sos/**, /api/safety/**, /api/chatbot/ask
Tables: users, user_sessions, otp_codes, bus_bookings, booking_passengers, trip_seats, payments, refunds,
        fr_seat_requests, fr_negotiations, local_rides, ratings, trip_shares, support_tickets, sos_incidents, saved_places, saved_passengers
```

# 10. Permissions and security

* A customer sees only their own bookings, tickets, rides, payments and tickets; another person's booking id returns 404.
* QR codes are visible only to the current ticket holder and contain no personal data.
* Customers get 403 on every admin and operator API, even by typing the address.
* Passwords are stored as BCrypt hashes; the app keeps the refresh token in secure storage; **Log out** ends the session on the server at once.
* Driver phone numbers are never shown in FriendlyRide search; share links show no phone numbers.

# 11. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| `PHONE_NOT_REGISTERED` | No account for the number | Create an account |
| `PHONE_ALREADY_REGISTERED` | Number already has an account | Sign in or reset the password |
| `OTP_INVALID`, `OTP_RESEND_WAIT`, `LOGIN_LOCKED` | Wrong or used code, too soon, too many wrong passwords | Check the code, wait, or use OTP |
| `SEAT_NOT_AVAILABLE`, `BOOKING_EXPIRED` | Seat taken or hold ended | Choose seats again |
| `LADIES_SEAT` | A ladies seat for a male passenger | Choose another seat |
| `TOO_MANY_SEATS` | More than 6 seats | Make two bookings |
| `OFFER_*` (for example `OFFER_EXPIRED`, `OFFER_MIN_AMOUNT`) | Promo code not valid for this booking | Remove or change the code |
| `PAYMENT_PROVIDER_NOT_CONFIGURED` | No real gateway on a Live server | Use cash for LocalRide; online payments need setup |
| `PICKUP_OUTSIDE_SERVICE_AREA` | LocalRide pickup outside the city zone | Choose a point inside the city |
| `OUTSIDE_SERVICE_HOURS` | Vehicle type not running now | Choose another type or time |
| `RIDE_ALREADY_ACTIVE` | You already have a LocalRide in progress | Finish or cancel it first |
| `PRICE_ABOVE_COST_SHARE` | FriendlyRide offer above the cap | Lower your price |
| App shows nothing / cannot connect | Wrong server address or backend not running | Profile → Server address; on the PC run `START-RIDEBOKKING.ps1 -Status` |

# 12. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Registration, sign-in (password, OTP), forgot password, guest browsing | IMPLEMENTED AND TESTED |
| Bus search, seat map, hold, booking, sandbox payment, QR tickets, cancellation, resale, waitlist | IMPLEMENTED AND TESTED |
| Next buses when a day has none | IMPLEMENTED AND TESTED |
| FriendlyRide search, request, negotiation | IMPLEMENTED AND TESTED |
| LocalRide address search, prices, rate card, booking, OTP start, cash, rating, share link | IMPLEMENTED AND TESTED |
| Support tickets, chatbot, SOS, trusted contacts | IMPLEMENTED AND TESTED |
| Return date search | IMPLEMENTED on the website; PENDING in the app |
| Reschedule a bus ticket to another date | PENDING (cancel and book again) |
| Real online payments | BLOCKED: needs a payment gateway merchant account and approval (sandbox only) |
| SMS codes, push notifications | BLOCKED: needs SMS (DLT) and Firebase; codes shown only by the testing server |
| Travel insurance | BLOCKED: needs an authorised partner |
| Wallet | BLOCKED by decision: off until built and approved |
