# 11 – Payment Integration Guide

Simple English. Last updated: 11-Dec-2026.

## 1. Simple idea

The app never touches card numbers. The **payment gateway** (a company like Razorpay) shows its
own secure payment page. Our backend only:

1. creates a **payment order** with an amount,
2. checks the gateway's **proof** (signature) that the money was paid,
3. then confirms the booking or ride.

## 2. Payment methods

UPI, Debit Card, Credit Card, Net Banking, Cash on Ride.
Admin chooses which are shown: setting `payment.methods.enabled`.
**Wallet is switched off** (`payment.wallet.enabled = false`) until it is fully built and approved.

## 3. Testing: the sandbox simulator

In the Testing environment the provider is `SANDBOX_SIMULATOR`.

- No real money moves.
- In the app, the tester sees a **TEST PAYMENT** screen with "Pay (success)" and "Fail payment" buttons.
- Behind it the app calls `POST /api/payments/{ref}/sandbox/complete`.
- The simulator **refuses to start** in production, and that API returns "not found" in production.

## 4. Payment states

| State | Meaning |
|---|---|
| CREATED | Order made, waiting for the customer to pay |
| SUCCESS | Paid and verified |
| FAILED | Payment failed, was cancelled, or took too long (`payment.timeout.minutes`, default 15) |
| PARTIALLY_REFUNDED | Some money returned |
| REFUNDED | All money returned |

## 5. Safety rules (built in)

| Rule | How |
|---|---|
| Same request twice = one payment | Every create call needs an `Idempotency-Key`. A repeat returns the first payment. |
| No double payment for one order | Only one SUCCESS payment per order. Older unpaid attempts are closed. |
| Two confirmations at the same time | The payment row is locked while its state changes. |
| Paid but seat lost (lock expired) | Automatic full refund. |
| Refund more than paid | Not possible: refund is checked against "amount left to refund". |
| Card data | Never sent to or stored by our server. |
| Every refund | Saved in `refunds` and in the audit log with reason and who did it. |

## 6. Refunds

- Automatic: customer cancellation (by refund rules), operator trip cancellation, auto refund when an order cannot be completed.
- Manual: Super Admin → Payments → Refund (amount + reason).
- Cash payments: refund is saved as PENDING; Admin marks it COMPLETED after paying the customer.

## 7. Reconciliation

Admin → Payments → Reconciliation shows, for one day: count and amount per status, refunds
completed, and payments still waiting more than 30 minutes. Compare these with the gateway
dashboard every day.

## 8. Going live with a real gateway (BLOCKED – needs approval)

1. Get a merchant account approved (KYC, business documents).
2. Put keys in the server environment only: `RB_RAZORPAY_KEY_ID`, `RB_RAZORPAY_KEY_SECRET`, `RB_RAZORPAY_WEBHOOK_SECRET`. Never in code or documents.
3. Add a `RazorpayPaymentGateway` class that implements `PaymentGateway` (create order, verify signature, refund) and a webhook endpoint.
4. Test with the gateway's **test keys** first.
5. Then switch `RB_PAYMENT_PROVIDER=RAZORPAY` in production.

Until step 3 is done, production refuses online payments with `PAYMENT_PROVIDER_NOT_CONFIGURED`
(honest failure, no fake success).

## 9. Razorpay ON/OFF switch in Admin

Super Admin > System Configuration > PAYMENT > `payment.razorpay.enabled` (default `false`).

- `false`: customers see cash only, even when Razorpay keys are set. New online payments are refused.
  Payments that were already started still complete through verify/webhook, and refunds still work.
- `true`: customers can pay with Razorpay, but only when the keys are set on the server.
- The keys stay only in the server environment. Admin shows just "Keys configured: Yes/No" and Test/Live mode
  (`GET /api/admin/payments/razorpay-status`).
- DEV: `RB_PAYMENT_PROVIDER` can stay `NONE`; setting `RB_RAZORPAY_KEY_ID` and `RB_RAZORPAY_KEY_SECRET`
  (rzp_test_ keys) is enough, then turn the switch on and off from Admin.
- Production: the switch also applies there, so turn it on after go-live keys are set.
