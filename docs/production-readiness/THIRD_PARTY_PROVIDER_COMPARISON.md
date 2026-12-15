# RideBooking – Third-Party Provider Comparison and Cost Checklist

Checked: 13-Dec-2026 from public web sources (mostly third-party comparisons; marked **to verify** where the provider's own page was not confirmed).
**No account was created and no provider was contacted.** UAT keeps sandbox/test modes. Real SMS and real payment collection stay off until the owner
approves and the business setup (company, GSTIN, bank, KYC, DLT) is complete.

## 1. What the code needs from each provider

| Need | Code today | Adapter to build |
|---|---|---|
| SMS OTP | `ChannelSender` interface; only `LogSenders`; OTP text fixed in `AuthService` | `SmsSender` for the chosen provider (HTTP API, DLT template id, sender id), no message text in logs |
| Email | `ChannelSender` (log only) | SES (or SMTP) sender |
| Push | `ChannelSender` (log only), no FCM in the app | FCM server sender + `firebase_messaging` in the app |
| Payments | `PaymentGateway` interface (`create`, `verify`, `refund`); sandbox only | Gateway adapter + webhook endpoint with signature verification |
| Map tiles | OSM public tiles in app and website | Tile URL + key from configuration |
| Address search | Own stops + Nominatim (testing) via `PlaceService` | Provider client behind the same service, cached |
| Routing | none (straight line × 1.3) | Optional routing client for distance/ETA |

## 2. Transactional SMS OTP (India)

| Provider | Indicative OTP price | Notes | Source |
|---|---|---|---|
| MSG91 | ≈ ₹0.13–0.15 per SMS | India-focused, OTP API, DLT support | [SignOps](https://signops.dev/blog/sms-otp-cost-india/) |
| Gupshup | ≈ ₹0.17 per OTP | Large Indian CPaaS | [CodingClave](https://codingclave.com/blog/gupshup-sms-pricing-india-2026) |
| Kaleyra | ≈ ₹0.18 | Enterprise focus | SignOps |
| Twilio (India) | conflicting figures (₹0.45 vs ≈ $0.11/SMS) | Global; usually costlier for India | SignOps (to verify) |
| Market range | ₹0.10–0.35 per transactional/OTP SMS | Plus ≈ ₹0.025 DLT scrubbing charge per SMS if not bundled | [Message Central](https://www.messagecentral.com/en-in/blog/a2p-sms-pricing-india), [helo.ai](https://helo.ai/resources/blog/sms-api-pricing-in-india) |

**Recommendation:** shortlist MSG91 and Gupshup; ask both for an all-in written quote (including DLT scrubbing, GST, and delivery reports).

### DLT registration checklist (TRAI rules)

1. Register the **principal entity** (company) on one operator DLT portal (Jio, Airtel, Vi, BSNL); fee ≈ ₹5,900 one-time (some waive) – to verify.
2. Register **sender IDs (headers)**, e.g. a 6-character header like `RDBKNG` (approval needed; name is a decision).
3. Register **content templates**, category *Service Implicit* / OTP. Template must match the code exactly, with variables:
   * `Your RideBooking OTP is {#var#}. Valid for {#var#} minutes. Do not share it.` (current text in `AuthService.java`)
   * Booking confirmation, cancellation/refund, SOS alert to trusted contacts (current templates in `notification_templates`, adapted to DLT format).
4. Link the provider (telemarketer) to the entity on the DLT portal (consent/chain binding as the operator requires).
5. Test in UAT with an allowlist of tester numbers only.
6. Monitor monthly spend; keep the existing limits (5 OTP/hour/phone, 30 s resend) and add an Nginx limit to reduce SMS pumping.

## 3. Email notifications

| Option | Cost | Notes |
|---|---|---|
| Amazon SES (Mumbai) | low per-thousand pricing; free tier rules change – to verify | Same AWS account, DKIM/SPF on the domain, start in sandbox |
| Zoho ZeptoMail / others | prepaid credits | Indian billing |
| Gmail/SMTP of a mailbox | ₹0 | Not suitable for production volume |

Email is optional for pilot day one (OTP is by SMS). Recommended: SES after the domain exists.

## 4. Maps, address search and routing

| Provider | Free allowance | Paid | Notes | Source |
|---|---|---|---|---|
| Google Maps Platform | Since Mar-2025: per-SKU free caps (10,000 Essentials, 5,000 Pro, 1,000 Enterprise events/month); India prices cut in Aug-2024 | e.g. Routes Essentials ≈ $5 per 1,000 after the cap (to verify for India) | Best data quality; budget alerts essential | [Google pricing overview](https://developers.google.com/maps/billing-and-pricing/overview), [9to5Google](https://9to5google.com/2024/12/09/google-maps-platform-usage-limits/) |
| Ola Maps (Krutrim) | Announced large free tiers (millions of calls/month, terms changed over time) | "≈ 50 % of Google" for larger volumes | India-only; confirm current terms and SLA | [Ola Krutrim](https://tech.olakrutrim.com/ola-maps-made-for-india-priced-for-india/), [Inc42](https://inc42.com/buzz/after-google-maps-cuts-prices-ola-maps-announces-new-pricing-structure-to-woo-developers/) |
| Self-hosted OSM (tiles + Nominatim + OSRM) | ₹0 licence | Needs its own server (more RAM than the budget allows for India-wide data) | Full control, ops burden | – |
| MapTiler / Stadia / similar tile providers | small free tiers | per-tile pricing | Tiles only | to verify |

**Recommendation for the pilot:** one commercial provider with a free tier for tiles + autocomplete + routing (Google or Ola Maps), keys restricted by
Android package/SHA-1 and website referrer, daily quotas and budget alerts. Keep RideBooking's own stop search first (it is free) and cache results.

## 5. Payment gateway

| Gateway | Standard domestic rate (indicative) | UPI | Setup fee | Source |
|---|---|---|---|---|
| Razorpay | 2 % + GST | Zero MDR, but platform fee on standard plan (per comparison) | none | [AppAdvisor](https://appadvisor.in/blogs/upi-payment-gateway-charges-mdr-india), [Unlimit](https://www.unlimit.com/blog/payments/best-payment-gateways-in-india-top-5-in-2026/) |
| Cashfree | 1.95 % + GST | as per regulation | none | same |
| PhonePe PG | 1.99 % | varies | to verify | same |
| PayU | ≈ 2 % | | none | same |

Notes: a 0.4 % MDR on large person-to-merchant UPI payments was reported as either effective or proposed in 2026 – **conflicting sources, to verify**.
Launch offers (e.g. 0 % for the first 90 days) exist – to verify at sign-up.

**Requirements for any gateway:** company KYC, bank account, website with privacy/terms/refund/contact pages, test-mode keys for UAT,
webhook signature verification, refunds API, settlement reports for reconciliation. Marketplace payouts to drivers/operators (Route/Split) require extra KYC –
not needed for the pilot because settlements are manual (bank transfer by staff).

**Recommendation:** Razorpay or Cashfree (both have test modes, webhooks, refunds API, Flutter/web checkout). Decide after written quotes.

## 6. Push notifications

| Option | Cost | Notes |
|---|---|---|
| Firebase Cloud Messaging | ₹0 | Needs a Firebase project per environment (UAT, PROD), `google-services.json` per app id; Data Safety disclosure |

Needed mainly for ride offers when the driver app is in the background. Not required for pilot day one if drivers keep the app open (current behaviour).

## 7. Cost checklist before approval

- [ ] Written SMS quote (per-SMS all-in, DLT charges, GST, minimum top-up)
- [ ] DLT entity, header and template fees on the chosen operator portal
- [ ] Gateway pricing page screenshot/quote for cards, UPI, net banking, refunds, settlement time
- [ ] Map provider free-tier terms in writing + budget alert configured
- [ ] SES pricing in Mumbai and sending limits
- [ ] FCM: confirm no cost
- [ ] All prices recorded with date in MONTHLY_COST_ESTIMATE.md
