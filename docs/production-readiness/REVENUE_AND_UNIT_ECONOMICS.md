# RideBooking – Revenue and Unit Economics (illustrative)

Prepared: 13-Dec-2026. **Every number is an example built from stated inputs. None is a forecast or a guarantee.**
Inputs from the code are marked [code]; market prices [public]; everything else [assumption]. GST treatment must be confirmed by a chartered accountant.

## 1. Inputs

| Input | Value | Source |
|---|---|---|
| Bus commission | 10 % of ticket fare | [code] `bus.commission.percent` |
| Example bus fare | ₹650 (Hyderabad → Vijayawada 07:00 trip base fare) | [code] test data `BusTestDataSeeder` |
| Gateway fee | 2 % of amount + 18 % GST on the fee | [public] standard plans (see provider comparison) |
| SMS per booking | 2 SMS (OTP + confirmation) × ₹0.20 | [public range, assumption] |
| GST on RideBooking's commission | 18 % (payable to government if RideBooking is GST-registered) | [assumption – confirm with CA] |
| Driver subscription | ₹349/month (Bike monthly test plan) | [code] test plan |
| LocalRide commission | 0 % | [code] |
| LocalRide booking fee | `booking_fee` column per city fare (amount is an admin setting) | [code] `V3__driver_rides.sql` |
| Monthly fixed tech cost | ≈ ₹10,122 | MONTHLY_COST_ESTIMATE.md |

## 2. Bus ticket (one seat, online payment)

| Line | ₹ |
|---|---|
| Ticket price paid by customer | 650.00 |
| Gateway fee 2 % | −13.00 |
| GST on gateway fee 18 % | −2.34 |
| Commission to RideBooking (10 % of 650) | 65.00 |
| Operator receives in settlement (650 − 65.00) | 585.00 |
| RideBooking gross margin before tax: 65.00 − 13.00 − 2.34 − 0.40 (SMS) | **49.26** |
| If commission is treated as including 18 % GST: net commission 65.00 / 1.18 = 55.08 → margin | ≈ 39.34 |

Who bears the gateway fee is a commercial decision (RideBooking, operator, or a customer convenience fee) – shown here borne by RideBooking.

**Break-even on fixed tech cost (assumption-based):** ₹10,122 / ₹39–49 per seat ≈ **205–257 online seats per month** (≈ 7–9 seats a day).
This ignores staff, marketing, legal and support costs.

## 3. Cancellation example

Customer cancels 30 h before departure under platform tiers → 75 % refund = ₹487.50 back; ₹162.50 retained.
Split of the retained amount between operator and RideBooking is a contract decision (today settlements use sales − commission − refunds).
Gateway fees on the original payment are usually **not** returned by gateways on refund [assumption – confirm], so cancellations cost ≈ ₹15.34 each.

## 4. LocalRide (subscription model)

| Line | ₹ |
|---|---|
| Example AUTO fare | ₹200 [assumption] |
| Driver keeps (commission 0 %) | full fare, except a booking fee if the platform keeps it (decision) |
| RideBooking per ride | booking fee, if kept by the platform (decision) |
| Online payment cost if paid online | 2 % + GST ≈ ₹4.72 |
| Driver subscription per month | ₹349 |

Example [assumption]: 40 subscribed drivers × ₹349 = ₹13,960/month subscriptions (before GST), plus booking fees if retained.
Cash rides have no gateway cost; online rides cost ≈ 2.36 % of fare.

## 5. FriendlyRide

No platform revenue by design (`friendlyride.platform_fee` = 0). Costs: SMS for OTP and support time. Purpose: acquisition and retention.

## 6. Metrics to collect in the pilot (to replace assumptions)

* Online seats sold per operator per week; average fare; cancellation rate; refund amounts.
* Share of UPI vs cards (gateway cost); share of cash vs online on LocalRide.
* Drivers active per day; rides per driver; subscription renewals.
* Customer acquisition cost per channel; repeat rate after 30 days; referral conversion.
* Support tickets per 100 bookings; SOS incidents (target: handled within minutes).

Reports and CSV exports already exist for bookings, rides, payments and settlements (admin Reports, operator Analytics).
