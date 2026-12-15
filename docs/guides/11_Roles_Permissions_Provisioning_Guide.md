---
title: Roles, Permissions and Account Provisioning Guide
subtitle: The six roles, how each account is created, sign-in rules and the full permission matrix
guide: 11
---

# 1. Purpose and who uses it

This guide is for the Super Admin and for developers. It explains who may do what in RideBokking, how every kind of account is created and how the
server enforces it. **The backend decides every permission**: hiding a menu is never the only protection; a call without the right role gets `403`.

| Item | Value |
|---|---|
| Where roles are managed | Main Admin Portal `http://localhost:5173` → **Admin Users** (admin accounts) and **Roles & Permissions** (roles on any account) |
| Required role | `SUPER_ADMIN` (only role that can create staff accounts or change roles) |
| Backend | `/api/admin/users/**` (`AdminUserController`), Spring Security method rules (`@PreAuthorize`) |
| Tables | `users`, `user_roles`, `admin_city_scopes`, `user_sessions`, `otp_codes`, `operator_staff`, `driver_profiles`, `audit_logs` |

# 2. The six roles

| Role (database value) | Where | Can | Cannot |
|---|---|---|---|
| Customer (`CUSTOMER`) | App, website | Search and book all three services, pay (sandbox), My trips, cancel with refund rules, support, SOS | Any portal or admin API |
| Driver (`DRIVER`) | App, Driver mode | Documents, go online, LocalRide offers, FriendlyRide trips, earnings, subscription | Approve own documents, change fares |
| Bus operator (`OPERATOR` + staff role) | Operator portal | Own layouts, buses, routes, trips, fares, bookings, boarding; staff roles OWNER, MANAGER, BOOKING_STAFF, BOARDING_STAFF | Other operators' data, platform settings |
| Super Admin (`SUPER_ADMIN`) | Main Admin Portal `/` | Everything; every change needs a reason and is audited | Remove own Super Admin role, suspend own account |
| City Admin (`CITY_ADMIN`) | Main Admin Portal `/` | Drivers, vehicles, rides, LocalRide fares, service areas, routes, bonuses, languages for **assigned cities only** | Other cities, system settings, refunds, roles |
| Support Admin (`SUPPORT_ADMIN`) | Main Admin Portal `/` | Tickets, SOS, safety reports, look-ups, view payments, suspend accounts, audit log | Pricing, refunds, settlements, settings, approvals |

A person can have several roles (for example a customer who is also a driver). Every account keeps `CUSTOMER`.

# 3. How each account is created (provisioning)

| Role | Created by | Activated by |
|---|---|---|
| Customer | Self sign-up on the website (`/register`) or app, with mobile OTP. Sign-up ignores any role sent with it | Active at once |
| Driver | Signed-in customer: Profile → **Drive with RideBokking**, vehicle and documents | City or Super Admin approves documents, then the driver (adds `DRIVER`) |
| Bus operator | Customer account, then operator portal → **Register my travels** | Super Admin approves the operator (adds `OPERATOR`, makes them OWNER). The owner adds staff by mobile number |
| Super, City, Support Admin | **No public sign-up.** Super Admin → **Admin Users** → **Create admin account** | The new person opens the admin portal → **Forgot password?** → code to their own phone → sets their password |

## Create an admin account (step by step)

One Main Admin Portal: every admin role signs in at the same address and the role decides the dashboard and menu.

1. **Admin Users** (`/admin-users`, Super Admin only) → **Create admin account**.

2. **Mobile number** (10 digits starting 6–9; must not have an account yet), **Full name**, optional **Email**, **Role** (Super, City or Support Admin),
   **Cities** (required for City Admin), **Reason**.
3. **Create**. No password is created and nobody else ever knows one. The creation is audited (`STAFF_ACCOUNT_CREATED`).
4. Tell the person the admin portal address. They set their own password with **Forgot password?**.
5. Later, on the same page: **Edit details**, **Roles & cities**, **Deactivate**, **Suspend**, **Activate** and **Reset access** (current password stops working; they set a new one with Forgot password). Each needs a reason and is audited (`STAFF_DETAILS_CHANGED`, `USER_ROLES_CHANGED`, `STAFF_DEACTIVATED`, `USER_SUSPENDED`, `USER_REACTIVATED`, `STAFF_ACCESS_RESET`).

## Edit roles of an existing account

Roles & Permissions → find the person → **Edit roles** → tick Super, City or Support Admin, choose cities for City Admin, reason → **Save**.
`DRIVER` and `OPERATOR` cannot be ticked here (`ROLE_NEEDS_APPROVAL_FLOW`): they come only from the driver and operator approval screens.
Roles are read from the database on every request, so new or removed rights apply to the next request without a new sign-in.

# 4. Signing in (all roles)

| Rule | Value |
|---|---|
| Password | 8 to 72 characters, at least one letter and one number; stored as a BCrypt hash |
| Wrong passwords | After 5 in a row, password sign-in for that number pauses 15 minutes (OTP and Forgot password still work) |
| OTP | 6 digits, valid 5 minutes, one use, 5 attempts, new code after 30 seconds. Testing server shows the code and accepts `123456` for test accounts only; production never returns a code |
| Tokens | Access token 60 minutes; refresh token 30 days, rotated on use; stored in secure storage in the app |
| Log out | Ends the session on the server at once; old tokens stop working |
| Suspension | Signs the person out everywhere at once |
| Portal entry | Each admin address accepts only its own role; a person on the wrong portal is told which one is theirs |

![All admin roles sign-in page](images/admin-login-all-roles.jpg)

# 5. Permission matrix (admin portal)

Legend: **E** = view and change, **V** = view only, **–** = no access (menu hidden and API 403).

| Area | Super | City (own cities) | Support |
|---|---|---|---|
| Dashboard | E | V | V |
| Reports | V | V | – |
| Customers: list and open | V | V (people of own cities) | V |
| Customers: suspend, reactivate | E | – | E |
| Drivers: approve documents, drivers, vehicles | E | E | V |
| Drivers: suspend, restrictions | E | E | E |
| Drivers: reinstate | E | E | – |
| Driver ledger adjustment | E | – | – |
| Bus operators: approve, suspend | E | E (status) | V |
| Cities: create | E | – | – |
| Cities: edit (services on/off) | E | E | – |
| Service areas | E | E | – |
| Routes (all operators) | V | V | – (menu shown, API 403: known gap) |
| Pricing: LocalRide fares | E | E | – |
| Pricing: platform bus rules, cancellation policy | E | V | – |
| Bookings & Rides: view | V | V | V |
| Cancel bus booking (override refund) | E | – | E |
| Cancel a whole bus trip | E | E | – |
| Cancel LocalRide ride, FriendlyRide trip | E | E | E |
| SOS & Safety | E | – | E |
| Support tickets | E | – | E |
| Chatbot answers | E | – | V (and test) |
| Payments: view, reconciliation | V | – | V |
| Refunds, mark paid | E | – | – |
| Settlements: view | V | V | – |
| Settlements: run, update | E | – | – |
| Subscriptions: plans, grant days, cancel | E | V | – |
| Bonuses: plans, evaluate | E | E | – |
| Bonuses: approve, reject | E | – | – |
| Offers, insurance partners, corporate accounts | E | – | – |
| Languages and translations | E | city default language only | – |
| Notifications: templates | E | – | V |
| Roles & Permissions | E | – | – |
| Audit logs | V | – | V |
| System configuration | E | V | V |

![City Admin direct address to Audit logs: no permission](images/city-audit-no-permission.jpg)

# 6. Operator staff roles (operator portal)

| Area | OWNER | MANAGER | BOOKING_STAFF | BOARDING_STAFF |
|---|---|---|---|---|
| Account & Status | E | V | V | V |
| Fleet, layouts, routes, trips, prices | E | E | V | V |
| Bookings | E | E | E | – |
| Boarding scan | E | E | – | E |
| Analytics, settlements, staff | E | E | – | – |

Server check: `OperatorAccess` (ANY, MANAGE, BOOKINGS, BOARDING, OWNER). The operator is always taken from the signed-in person's staff record.

# 7. Data flow

```
Sign-in ─ /api/auth/login | /api/auth/otp/* ─> users (+ bcrypt check, lock counters), otp_codes ─> user_sessions (refresh token hash)
Request ─ Authorization: Bearer <access token> ─> JwtFilter: session still valid? user active? roles from database
        ─> @PreAuthorize role rule ─> service checks (city scope from admin_city_scopes, operator from operator_staff, owner of the booking)
Admin change ─> audit_logs (who, what, old value, new value, reason, time)
```

# 8. Security restrictions

* Roles in the token are re-checked against the database on every request; a suspended person or an ended session stops working at once.
* City scope: a City Admin asking for another city's driver, ride, fare or area gets 403/404.
* Self-protection: a Super Admin cannot suspend themself or remove their own Super Admin role (`SELF_ACTION`).
* Admin accounts cannot be created by sign-up, by a request body or by the app.
* Every role change and staff creation is audited with a reason.
* Tested in `RoleLoginAndAccessIT`, `PermissionsIT`, `AuthFlowIT`, `PublicGuestAccessIT` and the live six-role check of 12-Dec-2026.

# 9. Common errors and troubleshooting

| Code / message | Meaning | Fix |
|---|---|---|
| `PHONE_ALREADY_REGISTERED` on Create staff account | The person already has an account | Use **Edit roles** on that account |
| `EMAIL_ALREADY_USED` | Email belongs to someone else | Leave empty or use another |
| `CITY_REQUIRED` | City Admin without cities | Choose at least one city |
| `STAFF_ROLE_REQUIRED` | No admin role chosen | Choose Super, City or Support Admin |
| `ROLE_NEEDS_APPROVAL_FLOW` | Tried to give DRIVER or OPERATOR here | Use the driver or operator approval |
| `SELF_ACTION` | Acting on your own account | Ask another Super Admin |
| *This is a … account. Please sign in on the … at …* | Wrong admin address | Use the address shown |
| *This account cannot use the admin portal* | Customer, driver or operator on the admin portal | Use the website, app or operator portal |
| `LOGIN_LOCKED` | 5 wrong passwords | Wait 15 minutes or use OTP |
| *Your account is suspended. Please contact support.* | Account suspended | Reactivate in Customers (Super or Support Admin) |

# 10. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Six roles, portal entry rules, role-filtered menus, server role checks | IMPLEMENTED AND TESTED |
| Staff account creation without passwords, edit roles, city scopes | IMPLEMENTED AND TESTED |
| Password rules, lockout, OTP limits, session revoke on logout, suspension and role change | IMPLEMENTED AND TESTED |
| Operator staff roles | IMPLEMENTED AND TESTED |
| Routes page for Support Admin | PENDING (menu and API disagree) |
| Fine-grained custom permissions (beyond the fixed roles) | PENDING (not built; roles are fixed) |
| Two-factor sign-in for admins | PENDING |
| SMS delivery of OTP | BLOCKED: needs an SMS provider with DLT registration |
