---
title: City Admin User Guide
subtitle: City-specific operations and configuration
guide: 02
---

# 1. Purpose and who uses it

A City Admin runs RideBooking in one or more assigned cities: drivers and vehicles, LocalRide fares and service hours, service areas,
city services, rides and bookings, settlements, subscriptions, bonuses, reports and the city's default language. A City Admin sees and changes
**only** the data of their assigned cities; everything else is refused by the backend.

| Item | Value |
|---|---|
| Login URL on the PC | `http://localhost:5173` (the one Main Admin Portal; old `/city-admin` links lead here) |
| From a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:5173` |
| Required role | `CITY_ADMIN` with at least one assigned city |
| Test account (testing database only) | `9000000002`, Hyderabad, password in `README.md`, testing OTP `123456` |
| Who creates the account | A Super Admin (Roles & Permissions → Create staff account → City Admin → cities) |

# 2. Getting the account and signing in

1. The Super Admin creates your account with your mobile number and your cities. You get a message (log only in testing).
2. Open `http://localhost:5173` → **Forgot password?** → enter your mobile number → **Send code** → type the code →
   choose a password (8 to 72 characters, at least one letter and one number) → **Save new password**.
3. Sign in with the mobile number and the new password, or with **Sign in with OTP**.

![City Admin sign-in](images/admin-login-city-admin.jpg)

If you sign in on the wrong portal (for example `/super-admin`), the page signs you out and names the portal that is yours.
After 5 wrong passwords, password sign-in pauses for 15 minutes; OTP and Forgot password still work.

# 3. Dashboard and menu

![City Admin dashboard](images/city-dashboard.jpg)

The dashboard shows only numbers that can be limited to your cities: local rides, rides in progress and drivers waiting for checks.
Platform-wide numbers are hidden.

| Menu | What a City Admin can do |
|---|---|
| Dashboard, Reports | Numbers and CSV reports for your cities |
| Customers | People of your cities (drivers registered there and riders who used LocalRide there). View only; suspension is done by Support or Super Admin |
| Drivers, Vehicles | Review documents, approve or reject drivers and vehicles, suspend, restrictions |
| Cities | Switch Bus, FriendlyRide and LocalRide on or off for your cities |
| Service Areas | Add and edit LocalRide areas in your cities |
| Routes | View bus routes |
| Pricing | LocalRide fares and service hours for your cities |
| Bookings & Rides | LocalRide rides and FriendlyRide trips from or to your cities; admin cancel with reason |
| Settlements, Subscriptions, Bonuses | View settlements and subscriptions of your drivers; create, edit and evaluate bonus plans |
| Languages | Default language of your cities |
| System Configuration | View settings (only Super Admin changes them) |

Menus a City Admin does **not** have: Bus Operators, SOS & Safety, Support Tickets, Chatbot, Payments & Refunds, Offers, Insurance,
Notifications, Roles & Permissions, Audit Logs. Opening one of their addresses directly shows **No permission**, and the matching API returns 403.

![Direct address to Audit Logs: no permission](images/city-audit-no-permission.jpg)

# 4. Screens step by step

## 4.1 Customers (people of your cities)
![Customers of the city](images/city-customers.jpg)

The page says *Drivers and riders of your cities. Ask Support or Super Admin to suspend an account.* Search by name or mobile.
Opening a person from another city returns *This person is not in your cities* (HTTP 403).

## 4.2 Drivers and documents
![Drivers of the city](images/city-drivers.jpg)

1. Drivers → status **PENDING** → **Open**.
2. *Waiting for your review* lists uploaded documents. **Open file** shows the file; **Review** → APPROVE, REJECT (reason) or MORE_INFO (what is missing).
3. When identity proof and driving licence are approved → **Decide driver** → APPROVE. The person gets the `DRIVER` role and a 15-day trial
   subscription starts if the plan has one.
4. Vehicles → open the vehicle → review RC, insurance, permit (AUTO, CAB) and fitness (CAB) → **Decide vehicle** → APPROVE.
5. The driver can now go online in the app (guide 05).

Document states the driver sees: Not uploaded, Pending review, Approved, Rejected (with reason), Resubmission required (with reason), Expired.

## 4.3 Cities and service areas
![Cities](images/city-cities.jpg)

A City Admin sees only their cities. **Edit** switches Bus, FriendlyRide or LocalRide on or off (reason required). Off stops new bookings only.

![Service areas](images/city-service-areas.jpg)

**Add area**: city (only yours), name, centre latitude and longitude, radius in km, active. Pickup and drop must both be inside an active area,
otherwise the customer sees *Pickup is outside the service area* (`PICKUP_OUTSIDE_SERVICE_AREA`) or the drop version.

## 4.4 LocalRide fares and service hours
![Pricing for the city](images/city-pricing.jpg)

Pricing → **Add / replace fare** or **Edit** on a row. One row per city and vehicle type.

| Field | Example (Hyderabad AUTO) | Meaning |
|---|---|---|
| Base fare | 30 | Charged at the start |
| Per km | 12 | Per kilometre of the trip |
| Per minute | 1.5 | Per minute of the trip |
| Minimum fare | 40 | The trip part is never below this |
| Booking fee | 10 | Added to every ride |
| Peak multiplier / peak hours | 1.25 / `08:00-11:00,17:00-21:00` | Busy hours |
| Night multiplier / start / end | 1.5 / 23:00 / 05:00 | Night hours (only the higher of peak and night applies) |
| Waiting per minute / free waiting minutes | 1 / 3 | After the driver arrives |
| Discount % | 0 | Promotional discount |
| Customer cancel fee / free cancel seconds | 25 / 120 | Fee after the free window |
| Driver cancel penalty | 20 | Ledger penalty when a driver cancels |
| Service hours | 06:00 to 23:00, or all day | Outside these hours the vehicle type shows *Not running now* |
| Active | yes | Off hides the vehicle type |

Fare formula: `trip = (base + km × per km + minutes × per minute) × multiplier`, at least the minimum fare, then
`total = trip + waiting + booking fee − discount + unpaid cancellation fees`, rounded to whole rupees. Every change asks for a reason and is audited.

Worked example (night, 5.9 km, 17 min, AUTO): base 30 + distance 71.04 + time 25.50 = 126.54 × 1.5 = 189.81, + booking fee 10 → **₹200**.
This is exactly what the app showed during the check on 12-Dec-2026 (guide 07).

## 4.5 Bookings & Rides
![Rides of the city](images/city-bookings.jpg)

LocalRide rides of your cities (status, fare, payment) and FriendlyRide trips from or to your cities. **Cancel ride** / **Cancel trip** need a reason;
an admin cancel charges no fee. Bus bookings belong to operators and Super Admin.

## 4.6 Settlements, subscriptions and bonuses
![Settlements](images/city-settlements.jpg)

Same screens as the Super Admin (guide 01, section 4.5) limited to drivers of your cities. A City Admin can view settlements and subscriptions and can
create, edit and evaluate bonus plans. Running settlements, changing a settlement's status, granting or cancelling subscription days, changing
subscription plans, approving or rejecting a driver's bonus and ledger adjustments are Super Admin only (the server returns 403).

## 4.7 City default language
Languages → *City default language* table → **Change** for your city (for example Telugu for Hyderabad). New users in that city start in that language.

# 5. Complete workflow example: a new driver in Hyderabad

1. A customer registers in the app and chooses **Drive with RideBooking**, city Hyderabad, adds an auto and uploads five documents.
2. The City Admin sees the driver under Drivers → PENDING (Documents waiting shows 5).
3. Reviews and approves identity proof and driving licence, then the driver; reviews RC, insurance and permit, then the auto.
4. The driver gets the DRIVER role and a trial subscription, opens the app, goes online near the city centre.
5. A customer inside the Hyderabad service area books an auto; the nearest eligible driver within 5 km gets the offer for 30 seconds.
6. The ride appears under Bookings & Rides; at the next settlement run the driver's balance becomes a settlement that a Super Admin processes.

# 6. Backend and database data flow

* Every admin API call passes `AdminScope`: for a City Admin `allowedCityIds()` returns the cities in `admin_city_scopes`;
  lists are filtered by city and a single record from another city returns 403.
* Customers list: `users` joined to `driver_profiles.city_id` and `local_rides.city_id` for your cities.
* Fares: `fare_configs` (one row per city and vehicle type). Service areas: `service_areas`. Cities: `cities`.
* Driver review: `driver_profiles`, `verification_documents`, `vehicles`; roles in `user_roles`.
* Every change: `audit_logs` with your user id, old and new value and reason.

# 7. Permissions and security

* Assigned cities only, enforced on the server for drivers, vehicles, documents, rides, FriendlyRide trips, fares, service areas, settlements,
  subscriptions, bonuses, reports, people and the dashboard (tested in `PermissionsIT`, `DriverIT`, `LocalRideIT`, `I18nIT`, `RoleLoginAndAccessIT`).
* No access to platform-wide user numbers (`/api/admin/users/stats` 403), audit logs, payments, operators, SOS, tickets, settings changes or roles.
* Cannot create staff accounts (403).

# 8. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| *This person is not in your cities* / 403 | Record belongs to another city | Ask a Super Admin |
| `PICKUP_OUTSIDE_SERVICE_AREA`, `DROP_OUTSIDE_SERVICE_AREA` | Customer point outside every active area | Add or widen a service area |
| `LOCALRIDE_NOT_AVAILABLE` | LocalRide is off for the city | Cities → Edit → LocalRide on |
| `OUTSIDE_SERVICE_HOURS` | Vehicle type not running now | Check service hours of the fare row |
| `INVALID_SERVICE_HOURS` | Start and end make no sense | Use HH:MM, or tick all day |
| *No drivers nearby right now* (customer) | No eligible online driver within 5 km | Check drivers are approved, online, subscribed, vehicle approved |
| `DOCUMENTS_NOT_APPROVED` | Driver or vehicle decided too early | Approve the documents first |

# 9. Implemented, pending and blocked

| Feature | Status |
|---|---|
| City-scoped people list, drivers, vehicles, fares, areas, rides, settlements, reports | IMPLEMENTED AND TESTED |
| Service hours per vehicle type | IMPLEMENTED AND TESTED |
| City default language | IMPLEMENTED AND TESTED |
| SOS alerts and support tickets for City Admins | PENDING (incidents and tickets have no city yet; Support Admin handles them) |
| Real road distance and ETA | BLOCKED: needs a routing service; straight line × `maps.road_factor` (1.3) is used |
