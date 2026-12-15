---
title: Support Admin User Guide
subtitle: Tickets, complaints, SOS, safety reports and customer help
guide: 03
---

# 1. Purpose and who uses it

A Support Admin helps customers, drivers and bus operator staff. They answer support tickets, handle SOS alerts and safety reports,
look up people, bookings, rides and payments, maintain nothing financial and change no prices. Support Admins see every city, because tickets and
SOS alerts have no city.

| Item | Value |
|---|---|
| Login URL on the PC | `http://localhost:5173` (the one Main Admin Portal; old `/support-admin` links lead here) |
| From a phone on the same Wi-Fi | `http://<PC Wi-Fi address>:5173` |
| Required role | `SUPPORT_ADMIN` |
| Test account (testing database only) | `9000000003`, password in `README.md`, testing OTP `123456` |
| Who creates the account | A Super Admin (Roles & Permissions → Create staff account → Support Admin) |

# 2. Signing in

![Support Admin sign-in](images/admin-login-support-admin.jpg)

New Support Admins set their own password the first time with **Forgot password?** (code to their own phone). Then sign in with password or
**Sign in with OTP**. Other rules are the same as in guide 01, section 2.

# 3. Dashboard and menu

![Support Admin dashboard](images/support-dashboard.jpg)

| Menu | What a Support Admin can do |
|---|---|
| Dashboard | Platform numbers, open SOS, open tickets, open reports |
| Customers | Search anyone; **Suspend** or **Reactivate** with a reason |
| Drivers, Vehicles | View drivers and documents; suspend a driver; set restrictions (block LocalRide or FriendlyRide) |
| Bus Operators | View operators and their staff (approval is Super Admin) |
| Routes | Listed in the menu (see section 9: the routes API currently answers 403 for Support Admins) |
| Bookings & Rides | Look up bookings and rides; cancel a bus booking with an override refund %, cancel a LocalRide ride or FriendlyRide trip (reason required) |
| SOS & Safety | Acknowledge and resolve SOS alerts; review user reports |
| Support Tickets | Reply, assign, change status and priority |
| Chatbot | View answers and test the chatbot (editing is Super Admin) |
| Payments & Refunds | View payments, refunds and reconciliation (refunds are started by a Super Admin) |
| Notifications | View templates and the delivery log |
| Audit Logs | View the full audit log |
| System Configuration | View settings |

Not available: Reports, Cities, Service Areas, Pricing, Settlements, Subscriptions, Bonuses, Offers, Insurance, Languages, Roles & Permissions.
A direct address shows **No permission** and the API returns 403.

![Direct address to Pricing: no permission](images/support-pricing-no-permission.jpg)

# 4. Support tickets

![Support tickets](images/support-support.jpg)

**Where tickets come from:** customers, drivers and operator staff create them in the app (Profile → Help and support → My tickets), on the website
(`/support`) or from the chatbot when it cannot answer. Categories: BOOKING, PAYMENT, CANCELLATION, REFUND, TICKET, SUBSCRIPTION, EARNINGS,
DOCUMENTS, RIDE, OTHER. A ticket can be linked to a booking or ride.

**Step by step:**
1. Support Tickets → filter **Status** (OPEN first), **Category**, **Assigned** (mine or all).
2. **Open** a ticket to read the thread.

   ![A ticket thread](images/support-ticket-open.jpg)

3. **Assign to me** (or assign to another Support Admin; tickets can only be assigned to support staff).
4. Type in **Reply** and send. The first staff reply moves the ticket from OPEN to IN_PROGRESS and assigns it to you if nobody had it.
   The user gets an in-app notification.
5. **Change status** to RESOLVED or CLOSED and, if needed, change **priority** (NORMAL, HIGH, URGENT). Users cannot mark their own tickets urgent.
6. A customer reply on a RESOLVED ticket reopens it. A CLOSED ticket accepts no more messages.

**Example:** "Refund not received for booking BTB…". Look up the booking (Bookings & Rides → Bus → reference), check the payment and its refund
(Payments & Refunds → Details). If the refund is SUCCESS, reply with the refund reference and date. If it is pending or missing, assign the ticket
to a Super Admin colleague in a note and set priority HIGH.

# 5. SOS alerts and safety reports

![SOS and safety](images/support-sos.jpg)

RideBooking records an SOS and alerts people; it is **not** an emergency service. The app always shows the emergency number (setting
`support.emergency_number`, 112).

1. Open alerts are listed first with the time, user, ride and last location (map link).
2. **Open** → **Acknowledge** (the user is told someone has seen it). Call the user or the emergency number as your process says.
3. **Resolve** with a required note when the situation is over. The user can also mark themselves safe in the app.
4. Trusted-contact alerts are listed with channel and status. In testing they are written to the server log (`LOG_TEST`); real SMS is BLOCKED until an
   SMS provider is set up.

User reports (lower table): reasons UNSAFE_DRIVING, RUDE_BEHAVIOUR, HARASSMENT, FRAUD, NO_SHOW, OTHER. **Review** → REVIEWED, ACTION_TAKEN or
DISMISSED with a note. If action is needed, suspend the account from Customers or restrict the driver from Drivers.

# 6. Chatbot

![Chatbot](images/support-chatbot.jpg)

Rule-based answers matched by keywords, per role (CUSTOMER, DRIVER, ADMIN) and language (English, Telugu, Hindi; English is used when a language
has no answer). **Test the chatbot** lets you ask a question as a role and language and see the answer. When nothing matches, the app offers to create a
ticket with a suggested category. Adding or changing answers is done by a Super Admin.

# 7. Looking things up

![Customers](images/support-customers.jpg)

* **Customers**: search by name or mobile; see roles and status; suspend with a reason (signs the person out everywhere at once).
* **Payments & Refunds**: payment status, method, purpose, refunds. Testing uses the SANDBOX simulator.

  ![Payments](images/support-payments.jpg)

* **Audit Logs**: who changed what and why.

  ![Audit logs](images/support-audit.jpg)

* **Notifications**: whether a message was "sent" (in testing: written to the log).

  ![Notifications](images/support-notifications.jpg)

# 8. Data flow, permissions and security

* Tickets: `support_tickets`, `ticket_messages`; notifications: `notifications`; SOS: `sos_incidents`, `sos_contact_alerts`; reports: `user_reports`;
  blocks: `user_blocks`; chatbot: `chatbot_intents`.
* APIs: `/api/admin/support/tickets/**`, `/api/admin/sos/**`, `/api/admin/safety/reports/**`, `/api/admin/chatbot/intents` (view),
  `/api/admin/payments` (view), `/api/admin/audit-logs`.
* Users see only their own tickets; staff see all. Status, assignment, SOS acknowledge and resolve, report reviews and suspensions are audited.
* Support Admins cannot change prices, settings, roles, offers, cities or areas, and cannot start refunds or approve drivers (403 from the server).

# 9. Common errors and troubleshooting

| Message or code | Meaning | What to do |
|---|---|---|
| `NOT_SUPPORT_STAFF` | Tried to assign a ticket to someone who is not support staff | Pick a Support or Super Admin |
| `NOTE_REQUIRED` | Resolve or review without a note | Write what was done |
| `SOS_NOT_OPEN` | The alert was already resolved | Refresh the list |
| `MESSAGE_REQUIRED` | Empty reply | Type a message |
| Ticket does not accept messages | It is CLOSED | Ask the user to create a new ticket |
| Routes page shows an error | Known gap: menu shows Routes for Support Admin but `/api/admin/bus/routes` allows Super and City Admin only | Ask a Super Admin, or see the operator's routes in Bookings |
| Nothing arrives by SMS | Testing writes SMS to the server log | Expected until an SMS provider is connected |

# 10. Implemented, pending and blocked

| Feature | Status |
|---|---|
| Tickets (create, reply, assign, status, reopen, close, notifications, audit) | IMPLEMENTED AND TESTED (`SupportTicketIT`) |
| SOS raise, acknowledge, resolve, trusted contacts, mark safe | IMPLEMENTED AND TESTED (`SafetyIT`), alerts log-only |
| User reports and blocks | IMPLEMENTED AND TESTED |
| Chatbot in English, Telugu, Hindi with ticket fallback | IMPLEMENTED AND TESTED (`ChatbotIT`) |
| Routes page for Support Admin | PENDING: the menu entry and the API rule disagree (section 9) |
| Real SMS, push and email to users and trusted contacts | BLOCKED: needs SMS (DLT registration), email and Firebase accounts |
| Live chat with agents | PENDING (not built; tickets and chatbot only) |
