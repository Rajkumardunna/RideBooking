# Driver App Guide (RideBokking Test app)

Drivers use the same app as customers. Turn on **Profile → Driver mode**. The bottom bar then shows **Drive**.
This is the **testing** app: payments are simulated and test accounts are used.

## 1. Test driver accounts (password `Test@12345`, OTP `123456`)

| Phone | What it is |
|---|---|
| 9000000030 | Approved bike driver |
| 9000000031 | Approved auto driver |
| 9000000032 | Approved cab driver |
| 9000000033 | Approved car driver with FriendlyRide trips |
| 9000000034 | New driver, waiting for Admin review |

## 2. Becoming a driver

1. **Driver mode → Start registration**: choose your city.
2. **Add vehicle**: type (bike, auto, cab, car), registration number, make, model, colour, seats.
3. **Upload documents** (photo from camera or gallery, JPG/PNG):
   - You: identity proof, driving licence.
   - Vehicle: RC and insurance (permit for auto/cab, fitness for cab).
   - Expiry date is needed for all except identity proof.
4. **Submit for review**. The status card explains what happens next. If Admin asks for more information, read the note, upload again and submit.
5. Each vehicle is approved separately. You can go online only with an approved vehicle.

## 3. Going online (LocalRide)

1. On **Drive**, switch **You are online** on. Location permission is needed.
2. If you cannot go online, the app lists the reasons from the server (documents, vehicle, subscription…).
3. While online the app sends your location every 20 seconds and checks for requests every 3 seconds. Keep the app open.
4. A **new ride request** card shows fare, distance to pickup, trip distance, payment type and a **countdown**. **Accept** or **Reject** before it ends.
5. Ride steps: **I have arrived** → ask the customer for the **ride OTP** → **Start ride** → **Complete ride**.
   For cash rides, confirm **Cash collected**. Then rate the customer.
6. Cancelling after accepting may give a penalty.

## 4. FriendlyRide trips (car / cab)

**Menu → My FriendlyRide trips → New trip**: vehicle, from/to city and points, departure time, seats, price per seat (cost sharing only; the server limits the price).
Open a trip to see **seat requests**: Accept, Counter offer or Reject. Start and complete the trip, then rate passengers. Passengers pay you directly.

## 5. Money

- **Earnings**: daily / weekly / monthly totals, ledger entries and settlements. Bank payout is done by the team (automatic payout is not connected).
- **Subscription**: active plan and plans for your vehicle type. Paying opens the **Test payment** screen in this build.
- **Bonuses**: progress towards ride targets.
- **Settlement cycle**: daily, weekly or monthly.

## 6. Safety and help

The SOS button and Help and support (chat assistant, tickets) work the same as in the customer app.
