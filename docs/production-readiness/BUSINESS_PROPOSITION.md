# RideBooking – Business Proposition for a Hyderabad Pilot

Prepared: 13-Dec-2026. Labels used throughout:

* **[Fact – code]** verified in the RideBooking code or live testing database.
* **[Fact – public]** from a public source (link given); still worth re-checking before decisions.
* **[Assumption]** a planning guess to be tested in the pilot. **No market size, market share or revenue figure in this document is a fact.**

## 1. The offer in one sentence

One app and website where people in Hyderabad book an intercity bus seat, share a car ride to another city, or get a bike, auto or cab inside the city –
with verified drivers and operators, upfront prices and Telugu, Hindi and English support.

## 2. What already exists (product facts)

| Service | What is built [Fact – code] |
|---|---|
| BookTheBus | Operator self-registration with admin approval; seat layouts, buses, routes, schedules; seat map with ladies seats; 10-minute holds with frozen price; QR ticket per passenger; boarding scan; cancellation tiers; ticket resale with QR swap; waitlist; offers; loyalty points; operator settlements (10 % commission setting) |
| LocalRide | City fares per vehicle type with peak/night, waiting, minimum and cancellation fees; service areas and hours; nearest-driver matching with 30 s offers; OTP to start; cash or online; ratings; trip share link; SOS; driver subscriptions instead of commission (commission setting 0 %) |
| FriendlyRide | Verified car/cab drivers publish intercity trips; seat price capped at ₹3/km (cost sharing); negotiation up to 6 rounds; passengers pay the driver directly; platform fee 0 |
| Platform | Six roles, city admins, support tickets, chatbot (en/te/hi), SOS with trusted contacts, audit log, admin-controlled settings |

## 3. Target customer segments (Hyderabad)

| Segment | Need | Service | Status |
|---|---|---|---|
| Students and young professionals travelling to home towns in AP/Telangana (e.g. Vijayawada, Guntur, Warangal, Tirupati) on weekends/festivals | Affordable seats, clear boarding points, easy cancellation | BookTheBus, FriendlyRide | [Assumption] |
| Families booking group bus travel | Seat selection, ladies seats, saved passengers | BookTheBus | [Assumption] |
| Daily commuters for short trips (metro last mile, office) | Quick, cheap, predictable price | LocalRide (bike/auto) | [Assumption] |
| Car owners driving intercity with empty seats | Share fuel cost legally (no profit) | FriendlyRide | [Assumption] |
| Small and mid-size private bus operators | Online seat inventory without high fees, boarding control, settlements | Operator portal | [Assumption] |
| Bike/auto/cab drivers | Predictable cost (subscription instead of per-ride commission) | Driver app | [Assumption] |

## 4. Operator and driver onboarding

**Bus operators** [Fact – code for the steps; Assumption for targets]
1. Field visits to 5–10 private operators running Hyderabad routes; demo the operator portal.
2. Operator creates an account → *Register my travels* → Super Admin checks GST, permits and contact → approval.
3. RideBooking staff help set up the first layout, bus, route and schedule (≈ 1–2 hours per operator, assumption).
4. Boarding staff trained on the QR scanner; settlement terms signed (commission %, cycle, bank details offline).
Pilot target [Assumption]: 2–3 operators, 3–6 routes (e.g. Hyderabad–Vijayawada, Hyderabad–Bengaluru, Hyderabad–Tirupati as in test data).

**Drivers**
1. Driver registers in the app, uploads ID, licence, RC, insurance, permit (auto/cab), fitness (cab) – City Admin reviews each document.
2. Vehicle approved separately; trial subscription starts on approval (setting `driver.subscription.auto_trial`).
3. In-person onboarding session: app use, OTP start, safety, cash handling.
Pilot target [Assumption]: 30–50 LocalRide drivers in one or two zones; 10–20 FriendlyRide car owners.

**Regulatory checks before onboarding** [Fact – public, unresolved]: Telangana's position on bike taxis and app aggregators is unclear in 2026 sources
(PRS India lists "no aggregator rules"; a state aggregator policy was reported as in preparation) and a gig-worker welfare levy was reported.
→ Legal advice and Transport Department confirmation are required before LocalRide bike/auto/cab goes live
([PRS India](https://prsindia.in/blog/motor-vehicle-aggregator-guidelines-2025-india)).

## 5. Competitive positioning

Known services exist for each use case – e.g. national bus marketplaces and the state carrier's own booking for buses, ride-hailing apps for bike/auto/cab,
and carpooling apps [Fact – public: these services exist; their size and share are **not** claimed here].

Positioning [Assumption, to be tested]:
* **For operators:** lower commission than large marketplaces, direct settlement reports, boarding control and resale/waitlist tools at no extra cost.
* **For drivers:** flat subscription (test plans ₹99/week, ₹349/month) and 0 % ride commission – drivers keep the fare.
* **For customers:** one app for three trip types, upfront fare breakdown, ladies seats, ticket resale instead of losing money, Telugu-first support, SOS.
* **FriendlyRide:** strict cost-sharing cap and verified drivers – positioned as safe, non-commercial carpooling.

Risk: State bus services may offer free travel to some groups (e.g. women on state buses under a Telangana scheme – [Fact – public, verify current status]);
private-bus demand on some routes may differ from assumptions.

## 6. Revenue streams

| Stream | Mechanism in code | Pilot setting |
|---|---|---|
| Bus commission | `bus.commission.percent` (10) deducted in operator settlements | 8–10 % [Assumption] |
| Resale fee | `bus.resale.fee_percent` (5) on resale price | 5 % |
| Driver subscriptions | `subscription_plans` (test: Bike weekly ₹99, monthly ₹349) | per vehicle type [Assumption] |
| LocalRide commission | `localride.commission_percent` (0) | 0 % during pilot (subscription model) |
| Booking/convenience fee | LocalRide `booking_fee` per city fare | Decision |
| FriendlyRide | `friendlyride.platform_fee` (0) | 0 % (legal review before any fee) |
| Promoted listings for operators | not built | later |
| Corporate travel accounts | corporate accounts and invoices built | later |

### Possible commission models (to decide)

1. **Percentage commission** on bus tickets (simple; operator pays only on sales).
2. **Flat fee per seat** (e.g. ₹X per ticket) – predictable for operators.
3. **Subscription for operators** (monthly fee, 0 % commission) – mirrors the driver model.
4. **Hybrid**: low % + payment gateway cost passed through.
Recommendation [Assumption]: start with a low percentage (8–10 %) for the first operators, review after 3 months with real data.

## 7. Customer acquisition

[Assumptions – to be measured]
* Campus and hostel campaigns near colleges; Telugu social media; referral codes (built: 100 loyalty points per referral after first booking).
* Operator co-marketing: QR posters at operator counters and boarding points.
* First-booking offer (built: offers with first-booking-only rule).
* Driver referral bonus via bonus plans (built).
* Google Play listing in Telugu and English.

## 8. Retention and referral

* Loyalty points (1 % earn, up to 20 % redemption, 365-day expiry) [Fact – code settings].
* Saved passengers and places, recent searches, popular routes [Fact – code].
* Waitlist and resale reduce lost trips [Fact – code].
* Birthday discount feature exists but is off (`bus.birthday.enabled = false`) [Fact – code].
* Monthly measures: repeat booking rate, referral conversion [Assumption – metrics to build in reports].

## 9. Customer support and safety

* Support tickets with categories, chatbot in three languages, Support Admin portal, audit trail [Fact – code].
* SOS with trusted-contact alerts and location; emergency number 112 shown; ride OTP; trip share link without phone numbers; block/report users [Fact – code].
* Pilot staffing [Assumption]: 1 support person (morning–night shifts shared with operations), response target < 2 hours for tickets, immediate call-back for SOS.
* Real SMS for SOS needs DLT templates (blocked until DLT approval).

## 10. Cancellation and refund handling

* Bus: operator tiers or platform tiers (48 h 90 %, 24 h 75 %, 12 h 50 %, 4 h 25 %, < 4 h 0 %); operator cancellation 100 %; partial cancellation per passenger [Fact – code].
* LocalRide: free while searching and 2 minutes after acceptance; later a fee added to the next ride; driver cancellation penalty [Fact – code].
* FriendlyRide: free; passengers pay the driver directly [Fact – code].
* Refunds through the gateway's refund API (when integrated); refund timelines per gateway (typically several working days – to verify) to be shown in the refund policy.

## 11. Unit economics

See REVENUE_AND_UNIT_ECONOMICS.md (illustrative examples with every input labelled).
