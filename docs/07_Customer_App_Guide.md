# Customer App Guide (RideBokking app)

This guide is for people testing the customer side of the **RideBokking** Android app (package `com.ridebokking.test`).
It is a **testing** app. It talks to the testing server only. Payments are simulated. No real money moves.

## 1. Install and connect

1. Install `builds/testing/RideBokking-Test-0.1.0.apk` on an Android phone or emulator (Android 7.0 or newer).
2. On the login screen tap the **server** icon (top right) → **Server address**.
   - Android emulator on the same PC: `http://10.0.2.2:8080` (default).
   - Real phone on the same Wi-Fi: `http://<PC IP address>:8080`.
3. Tap **Save and test**. You should see "Server is reachable".

A yellow **TESTING** ribbon is shown on every screen of this build.

## 2. Log in or register

- Test customers: `9000000020`, `9000000021`, `9000000022`. Password `Test@12345`. OTP `123456`.
- **Register**: enter mobile number → **Send OTP** → the testing server shows the OTP on screen → fill name, password → **Create account**.
- **Log in with OTP**: choose "OTP" on the login screen.
- **Forgot password**: OTP → new password.

## 3. Home

Three services: **BookTheBus**, **FriendlyRide**, **LocalRide**. A red **SOS** button is always on the home tab.

## 4. BookTheBus (bus tickets)

1. Choose **From**, **To**, date and passengers → **Search buses**. Popular routes and recent searches are one tap.
   Test routes: Hyderabad → Vijayawada, Hyderabad → Bengaluru, Vijayawada → Visakhapatnam.
2. Sort (earliest, lowest price, shortest, top rated) and filter (AC, seater, sleeper). Tap a date chip to see other days.
3. Tap a bus → **seat map**. Colours: outline = free, filled = your choice, grey = booked, pink outline = ladies seat, yellow = held by someone else. Up to 6 seats.
   If the bus is full you can **join the waitlist**.
4. **Continue** holds the seats for you (about 10 minutes; the time is shown).
5. Fill each passenger (name, age, gender). A ladies seat needs a female passenger. Choose boarding and dropping points.
   Optional: offer code (e.g. `FIRST10`, `FAMILY`), loyalty points.
6. **See fare** → full breakdown → **Book and pay**.
7. The **Test payment** screen appears. Choose **Simulate successful payment** (or failure to test seat release).
8. The booking opens with one **e-ticket and QR code per passenger**. Show the QR at boarding.

**My trips → Bus**: booking details, **Track bus** (location only if the bus sends GPS), **Cancel tickets** (choose passengers, see the refund first),
**Sell this ticket** (resale, if the operator allows it), **Rate** after the trip. **Ticket resale** market is at the top of the list.

Travel insurance is **not available** (no insurance partner).

## 5. FriendlyRide (carpool to another city)

1. Choose cities, date, seats → **Search**. Test trips: Hyderabad ↔ Vijayawada (driver 9000000033).
2. Open a trip → choose seats → keep the listed price or offer your own (the app shows the maximum allowed) → **Request seats**.
3. **My trips → FriendlyRide**: see the status. If the driver sends a new price you can **Accept**, **Counter offer** or **Cancel**. Tap a request to see the price history.
4. FriendlyRide is free. You pay the driver directly.

## 6. LocalRide (bike / auto / cab in the city)

1. Allow location. Your pickup is set from GPS, or tap **Pickup** and tap the map. Then tap **Drop** and tap the map.
2. **See prices** → BIKE / AUTO / CAB with price, drivers nearby and pickup time. Tap ⓘ for the fare details.
3. Choose **Cash** or **Online** → **Book ride**.
4. The ride screen refreshes every few seconds: driver name, rating, vehicle, distance. Tell the **ride OTP** to the driver.
5. You can cancel before the ride starts (a fee may apply after the free time). **Share trip** gives a link for a trusted person.
6. After the ride: pay online if you chose online, and **Rate driver**.

Note: seeded test drivers count as "nearby" only if their location was updated in the last 2 minutes. Log in as the driver (see the driver guide) and go online first.

## 7. Alerts, help and safety

- **Alerts** tab: messages from the server (push notifications are not set up yet).
- **Help and support**: chat assistant (answers common questions) and support tickets.
- **Safety (SOS)**: add trusted contacts, then **Send SOS** sends your location to the support team and your contacts.
  SOS does not replace the emergency number (112). Response time is not guaranteed.

## 8. Profile and settings

Edit name/email/gender, language (English, తెలుగు, हिन्दी), theme (phone / light / dark), accent colour, server address,
payment history, devices (log out other devices), change password, delete account, About (shows "Developed by Rajkumardunna").
