# Driver module (backend)

Simple guide to the driver side of RideBokking: onboarding, documents, vehicles, online/offline,
subscriptions, earnings ledger, bonuses and settlements. Used by LocalRide and FriendlyRide.

Test run: 11-Dec-2026, `builds/reports/mvn-rides.log`. **23 tests, 0 failures, BUILD SUCCESS**
(DriverIT 4/4, FriendlyRideIT 5/5, LocalRideIT 6/6, FareCalculatorTest 8/8).

Code: `backend/src/main/java/com/ridebokking/driver/` · Database: `db/migration/V3__driver_rides.sql`

---

## 1. Driver onboarding and documents

**Purpose.** A user becomes a driver only after Admin checks their documents.

**How it works.**
1. Driver calls `POST /api/driver/start` with their city. Status = `DRAFT`.
2. Adds vehicles (`BIKE`, `AUTO`, `CAB`, `CAR`). The registration number is cleaned (`ts 09 ua 4321` → `TS09UA4321`) and checked.
3. Uploads documents. Driver documents: `IDENTITY`, `DRIVING_LICENCE`. Vehicle documents: `VEHICLE_RC`, `INSURANCE`, `PERMIT`, `FITNESS`.
   Expiry date is required for all except IDENTITY. Aadhaar is not asked for; any government ID works.
4. `POST /api/driver/submit` → status `PENDING` (needs IDENTITY + DRIVING_LICENCE).
5. Admin reviews each document: APPROVE / REJECT / MORE_INFO (reason required for reject/more-info).
   A new upload of the same type replaces the old one (old status becomes `REPLACED`) — this is the resubmission flow.
6. Admin approves the driver → status `APPROVED` and the user gets the `DRIVER` role. Reject/more-info removes the role.

**Secure upload.** Only JPG, PNG, PDF, checked by the first bytes of the file (not the file name). Size limit `rb.upload.max-bytes`.
Files are saved under a random name in `{rb.upload.dir}/driver-docs`. The stored name is never sent to the app.
Files are only served through the API to the owner or to an admin of that city (`nosniff`, `no-store` headers).

**Status:** COMPLETED (tested by `DriverIT.onboardingDocumentApprovalGrantsDriverRoleButVehicleIsSeparate`).

## 2. Vehicles (separate approval)

**How it works.** Each vehicle is approved on its own. Required documents: RC + insurance for all;
permit for types in `driver.vehicle.permit_required_types` (default AUTO,CAB); fitness for `driver.vehicle.fitness_required_types` (default CAB).
Admin can APPROVE / REJECT / MORE_INFO / SUSPEND. The first approved vehicle becomes the active vehicle.
A driver can be approved while the vehicle is still pending; they cannot go online until the vehicle is approved.

**Status:** COMPLETED (same test checks: driver approved → vehicle still PENDING → going online refused with `VEHICLE_NOT_APPROVED` → vehicle approval refused until its documents are approved → then online works).

## 3. Document expiry alerts and restrictions

Runs every 6 hours (`DriverService.runExpiryCheck`). Warns `driver.doc_expiry_alert_days` (30) days before expiry, marks expired
documents `EXPIRED`, and if `driver.auto_restrict_on_expiry` is true, blocks LocalRide for that driver.
Admin can also suspend / reinstate a driver or block only LocalRide or only FriendlyRide (with reason, audited).

**Status:** IMPLEMENTED (compiled and wired; no automated test yet for the expiry job).

## 4. Online / offline and location

`POST /api/driver/online {online, lat, lng}`. All checks run on the server: driver approved, not restricted, account active,
active vehicle approved and of a LocalRide type, active subscription (if `driver.subscription.required_for_localride`).
`GET /api/driver/online/check` lists the problems. `POST /api/driver/location` updates the position (and records the route of a started ride).
Location older than `driver.location_fresh_seconds` (120) is not used for matching.

**Status:** COMPLETED (DriverIT + LocalRideIT).

## 5. Subscriptions (LocalRide drivers)

- Admin plans per vehicle type (amount, days, trial days). Test plans: weekly + monthly for BIKE/AUTO/CAB, monthly plans have 15 trial days.
- Free trial starts automatically once, when the driver/vehicle is approved (`driver.subscription.auto_trial`).
- Paid renewal: `POST /api/driver/subscription/pay` (online only, purpose `DRIVER_SUBSCRIPTION`, Idempotency-Key header). Activated by the payment callback. Cash is refused.
- Admin can grant FREE_ACCESS / CUSTOM / TRIAL days, or cancel (reason required, audited).
- Hourly job: reminder `driver.subscription.notify_days_before` (3) days before the end; on expiry the driver is taken offline.

**Status:** COMPLETED for trial, admin grant, expiry and the online block (`DriverIT.subscriptionExpiryBlocksGoingOnlineUntilRenewed`).
Online paid renewal is IMPLEMENTED but depends on a payment provider: no provider is configured, so it returns `PAYMENT_PROVIDER_NOT_CONFIGURED`.

## 6. Earnings ledger, bonuses, settlements

- Ledger entry types: `RIDE_EARNING`, `CASH_COLLECTED` (minus: cash already with the driver), `COMMISSION` (only if `localride.commission_percent` > 0; default 0),
  `CANCELLATION_COMPENSATION`, `DRIVER_CANCEL_PENALTY`, `SUBSCRIPTION` (not settled), `BONUS`, `ADJUSTMENT` (Super Admin, reason required).
- `GET /api/driver/earnings?period=DAILY|WEEKLY|MONTHLY`.
- Bonus plans: ride target + amount + minimum rating + dates, per vehicle type (and city). Admin evaluates, then approves/rejects each driver; approved bonus becomes a ledger entry and is marked PAID when its settlement completes.
- Settlements: each driver picks DAILY / WEEKLY / MONTHLY. Job runs at `settlement.process_hour` (10, India time); weekly on `settlement.weekly_day`; monthly on `settlement.monthly_day`.
  Only a positive balance creates a settlement. Admin moves it PENDING → PROCESSING → COMPLETED (bank reference) or FAILED (reason). FAILED releases the entries for the next run.
  Actual bank payout is manual (no payout provider is connected).

**Status:** Settlements COMPLETED (`DriverIT.settlementGenerationAndStatusUpdate`: 500 net from 3 entries, no double pay, negative balance skipped, FAILED → paid next run, COMPLETED).
Bonuses IMPLEMENTED (no automated test yet). Automatic bank payout BLOCKED: needs a payout provider and approval.

## 7. City Admin limits

City Admin sees and changes only drivers, vehicles, documents, bonuses and settlements of their cities (`AdminScope`).

**Status:** COMPLETED (`DriverIT.cityAdminSeesOnlyDriversOfTheirCities`: HYD admin gets 403 for a VJA driver and the list has no VJA drivers).

---

## APIs

Driver (`/api/driver`): `POST /start`, `GET /profile`, `GET|POST /vehicles`, `PUT /active-vehicle`, `POST /documents` (multipart), `GET /documents/{id}/file`,
`POST /submit`, `PUT /settlement-cycle`, `POST /online`, `GET /online/check`, `POST /location`, `GET /subscription`, `POST /subscription/pay`, `GET /earnings`, `GET /bonuses`.

Admin (`/api/admin`): `GET /drivers`, `GET /drivers/{id}`, `POST /drivers/{id}/review`, `POST /drivers/documents/{id}/review`, `GET /drivers/documents/{id}/file`,
`GET /drivers/documents/pending`, `POST /drivers/{id}/suspend|reinstate|restrictions|ledger-adjustment`, `GET /drivers/{id}/earnings`,
`GET /vehicles`, `GET /vehicles/{id}`, `POST /vehicles/{id}/review`, `GET|POST /subscriptions/plans`, `PUT /subscriptions/plans/{id}`, `GET /subscriptions`,
`GET /subscriptions/driver/{id}`, `POST /subscriptions/grant`, `POST /subscriptions/{id}/cancel`, `GET|POST /bonuses/plans`, `PUT /bonuses/plans/{id}`,
`POST /bonuses/plans/{id}/evaluate`, `GET /bonuses/plans/{id}/drivers`, `POST /bonuses/{id}/approve|reject`, `GET /settlements`, `POST /settlements/run`, `POST /settlements/{id}/status`.

## Admin settings (table `system_settings`)

`driver.location_fresh_seconds`, `driver.subscription.required_for_localride`, `driver.subscription.auto_trial`, `driver.subscription.notify_days_before`,
`driver.doc_expiry_alert_days`, `driver.auto_restrict_on_expiry`, `driver.vehicle.permit_required_types`, `driver.vehicle.fitness_required_types`,
`settlement.process_hour`, `settlement.weekly_day`, `settlement.monthly_day`.

## Test data (testing profile only, `RideTestDataSeeder`)

| Phone | Role | State |
|---|---|---|
| 9000000030 | Bike driver | Approved, bike TS09TB0030, online near Hyderabad centre, 15-day trial |
| 9000000031 | Auto driver | Approved, auto TS09TA0031, online, trial |
| 9000000032 | Cab driver | Approved, cab TS09TC0032, online, trial |
| 9000000033 | Carpool driver | Approved, car TS09TK0033, 3 FriendlyRide trips (HYD↔VJA, next days) |
| 9000000034 | New driver | PENDING, documents SUBMITTED, auto not approved — use it to test the Admin review |

Password `Test@12345` (OTP 123456). Documents are small placeholder PDFs marked "TEST DOCUMENT".

## Limitations

- Seeded drivers are "online" from the seed time, but their location counts as fresh for only 120 seconds. For manual ride tests, open the driver app (or call `POST /api/driver/location`) so the driver is matched.
- No automated tests yet for: document expiry job, bonus evaluation, subscription reminder message.
