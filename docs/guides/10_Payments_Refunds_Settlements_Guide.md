---
title: Payments, Refunds and Settlements Guide
subtitle: How money is recorded, refunded and settled with drivers and bus operators (sandbox only)
guide: 10
---

# 1. Purpose and who uses it

This guide explains every money movement in RideBokking: customer payments, refunds, driver earnings and settlements, operator settlements,
subscriptions and bonuses. **No real money moves in this project.** Testing uses the built-in `SANDBOX_SIMULATOR`, which refuses to start outside the testing
environment. Real gateways, payouts and the wallet are BLOCKED until accounts are opened and approved.

| Who | Where | Role needed |
|---|---|---|
| Customer | App and website: pay, see payment history and refunds | `CUSTOMER` |
| Super Admin | Admin portal → Payments & Refunds, Settlements, Subscriptions, Bonuses | `SUPER_ADMIN` (only role that starts refunds and runs settlements) |
| Support Admin | Admin portal → Payments & Refunds (view, reconciliation) | `SUPPORT_ADMIN` |
| City Admin | Settlements, Subscriptions (view), Bonuses (create, evaluate) | `CITY_ADMIN` |
| Driver | App → Earnings, Settlement cycle, Subscription | `DRIVER` |
| Bus operator | Operator portal → Settlements | `OPERATOR` (owner or manager) |

# 2. Payment methods and settings

| Setting | Value (testing) | Meaning |
|---|---|---|
| `payment.methods.enabled` | UPI, DEBIT_CARD, CREDIT_CARD, NET_BANKING, CASH | Methods shown to customers (CASH only for LocalRide) |
| `payment.timeout.minutes` | 15 | An unpaid online payment becomes FAILED and held seats are released |
| `payment.wallet.enabled` | false | Wallet is off; a WALLET payment is refused |
| `rb.payment.provider` (server file) | SANDBOX_SIMULATOR | The only provider; allowed only in the testing profile |

# 3. Payment lifecycle

```
CREATED ──verify(provider id + signature OK)──> SUCCESS ──refund part──> PARTIALLY_REFUNDED ──refund rest──> REFUNDED
   │                                                 └─refund all─────────────────────────────────────────> REFUNDED
   ├─customer cancels / verification fails / 15 min timeout ──> FAILED
   └─(cash, LocalRide) driver taps Cash collected ──> SUCCESS
```

* Every online payment needs an `Idempotency-Key` header: pressing Pay twice gives the same payment, never two (`IDEMPOTENCY_KEY_REQUIRED`, `IDEMPOTENCY_KEY_REUSED`).
* The amount always comes from the server (booking total or ride fare), never from the app.
* Success requires the provider's proof. In the sandbox the proof is a `sbx_pay_` id with the fixed signature `SANDBOX-OK`, which the
  **Test payment** screen sends when you choose success.
* Purposes: BUS_BOOKING, LOCAL_RIDE, SUBSCRIPTION, RESALE. A late success for a booking whose seats were already released is refunded automatically.

APIs: `GET /api/payments/methods`, `GET /api/payments` (own history), `GET /api/payments/{ref}`, `POST /api/payments/{ref}/verify`,
`POST /api/payments/{ref}/cancel`, `POST /api/payments/{ref}/sandbox/complete` (testing only).

# 4. Refunds

| Where it comes from | Amount |
|---|---|
| Customer cancels bus tickets | Tier % of the cancelled passengers' fares (operator tiers or platform 48 h 90 %, 24 h 75 %, 12 h 50 %, 4 h 25 %, under 4 h 0 %) |
| Operator or admin cancels a trip | 100 % |
| Admin cancels a booking (Super or Support Admin) | Any % with a reason |
| Super Admin refund in Payments & Refunds | Any amount up to what is left, with a reason |
| Late payment after seats were released | Full amount, automatic |

Rules (from `PaymentService.refund`):

* Only SUCCESS or PARTIALLY_REFUNDED payments (`NOT_REFUNDABLE`); reason required (`REASON_REQUIRED`); more than zero (`INVALID_AMOUNT`);
  never more than what is left (`REFUND_TOO_HIGH`). The payment row is locked during the refund.
* Online payments are refunded through the provider → refund COMPLETED. **Cash** payments are recorded as PENDING and paid by staff; a Super Admin then presses
  **Mark paid** (`POST /api/admin/payments/refunds/{id}/complete`). A FAILED refund can also be completed manually.
* Every refund gets a reference (`RFD…`) and an audit entry (`REFUND_COMPLETED`, `REFUND_PENDING`, `REFUND_FAILED`, `REFUND_MANUAL_COMPLETE`).

**Example (website, test account 9000000020):** a 2-seat booking of ₹1,698 that was cancelled shows payment *Partially refunded* and *Refunded ₹1,528.20* (90 % under the platform tiers).

![Customer ticket page with refund](images/web-trip-bus-ticket.jpg)

# 5. Admin screens

![Payments and refunds](images/super-payments.jpg)

**Payments & Refunds**: filter by status, purpose, method, dates; **Details** shows the payment and its refunds; **Refund** → **Refund now** (Super Admin; amount and reason);
**Refunds** tab with **Mark paid** for pending cash refunds; **Reconciliation** for a date range: count and amount by method and status, refunds, provider.
Support Admins see the same lists without the buttons (403 on the actions).

# 6. Driver money: ledger, subscriptions, bonuses, settlements

![Driver earnings](images/app-driver-earnings.jpg)

* **Ledger** (`driver_ledger`): RIDE_EARNING (+fare), CASH_COLLECTED (−fare), COMMISSION (`localride.commission_percent` = 0), CANCELLATION_COMPENSATION (+),
  DRIVER_CANCEL_PENALTY (−), SUBSCRIPTION, BONUS (+), ADJUSTMENT (Super Admin only, reason required).
* **Subscriptions** (`subscription_plans`, `driver_subscriptions`): automatic one-time trial on approval (`driver.subscription.auto_trial`), reminder
  `driver.subscription.notify_days_before` (3) days before the end, online renewal only. Super Admin can grant days (TRIAL, FREE_ACCESS, CUSTOM) or cancel, with a reason.

  ![Subscriptions admin](images/super-subscriptions.jpg)

* **Bonuses**: plan (vehicle type, city, ride target, amount, minimum rating, dates) → **Evaluate** creates PENDING bonuses for drivers who met it →
  Super Admin **Approve** (adds a BONUS ledger entry) or **Reject**.

  ![Bonuses admin](images/super-bonuses.jpg)

* **Settlements** (`settlements`): each driver's cycle is DAILY, WEEKLY (`settlement.weekly_day` MONDAY) or MONTHLY (`settlement.monthly_day` 1), created at
  `settlement.process_hour` (10:00 India time) when the balance is positive. Status PENDING → PROCESSING → COMPLETED (bank reference) or FAILED (amount carried to the
  next run). **Run settlement now** and **Update** (status, bank reference or failure reason) are Super Admin only.

  ![Settlements admin](images/super-settlements.jpg)

# 7. Operator settlements

Super Admin → Settlements → **Bus operators** → **Create settlement** for an operator and period: ticket sales − commission (`bus.commission.percent` 10 %) − refunds = net payable.
Status changes as for drivers. Operators see their own settlements in the portal.

![Operator settlements](images/operator-settlements.jpg)

**Worked example:** sales ₹20,000, refunds ₹1,500 → commission ₹2,000 → net payable 20,000 − 2,000 − 1,500 = ₹16,500.

# 8. Data flow

```
Booking/ride/subscription ─> PaymentService.create ─> payments (CREATED, idempotency key)
App test screen ─> /api/payments/{ref}/sandbox/complete ─> verify ─> SUCCESS ─> PaymentHandler for the purpose
      (bus: booking CONFIRMED + tickets; localride: ride paid + ledger; subscription: plan active; resale: ticket moved)
Cancellations ─> refunds + payments.refunded_amount ─> audit_logs
Rides ─> driver_ledger ─> settlements (job at 10:00)          Bus ─> operator_settlements (Super Admin)
```

# 9. Permissions and security

* Customers see only their own payments; the payment reference alone does not give access to someone else's payment.
* Refund, refund completion, ledger adjustments, subscription grants, bonus approvals and settlement changes are Super Admin only and audited.
* No card, UPI or bank details are stored or typed anywhere in RideBokking.
* The sandbox cannot run in the production profile (the server refuses to start).

# 10. Common errors and troubleshooting

| Code | Meaning |
|---|---|
| `PAYMENT_PROVIDER_NOT_CONFIGURED` | No provider (production without a gateway) |
| `PAYMENT_METHOD_DISABLED` | Method not in `payment.methods.enabled`, or WALLET |
| `PAYMENT_NOT_PENDING`, `ALREADY_PAID` | Payment already finished |
| `PAYMENT_VERIFICATION_FAILED` | Wrong proof; nothing is confirmed |
| `NOT_CASH` | Cash collected on an online payment |
| `NOT_REFUNDABLE`, `REFUND_TOO_HIGH`, `REASON_REQUIRED`, `REFUND_NOT_PENDING` | Refund rules |
| `PAYMENT_METHOD_DISABLED` (subscriptions) | Subscriptions are paid online; cash is refused |

# 11. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Sandbox payments with idempotency, verification, timeout, late-payment refund | IMPLEMENTED AND TESTED (`BusBookingIT`, `LocalRideIT`, `DriverIT`, end-to-end script) |
| Refunds full and partial, manual completion of cash refunds, reconciliation | IMPLEMENTED AND TESTED |
| Driver ledger, settlements, subscriptions | IMPLEMENTED AND TESTED (`DriverIT`, `LocalRideIT`) |
| Bonuses, operator settlements | IMPLEMENTED (bonus evaluation has no automated test) |
| Real payment gateway (Razorpay, Cashfree, PhonePe or similar) | BLOCKED: needs a merchant account, KYC and your approval; only an adapter class is needed |
| Bank payouts to drivers, operators and resale sellers | BLOCKED: needs a payout provider; staff transfer manually and enter the reference |
| Wallet | BLOCKED by decision (needs RBI rules review) |
| GST invoices for customers | PENDING (corporate invoices exist) |
