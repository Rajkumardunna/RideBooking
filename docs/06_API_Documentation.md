# 06 – API Documentation

Simple English. **Generated from the source code** by `scripts/docs-pdf/api-doc.js` on 2026-12-11.
Run it again after changing a controller.

## 1. Basics

- Base address (testing): `http://<server>:8080`. All data is JSON.
- Log in with `POST /api/auth/login` → you get `accessToken` and `refreshToken`.
- Send `Authorization: Bearer <accessToken>` on every other call. When it expires (60 min), call `POST /api/auth/refresh`.
- Payment-creating calls need an `Idempotency-Key` header (any unique text, max 80 characters). Sending the same key again returns the same payment.
- Errors always look like: `{"code":"SEAT_NOT_AVAILABLE","message":"...","details":{...}}`. Apps show text by `code`.
- Paths under `/api/public/**` need no login. `/api/admin/**` needs an admin role, `/api/operator/**` an operator role.
  "Access" below shows extra role rules written on the method; ownership checks (your own booking, your own operator) are also done inside the services.

Total endpoints: **293** in **24** controllers.

## 2. Endpoints by controller

### AdminSystemController
File: `backend/src/main/java/com/ridebokking/admin/AdminSystemController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/settings` | logged-in / see path rule | settings |
| PUT | `/api/admin/settings/{key}` | SUPER_ADMIN | update |
| GET | `/api/admin/audit-logs` | SUPER_ADMIN, SUPPORT_ADMIN | auditLogs |
| GET | `/api/admin/notification-templates` | logged-in / see path rule | templates |
| POST | `/api/admin/notification-templates` | SUPER_ADMIN | createTemplate |
| PUT | `/api/admin/notification-templates/{id}` | SUPER_ADMIN | updateTemplate |
| GET | `/api/admin/notifications` | logged-in / see path rule | Delivery tracking: every notification with channel, provider and status. |

### AdminUserController
File: `backend/src/main/java/com/ridebokking/admin/AdminUserController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/users` | SUPER_ADMIN, SUPPORT_ADMIN, CITY_ADMIN | search |
| GET | `/api/admin/users/{id}` | SUPER_ADMIN, SUPPORT_ADMIN, CITY_ADMIN | get |
| POST | `/api/admin/users/{id}/suspend` | SUPER_ADMIN, SUPPORT_ADMIN | suspend |
| POST | `/api/admin/users/{id}/reactivate` | SUPER_ADMIN, SUPPORT_ADMIN | reactivate |
| PUT | `/api/admin/users/{id}/roles` | SUPER_ADMIN | Role and permission management. Only Super Admin. DRIVER/OPERATOR come from their approval flows. |
| POST | `/api/admin/users/{id}/phone/send-otp` | SUPER_ADMIN | Change mobile step 1: `{newPhone}`; OTP (purpose CHANGE_PHONE) to the new number; 409 PHONE_ALREADY_REGISTERED if taken |
| PUT | `/api/admin/users/{id}/phone` | SUPER_ADMIN | Change mobile step 2: `{newPhone, otp, reason, currentPassword?}` (password only for your own account); revokes all sessions; audit USER_PHONE_CHANGED |
| GET | `/api/admin/users/stats` | logged-in / see path rule | stats |

### AdminDashboardController
File: `backend/src/main/java/com/ridebokking/appconfig/AdminDashboardController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/dashboard/summary` | logged-in / see path rule | summary |

### AppConfigController
File: `backend/src/main/java/com/ridebokking/appconfig/AppConfigController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/public/app-config` | logged-in / see path rule | config |

### AuthController
File: `backend/src/main/java/com/ridebokking/auth/AuthController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/auth/otp/send` | logged-in / see path rule | sendOtp |
| POST | `/api/auth/register` | logged-in / see path rule | register |
| POST | `/api/auth/login` | logged-in / see path rule | login |
| POST | `/api/auth/login/otp` | logged-in / see path rule | loginOtp |
| POST | `/api/auth/refresh` | logged-in / see path rule | refresh |
| POST | `/api/auth/password/reset` | logged-in / see path rule | reset |
| POST | `/api/auth/logout` | logged-in / see path rule | Logout needs a valid token; it is under /api/auth so it is listed with the other auth calls. |

### BusAdminController
File: `backend/src/main/java/com/ridebokking/bus/web/BusAdminController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/bus/operators` | logged-in / see path rule | operators. City-limited admins see only operators whose base city is theirs. |
| GET | `/api/admin/bus/operators/{id}/staff` | logged-in / see path rule | operatorStaff |
| POST | `/api/admin/bus/operators/{id}/status` | SUPER_ADMIN, CITY_ADMIN | operatorStatus. City Admin: approve/reject operators of their cities only; suspend/reinstate is Super Admin only. |
| PUT | `/api/admin/bus/operators/{id}/city` | SUPER_ADMIN | Set an operator's base city (`cityId`, `reason`). |
| GET | `/api/admin/bus/operators/approval-policy` | admins | `{cityAdminCanApprove}` from setting `bus.operator_approval.city_admin` (Super Admin, System Configuration > BUS; default on). Off: City Admin cannot approve/reject. |
| GET | `/api/admin/bus/offers` | logged-in / see path rule | offers |
| POST | `/api/admin/bus/offers` | SUPER_ADMIN | createOffer |
| PUT | `/api/admin/bus/offers/{id}` | SUPER_ADMIN | updateOffer |
| GET | `/api/admin/bus/pricing-rules` | logged-in / see path rule | pricingRules |
| POST | `/api/admin/bus/pricing-rules` | SUPER_ADMIN | addRule |
| PUT | `/api/admin/bus/pricing-rules/{id}` | SUPER_ADMIN | updateRule |
| GET | `/api/admin/bus/cancellation-policy` | logged-in / see path rule | policy |
| PUT | `/api/admin/bus/cancellation-policy` | SUPER_ADMIN | setPolicy |
| GET | `/api/admin/bus/bookings` | logged-in / see path rule | bookings |
| GET | `/api/admin/bus/bookings/{id}` | logged-in / see path rule | booking |
| POST | `/api/admin/bus/bookings/{id}/cancel` | SUPER_ADMIN, SUPPORT_ADMIN | cancelBooking |
| POST | `/api/admin/bus/trips/{tripId}/cancel` | SUPER_ADMIN, CITY_ADMIN | cancelTrip |
| GET | `/api/admin/bus/resale` | logged-in / see path rule | Resale listings: for one trip, or (without tripId) the newest 200 across all trips, optionally by status. |
| GET | `/api/admin/bus/routes` | SUPER_ADMIN, CITY_ADMIN | All operators' routes with stops. City Admin sees only routes that start or end in an assigned city. |
| GET | `/api/admin/bus/analytics` | logged-in / see path rule | analytics |
| GET | `/api/admin/bus/settlements` | logged-in / see path rule | settlements |
| POST | `/api/admin/bus/settlements` | SUPER_ADMIN | generate |
| POST | `/api/admin/bus/settlements/{id}/status` | SUPER_ADMIN | settlementStatus |
| GET | `/api/admin/bus/corporate` | logged-in / see path rule | corporates |
| POST | `/api/admin/bus/corporate` | SUPER_ADMIN | createCorporate |
| PUT | `/api/admin/bus/corporate/{id}` | SUPER_ADMIN | updateCorporate |
| POST | `/api/admin/bus/corporate/{id}/members` | SUPER_ADMIN | addMember |
| GET | `/api/admin/bus/corporate/{id}/invoice` | logged-in / see path rule | invoice |
| GET | `/api/admin/bus/insurance-partners` | logged-in / see path rule | insurers |
| POST | `/api/admin/bus/insurance-partners` | SUPER_ADMIN | addInsurer |

### BusCustomerController
File: `backend/src/main/java/com/ridebokking/bus/web/BusCustomerController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/bus/operators/register` | logged-in / see path rule | registerOperator. `baseCityId` (active city) is required. |
| POST | `/api/bus/search` | logged-in / see path rule | search |
| GET | `/api/bus/searches/recent` | logged-in / see path rule | recent |
| GET | `/api/bus/trips/{tripId}/seats` | logged-in / see path rule | seats |
| POST | `/api/bus/trips/{tripId}/lock` | logged-in / see path rule | lock |
| POST | `/api/bus/trips/{tripId}/unlock` | logged-in / see path rule | unlock |
| POST | `/api/bus/bookings/quote` | logged-in / see path rule | quote |
| POST | `/api/bus/bookings` | logged-in / see path rule | create |
| POST | `/api/bus/bookings/{id}/pay` | logged-in / see path rule | pay |
| GET | `/api/bus/bookings` | logged-in / see path rule | mine |
| GET | `/api/bus/bookings/{id}` | logged-in / see path rule | get |
| GET | `/api/bus/tickets` | logged-in / see path rule | Tickets the user holds (own bookings and tickets bought on resale). |
| GET | `/api/bus/tickets/{passengerId}/qr.png` | logged-in / see path rule | E-ticket QR image (PNG). Only the current ticket holder gets it, and only while the ticket is valid. |
| GET | `/api/bus/bookings/{id}/tracking` | logged-in / see path rule | tracking |
| POST | `/api/bus/bookings/{id}/cancel/preview` | logged-in / see path rule | cancelPreview |
| POST | `/api/bus/bookings/{id}/cancel` | logged-in / see path rule | cancel |
| POST | `/api/bus/bookings/{id}/rating` | logged-in / see path rule | rate |
| GET | `/api/bus/saved-passengers` | logged-in / see path rule | saved |
| POST | `/api/bus/saved-passengers` | logged-in / see path rule | addSaved |
| DELETE | `/api/bus/saved-passengers/{id}` | logged-in / see path rule | deleteSaved |
| POST | `/api/bus/trips/{tripId}/waitlist` | logged-in / see path rule | joinWaitlist |
| GET | `/api/bus/waitlist` | logged-in / see path rule | myWaitlist |
| DELETE | `/api/bus/waitlist/{id}` | logged-in / see path rule | leaveWaitlist |
| GET | `/api/bus/resale` | logged-in / see path rule | browse |
| GET | `/api/bus/resale/mine` | logged-in / see path rule | myListings |
| POST | `/api/bus/resale` | logged-in / see path rule | list |
| DELETE | `/api/bus/resale/{id}` | logged-in / see path rule | withdraw |
| POST | `/api/bus/resale/{id}/buy` | logged-in / see path rule | buy |
| GET | `/api/bus/loyalty` | logged-in / see path rule | loyalty |
| GET | `/api/bus/corporate` | logged-in / see path rule | myCorporate |
| GET | `/api/bus/corporate/{accountId}/invoice` | logged-in / see path rule | invoice |
| GET | `/api/bus/insurance` | logged-in / see path rule | insurance |

### BusOperatorController
File: `backend/src/main/java/com/ridebokking/bus/web/BusOperatorController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/operator/me` | logged-in / see path rule | me |
| PUT | `/api/operator/profile` | logged-in / see path rule | profile |
| GET | `/api/operator/staff` | logged-in / see path rule | staff |
| POST | `/api/operator/staff` | logged-in / see path rule | addStaff |
| DELETE | `/api/operator/staff/{staffId}` | logged-in / see path rule | removeStaff |
| GET | `/api/operator/layouts` | logged-in / see path rule | layouts |
| POST | `/api/operator/layouts` | logged-in / see path rule | createLayout |
| GET | `/api/operator/buses` | logged-in / see path rule | buses |
| POST | `/api/operator/buses` | logged-in / see path rule | addBus |
| PUT | `/api/operator/buses/{busId}` | logged-in / see path rule | updateBus |
| GET | `/api/operator/routes` | logged-in / see path rule | routes |
| POST | `/api/operator/routes` | logged-in / see path rule | addRoute |
| PUT | `/api/operator/routes/{routeId}/active` | logged-in / see path rule | Turns a route off (no new trips) or on again. Already scheduled trips are kept. |
| GET | `/api/operator/trips` | logged-in / see path rule | trips |
| POST | `/api/operator/trips` | logged-in / see path rule | addTrip |
| PUT | `/api/operator/trips/{tripId}` | logged-in / see path rule | Edit a scheduled trip: fare any time; departure only while no seat is held or booked. |
| POST | `/api/operator/trips/bulk` | logged-in / see path rule | addTrips |
| GET | `/api/operator/trips/{tripId}/passengers` | logged-in / see path rule | passengers |
| POST | `/api/operator/trips/{tripId}/status` | logged-in / see path rule | status |
| POST | `/api/operator/trips/{tripId}/location` | logged-in / see path rule | location |
| POST | `/api/operator/trips/{tripId}/cancel` | logged-in / see path rule | cancelTrip |
| POST | `/api/operator/boarding/scan` | logged-in / see path rule | scan |
| GET | `/api/operator/bookings` | logged-in / see path rule | bookings |
| GET | `/api/operator/pricing-rules` | logged-in / see path rule | pricingRules |
| POST | `/api/operator/pricing-rules` | logged-in / see path rule | addRule |
| PUT | `/api/operator/pricing-rules/{id}` | logged-in / see path rule | updateRule |
| GET | `/api/operator/cancellation-policy` | logged-in / see path rule | policy |
| PUT | `/api/operator/cancellation-policy` | logged-in / see path rule | setPolicy |
| GET | `/api/operator/analytics` | logged-in / see path rule | analytics |
| GET | `/api/operator/settlements` | logged-in / see path rule | settlements |

### BusPublicController
File: `backend/src/main/java/com/ridebokking/bus/web/BusPublicController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/public/bus/search` | logged-in / see path rule | search |
| GET | `/api/public/bus/alternative-dates` | logged-in / see path rule | alternativeDates |
| GET | `/api/public/bus/popular-routes` | logged-in / see path rule | popular |
| GET | `/api/public/bus/nearby-boarding-points` | logged-in / see path rule | nearby |
| GET | `/api/public/bus/trips/{tripId}` | logged-in / see path rule | detail |
| GET | `/api/public/bus/compare` | logged-in / see path rule | compare |
| GET | `/api/public/bus/trips/{tripId}/seats` | logged-in / see path rule | seats |
| GET | `/api/public/bus/offers` | logged-in / see path rule | offers |

### AdminDriverController
File: `backend/src/main/java/com/ridebokking/driver/AdminDriverController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/drivers` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | drivers |
| GET | `/api/admin/drivers/{userId}` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | driver |
| POST | `/api/admin/drivers/{userId}/review` | SUPER_ADMIN, CITY_ADMIN | review |
| POST | `/api/admin/drivers/documents/{docId}/review` | SUPER_ADMIN, CITY_ADMIN | reviewDoc |
| GET | `/api/admin/drivers/documents/{docId}/file` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | docFile |
| GET | `/api/admin/drivers/documents/pending` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | pendingDocs |
| POST | `/api/admin/drivers/{userId}/suspend` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | suspend |
| POST | `/api/admin/drivers/{userId}/reinstate` | SUPER_ADMIN, CITY_ADMIN | reinstate |
| POST | `/api/admin/drivers/{userId}/restrictions` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | restrict |
| POST | `/api/admin/drivers/{userId}/ledger-adjustment` | SUPER_ADMIN | adjust |
| GET | `/api/admin/drivers/{userId}/earnings` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | driverEarnings |
| GET | `/api/admin/vehicles` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | vehicles |
| GET | `/api/admin/vehicles/{id}` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | vehicle |
| POST | `/api/admin/vehicles/{id}/review` | SUPER_ADMIN, CITY_ADMIN | reviewVehicle |
| GET | `/api/admin/subscriptions/plans` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | plans |
| POST | `/api/admin/subscriptions/plans` | SUPER_ADMIN | createPlan |
| PUT | `/api/admin/subscriptions/plans/{id}` | SUPER_ADMIN | updatePlan |
| GET | `/api/admin/subscriptions` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | allSubs |
| GET | `/api/admin/subscriptions/driver/{userId}` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | driverSubs |
| POST | `/api/admin/subscriptions/grant` | SUPER_ADMIN | grant |
| POST | `/api/admin/subscriptions/{id}/cancel` | SUPER_ADMIN | cancelSub |
| GET | `/api/admin/bonuses/plans` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | bonusPlans |
| POST | `/api/admin/bonuses/plans` | SUPER_ADMIN, CITY_ADMIN | createBonusPlan |
| PUT | `/api/admin/bonuses/plans/{id}` | SUPER_ADMIN, CITY_ADMIN | updateBonusPlan |
| POST | `/api/admin/bonuses/plans/{id}/evaluate` | SUPER_ADMIN, CITY_ADMIN | evaluate |
| GET | `/api/admin/bonuses/plans/{id}/drivers` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | planDrivers |
| POST | `/api/admin/bonuses/{bonusId}/approve` | SUPER_ADMIN | approve |
| POST | `/api/admin/bonuses/{bonusId}/reject` | SUPER_ADMIN | reject |
| GET | `/api/admin/settlements` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | settlements |
| POST | `/api/admin/settlements/run` | SUPER_ADMIN | run |
| POST | `/api/admin/settlements/{id}/status` | SUPER_ADMIN | updateSettlement |

### DriverController
File: `backend/src/main/java/com/ridebokking/driver/DriverController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/driver/start` | logged-in / see path rule | start |
| GET | `/api/driver/profile` | logged-in / see path rule | profile |
| GET | `/api/driver/vehicles` | logged-in / see path rule | myVehicles |
| POST | `/api/driver/vehicles` | logged-in / see path rule | addVehicle |
| PUT | `/api/driver/active-vehicle` | logged-in / see path rule | activeVehicle |
| POST | `/api/driver/documents` | logged-in / see path rule | upload |
| GET | `/api/driver/documents/{id}/file` | logged-in / see path rule | file |
| POST | `/api/driver/submit` | logged-in / see path rule | submit |
| PUT | `/api/driver/settlement-cycle` | logged-in / see path rule | cycle |
| POST | `/api/driver/online` | logged-in / see path rule | online |
| GET | `/api/driver/online/check` | logged-in / see path rule | onlineCheck |
| POST | `/api/driver/location` | logged-in / see path rule | location |
| GET | `/api/driver/subscription` | logged-in / see path rule | subscription |
| POST | `/api/driver/subscription/pay` | logged-in / see path rule | pay |
| GET | `/api/driver/earnings` | logged-in / see path rule | earnings |
| GET | `/api/driver/bonuses` | logged-in / see path rule | bonuses |

### FriendlyRideController
File: `backend/src/main/java/com/ridebokking/friendlyride/FriendlyRideController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/friendlyride/search` | logged-in / see path rule | search |
| GET | `/api/friendlyride/trips/{id}` | logged-in / see path rule | trip |
| POST | `/api/friendlyride/trips/{id}/requests` | logged-in / see path rule | request |
| GET | `/api/friendlyride/requests` | logged-in / see path rule | myRequests |
| POST | `/api/friendlyride/requests/{id}/accept` | logged-in / see path rule | accept |
| POST | `/api/friendlyride/requests/{id}/counter` | logged-in / see path rule | counter |
| POST | `/api/friendlyride/requests/{id}/cancel` | logged-in / see path rule | cancel |
| GET | `/api/friendlyride/requests/{id}/history` | logged-in / see path rule | Negotiation history; works for the passenger and the driver of the trip. |
| POST | `/api/driver/friendlyride/trips` | logged-in / see path rule | create |
| GET | `/api/driver/friendlyride/trips` | logged-in / see path rule | myTrips |
| GET | `/api/driver/friendlyride/trips/{id}/requests` | logged-in / see path rule | tripRequests |
| POST | `/api/driver/friendlyride/requests/{id}/accept` | logged-in / see path rule | driverAccept |
| POST | `/api/driver/friendlyride/requests/{id}/reject` | logged-in / see path rule | driverReject |
| POST | `/api/driver/friendlyride/requests/{id}/counter` | logged-in / see path rule | driverCounter |
| POST | `/api/driver/friendlyride/trips/{id}/start` | logged-in / see path rule | start |
| POST | `/api/driver/friendlyride/trips/{id}/complete` | logged-in / see path rule | complete |
| POST | `/api/driver/friendlyride/trips/{id}/cancel` | logged-in / see path rule | cancelTrip |
| GET | `/api/admin/friendlyride/trips` | logged-in / see path rule | adminTrips |
| GET | `/api/admin/friendlyride/trips/{id}` | logged-in / see path rule | adminTrip |
| POST | `/api/admin/friendlyride/trips/{id}/cancel` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | adminCancel |

### CityController
File: `backend/src/main/java/com/ridebokking/geo/CityController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/public/cities` | logged-in / see path rule | list |
| GET | `/api/public/cities/popular` | logged-in / see path rule | popular |
| GET | `/api/public/service-areas` | logged-in / see path rule | serviceAreas |
| GET | `/api/admin/cities` | logged-in / see path rule | adminList |
| POST | `/api/admin/cities` | SUPER_ADMIN | create |
| PUT | `/api/admin/cities/{id}` | SUPER_ADMIN, CITY_ADMIN | Turning a service off for a city stops NEW bookings only. Confirmed trips are never cancelled silently (each module checks the flag only when a new booking is made). |
| GET | `/api/admin/service-areas` | logged-in / see path rule | adminAreas |
| POST | `/api/admin/service-areas` | SUPER_ADMIN, CITY_ADMIN | createArea |
| PUT | `/api/admin/service-areas/{id}` | SUPER_ADMIN, CITY_ADMIN | updateArea |

### I18nController
File: `backend/src/main/java/com/ridebokking/i18n/I18nController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/public/languages` | logged-in / see path rule | languages |
| GET | `/api/public/i18n/{lang}` | logged-in / see path rule | bundle |
| GET | `/api/admin/languages` | logged-in / see path rule | adminLanguages |
| PUT | `/api/admin/languages/{code}` | SUPER_ADMIN | updateLanguage |
| POST | `/api/admin/languages/{code}/default` | SUPER_ADMIN | makeDefault |
| PUT | `/api/admin/languages/city-default/{cityId}` | SUPER_ADMIN, CITY_ADMIN | City-wise default language. City Admin may change only their own cities. |
| GET | `/api/admin/translations` | logged-in / see path rule | list |
| PUT | `/api/admin/translations` | SUPER_ADMIN | saveDraft |
| DELETE | `/api/admin/translations/{id}` | SUPER_ADMIN | delete |
| POST | `/api/admin/translations/{lang}/publish` | SUPER_ADMIN | publish |
| GET | `/api/admin/translations/{lang}/export` | logged-in / see path rule | export |
| POST | `/api/admin/translations/{lang}/import` | SUPER_ADMIN | importDrafts |

### LocalRideController
File: `backend/src/main/java/com/ridebokking/localride/LocalRideController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/localride/estimate` | logged-in / see path rule | estimate |
| POST | `/api/localride/rides` | logged-in / see path rule | book |
| GET | `/api/localride/rides` | logged-in / see path rule | myRides |
| GET | `/api/localride/rides/{id}` | logged-in / see path rule | Also used for live tracking (poll every few seconds). |
| POST | `/api/localride/rides/{id}/cancel` | logged-in / see path rule | cancel |
| POST | `/api/localride/rides/{id}/pay` | logged-in / see path rule | pay |
| GET | `/api/driver/localride/offer` | logged-in / see path rule | offer |
| POST | `/api/driver/localride/offers/{offerId}/accept` | logged-in / see path rule | accept |
| POST | `/api/driver/localride/offers/{offerId}/reject` | logged-in / see path rule | reject |
| GET | `/api/driver/localride/current` | logged-in / see path rule | current |
| GET | `/api/driver/localride/rides` | logged-in / see path rule | driverRides |
| POST | `/api/driver/localride/rides/{id}/arrived` | logged-in / see path rule | arrived |
| POST | `/api/driver/localride/rides/{id}/start` | logged-in / see path rule | start |
| POST | `/api/driver/localride/rides/{id}/complete` | logged-in / see path rule | complete |
| POST | `/api/driver/localride/rides/{id}/cash-collected` | logged-in / see path rule | cash |
| POST | `/api/driver/localride/rides/{id}/cancel` | logged-in / see path rule | driverCancel |
| GET | `/api/admin/localride/fares` | logged-in / see path rule | adminFares |
| PUT | `/api/admin/localride/fares` | SUPER_ADMIN, CITY_ADMIN | Create or update the fare for one city + vehicle type. |
| GET | `/api/admin/localride/rides` | logged-in / see path rule | adminRides |
| GET | `/api/admin/localride/rides/{id}` | logged-in / see path rule | Admin trip monitoring: ride, offers sent to drivers and the recorded route. |
| POST | `/api/admin/localride/rides/{id}/cancel` | SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN | adminCancel |

### NotificationController
File: `backend/src/main/java/com/ridebokking/notification/NotificationController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/notifications` | logged-in / see path rule | inbox |
| GET | `/api/notifications/unread-count` | logged-in / see path rule | unread |
| POST | `/api/notifications/{id}/read` | logged-in / see path rule | markRead |

### AdminPaymentController
File: `backend/src/main/java/com/ridebokking/payment/AdminPaymentController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/payments` | SUPER_ADMIN, SUPPORT_ADMIN | list |
| GET | `/api/admin/payments/{id}` | SUPER_ADMIN, SUPPORT_ADMIN | get |
| POST | `/api/admin/payments/{id}/refund` | SUPER_ADMIN | Manual refund. Only Super Admin can move money out. Reason is required and audited. |
| GET | `/api/admin/payments/refunds` | SUPER_ADMIN, SUPPORT_ADMIN | refunds |
| POST | `/api/admin/payments/refunds/{refundId}/complete` | SUPER_ADMIN | completeRefund |
| GET | `/api/admin/payments/reconciliation` | SUPER_ADMIN, SUPPORT_ADMIN | Reconciliation for one day (India time): totals by status, refunds completed, and payments still waiting for more than 30 minutes (to check with the provider dashboard). |

### PaymentController
File: `backend/src/main/java/com/ridebokking/payment/PaymentController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/payments/methods` | logged-in / see path rule | methods |
| GET | `/api/payments` | logged-in / see path rule | mine |
| GET | `/api/payments/{ref}` | logged-in / see path rule | get |
| POST | `/api/payments/{ref}/verify` | logged-in / see path rule | Real gateway flow: the app sends the provider's payment id and signature after checkout. |
| POST | `/api/payments/{ref}/cancel` | logged-in / see path rule | cancel |
| POST | `/api/payments/{ref}/sandbox/complete` | logged-in / see path rule | TESTING ONLY: plays the part of the payment provider. "success=true" sends the same proof a real provider would. Not available in production. |

### RideController
File: `backend/src/main/java/com/ridebokking/ride/RideController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/rides/ratings` | logged-in / see path rule | rate |
| GET | `/api/rides/ratings/me` | logged-in / see path rule | myRating |
| POST | `/api/rides/share` | logged-in / see path rule | share |
| GET | `/api/rides/share` | logged-in / see path rule | myShares |
| DELETE | `/api/rides/share/{id}` | logged-in / see path rule | revoke |
| GET | `/api/public/share/{token}` | logged-in / see path rule | Public: no login. The token is the secret. |

### RideReportsController
File: `backend/src/main/java/com/ridebokking/ride/RideReportsController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/admin/reports/localride` | SUPER_ADMIN, CITY_ADMIN | localRide |
| GET | `/api/admin/reports/friendlyride` | SUPER_ADMIN, CITY_ADMIN | friendlyRide |

### ChatbotController
File: `backend/src/main/java/com/ridebokking/support/ChatbotController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/chatbot/ask` | logged-in / see path rule | ask |
| GET | `/api/chatbot/topics` | logged-in / see path rule | topics |
| GET | `/api/admin/chatbot/intents` | SUPER_ADMIN, SUPPORT_ADMIN | list |
| POST | `/api/admin/chatbot/intents` | SUPER_ADMIN | create |
| PUT | `/api/admin/chatbot/intents/{id}` | SUPER_ADMIN | update |
| DELETE | `/api/admin/chatbot/intents/{id}` | SUPER_ADMIN | delete |

### SafetyController
File: `backend/src/main/java/com/ridebokking/support/SafetyController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/safety/trusted-contacts` | logged-in / see path rule | contacts |
| POST | `/api/safety/trusted-contacts` | logged-in / see path rule | addContact |
| DELETE | `/api/safety/trusted-contacts/{id}` | logged-in / see path rule | removeContact |
| POST | `/api/sos` | logged-in / see path rule | raise |
| GET | `/api/sos` | logged-in / see path rule | mine |
| POST | `/api/sos/{id}/location` | logged-in / see path rule | location |
| POST | `/api/sos/{id}/safe` | logged-in / see path rule | safe |
| GET | `/api/safety/blocks` | logged-in / see path rule | blocks |
| POST | `/api/safety/blocks` | logged-in / see path rule | block |
| DELETE | `/api/safety/blocks/{userId}` | logged-in / see path rule | unblock |
| POST | `/api/safety/reports` | logged-in / see path rule | report |
| GET | `/api/safety/reports` | logged-in / see path rule | myReports |
| GET | `/api/admin/sos` | SUPER_ADMIN, SUPPORT_ADMIN | sosList |
| GET | `/api/admin/sos/{id}` | SUPER_ADMIN, SUPPORT_ADMIN | sosGet |
| POST | `/api/admin/sos/{id}/acknowledge` | SUPER_ADMIN, SUPPORT_ADMIN | acknowledge |
| POST | `/api/admin/sos/{id}/resolve` | SUPER_ADMIN, SUPPORT_ADMIN | resolve |
| GET | `/api/admin/safety/reports` | SUPER_ADMIN, SUPPORT_ADMIN | reportList |
| POST | `/api/admin/safety/reports/{id}/review` | SUPER_ADMIN, SUPPORT_ADMIN | review |

### SupportController
File: `backend/src/main/java/com/ridebokking/support/SupportController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| POST | `/api/support/tickets` | logged-in / see path rule | create |
| GET | `/api/support/tickets` | logged-in / see path rule | mine |
| GET | `/api/support/tickets/{id}` | logged-in / see path rule | get |
| POST | `/api/support/tickets/{id}/messages` | logged-in / see path rule | reply |
| POST | `/api/support/tickets/{id}/close` | logged-in / see path rule | close |
| GET | `/api/admin/support/tickets` | SUPER_ADMIN, SUPPORT_ADMIN | search |
| GET | `/api/admin/support/tickets/{id}` | SUPER_ADMIN, SUPPORT_ADMIN | adminGet |
| POST | `/api/admin/support/tickets/{id}/reply` | SUPER_ADMIN, SUPPORT_ADMIN | staffReply |
| POST | `/api/admin/support/tickets/{id}/assign` | SUPER_ADMIN, SUPPORT_ADMIN | assign |
| POST | `/api/admin/support/tickets/{id}/status` | SUPER_ADMIN, SUPPORT_ADMIN | status |

### AccountController
File: `backend/src/main/java/com/ridebokking/user/AccountController.java`

| Method | Path | Access | Note |
|---|---|---|---|
| GET | `/api/me` | logged-in / see path rule | get |
| PUT | `/api/me` | logged-in / see path rule | update |
| PUT | `/api/me/password` | logged-in / see path rule | changePassword |
| GET | `/api/me/sessions` | logged-in / see path rule | Device history: every login with device name, IP and last use. |
| DELETE | `/api/me/sessions/{id}` | logged-in / see path rule | revoke |
| POST | `/api/me/push-token` | logged-in / see path rule | pushToken |
| DELETE | `/api/me` | logged-in / see path rule | Privacy: account deletion. Personal details are removed (anonymised); booking and payment records stay for legal/accounting reasons but no longer point to a name or phone number. |
