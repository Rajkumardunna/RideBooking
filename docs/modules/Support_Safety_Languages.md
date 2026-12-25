# Support, Safety, Chatbot, Languages, App Config, Live Updates, Admin Dashboard

Simple English. Backend only (apps and dashboards use these APIs). Last updated: 11-Dec-2026.

Database scripts: `backend/src/main/resources/db/migration/V4__support_i18n.sql` (tables) and
`V4_1__chatbot_translations_seed.sql` (chatbot answers + English/Telugu/Hindi texts).
These are product content, not test data, so they also load in production.

---

## 1. Support tickets

**Purpose:** customers, drivers and operator staff ask for help; support staff answer.

**How it works**
- A user creates a ticket with a category: BOOKING, PAYMENT, CANCELLATION, REFUND, TICKET,
  SUBSCRIPTION, EARNINGS, DOCUMENTS, RIDE, OTHER. They can link it to a booking/ride (`relatedType`, `relatedId`).
- `asRole` = CUSTOMER (default), DRIVER or OPERATOR. DRIVER/OPERATOR only if the user really has that role.
- Users cannot mark their own ticket URGENT (SOS is the urgent channel). Staff can change priority.
- Messages form a thread. A staff reply moves OPEN → IN_PROGRESS and assigns the ticket to that staff member if nobody has it yet.
- A customer reply on a RESOLVED ticket reopens it (OPEN). CLOSED tickets accept no more messages.
- The user gets an in-app notification (`SUPPORT_UPDATE`) on creation, staff reply and status change.
- Status and assignment changes are in the audit log.

**Who can do what:** users see only their own tickets. Super Admin and Support Admin see all tickets.
City Admin has no ticket access (tickets have no city).

**APIs**
| Method | Path | Who |
|---|---|---|
| POST | `/api/support/tickets` | logged-in user |
| GET | `/api/support/tickets` | own tickets |
| GET | `/api/support/tickets/{id}` | owner (ticket + messages) |
| POST | `/api/support/tickets/{id}/messages` | owner |
| POST | `/api/support/tickets/{id}/close` | owner |
| GET | `/api/admin/support/tickets?status=&category=&mine=true` | Super/Support Admin |
| GET | `/api/admin/support/tickets/{id}` | Super/Support Admin |
| POST | `/api/admin/support/tickets/{id}/reply` | Super/Support Admin |
| POST | `/api/admin/support/tickets/{id}/assign` `{assigneeId?, reason}` | Super/Support Admin (only to support staff) |
| POST | `/api/admin/support/tickets/{id}/status` `{status?, priority?, note?}` | Super/Support Admin |

Files: `support/SupportService.java`, `support/SupportController.java`, `support/SupportEntities.java`, `support/SupportRepositories.java`.

---

## 2. SOS (emergency alert)

**Important:** RideBooking records the SOS and alerts people. It is **not** an emergency service and
does not promise that anyone will respond. The app always shows the emergency number
(setting `support.emergency_number`, default **112**) and the text key `sos.notice`.

**How it works**
- The user presses SOS with location (and the ride, if any). An incident `SOS…` is created with status OPEN.
- Every trusted contact gets an SMS alert with a map link. Each alert is saved in `sos_contact_alerts`
  with provider and status. **Testing build:** the SMS provider is `LOG_TEST` – the message is only written
  to the server log, it is not really sent. In production without an SMS provider the alert is saved as FAILED.
- The user can send new locations (`/location`) and say "I am safe" (`/safe`).
- Support/Super Admin sees open SOS first, acknowledges it (user is told), then resolves it with a required note.
- Raise, acknowledge, resolve and "marked safe" are all in the audit log.

**APIs:** `POST /api/sos`, `GET /api/sos`, `POST /api/sos/{id}/location`, `POST /api/sos/{id}/safe`,
`GET /api/admin/sos?status=`, `GET /api/admin/sos/{id}`, `POST /api/admin/sos/{id}/acknowledge`, `POST /api/admin/sos/{id}/resolve`.
City Admin cannot see SOS (incidents have no city yet).

## 3. Trusted contacts

Up to **5** per user (error `TRUSTED_CONTACT_LIMIT`). Indian 10-digit mobile numbers. Same number cannot be added twice.
APIs: `GET/POST /api/safety/trusted-contacts`, `DELETE /api/safety/trusted-contacts/{id}`.

## 4. Block and report

- **Block:** `POST /api/safety/blocks {userId, reason}`, `DELETE /api/safety/blocks/{userId}`, `GET /api/safety/blocks`.
  Blocking twice is harmless. You cannot block yourself.
  Other modules must call `SafetyService.isBlocked(a, b)` (true if either blocked the other) before matching a
  driver with a passenger or accepting a carpool request.
- **Report:** `POST /api/safety/reports {reportedUserId, rideType?, rideId?, reason, details}`.
  Reasons: UNSAFE_DRIVING, RUDE_BEHAVIOUR, HARASSMENT, FRAUD, NO_SHOW, OTHER. `GET /api/safety/reports` shows my reports.
- **Admin review:** `GET /api/admin/safety/reports?status=`, `POST /api/admin/safety/reports/{id}/review {status, note}`
  with status REVIEWED, ACTION_TAKEN or DISMISSED and a required note (audited).
  Suspending the user is a separate action in User Management.

Limitation: the ride id in a report is not checked against the ride tables (those belong to other modules).

---

## 5. Chatbot (help assistant)

**How it works:** rule-based. Each answer has a role (CUSTOMER, DRIVER, ADMIN), a topic, a language and
keywords. The user's message is compared with the keywords; the best match wins (longer keywords count more).
If the language has no answers, English is used. If nothing matches, the reply has `offerTicket: true`
and the fallback text (translation key `chatbot.fallback`), so the app can offer "Create support ticket"
with `suggestedCategory`.

- Customers: booking, payment, cancellation, refund, ticket.
- Drivers (only users with the DRIVER role): subscription, earnings, documents, ride support.
- Admins (Super/City/Support): reports, operations, subscription information.
- Answers explain steps and screens. They never state facts about a specific booking or refund.
- Seeded in English, Telugu and Hindi (Admin answers: English, plus Telugu/Hindi for reports).

**APIs:** `POST /api/chatbot/ask {message, role?, language?}`, `GET /api/chatbot/topics?role=&language=`.
**Chatbot Management (Admin):** `GET /api/admin/chatbot/intents` (Super/Support Admin),
`POST`, `PUT /{id}`, `DELETE /{id}` (Super Admin, reason required, audited).

---

## 6. Languages and translations

- English, Telugu, Hindi are on. The other Scheduled Languages are listed but off until translated.
- **Draft → publish:** an Admin edit is saved as a draft (`draft_value`). Users still see the old text.
  "Publish" for a language makes all its drafts live at once.
- **Fallback:** a key missing in a language is taken from English.
- City-wise default language (City Admin only for their cities).
- The default language cannot be switched off; a disabled language cannot become the default.

**Public:** `GET /api/public/languages`, `GET /api/public/i18n/{lang}` (404 for a disabled language).
**Admin:** `GET /api/admin/languages`, `PUT /api/admin/languages/{code} {enabled?, sortOrder?, reason}`,
`POST /api/admin/languages/{code}/default {reason}`, `PUT /api/admin/languages/city-default/{cityId} {languageCode, reason}`,
`GET /api/admin/translations?lang=&q=`, `PUT /api/admin/translations {languageCode, key, value}`,
`DELETE /api/admin/translations/{id} {reason}`, `POST /api/admin/translations/{lang}/publish {reason}`,
`GET /api/admin/translations/{lang}/export`, `POST /api/admin/translations/{lang}/import {entries, reason}`.
Changes (except plain draft saves) are audited. Seeded keys: `chatbot.*`, `sos.*`, `support.ticket_created`,
`error.<CODE>` for common API error codes, `common.ok/cancel/retry`.

Note: the mobile app also has its own built-in texts (Flutter ARB files). The server bundle lets Admin
fix or add texts without a new app version.

---

## 7. App configuration

`GET /api/public/app-config` (no login). Returns: app name, BookTheBus brand, developer credit
"Developed by Rajkumardhunna" (editable in Admin > Website content > Footer; empty when off), environment (TESTING/PRODUCTION), minimum app version, default language,
enabled languages, theme default + approved accents (TEAL, INDIGO, CORAL, AMBER, EMERALD),
EverlastingLove intro (`enabled`, `ONCE_PER_DAY`), payment methods, payment provider + sandbox flag,
wallet flag (off), emergency number, support phone (only if set).
All values come from Admin settings, so changes need no new app build.

---

## 8. Live updates (WebSocket)

- Endpoint: `ws://<server>:8080/ws?access_token=<JWT>` using STOMP. Without a valid token the handshake gets 401.
- Personal messages: subscribe `/user/queue/<topic>` (for example `/user/queue/ride`).
- Shared messages: subscribe `/topic/<name>` (for example `/topic/bus-trip/15/location`).
- **For other modules:** inject `RealtimePublisher` and call
  `publishToUser(userId, "ride", payload)` or `publishToTopic("bus-trip/" + tripId + "/location", payload)`.
  It never throws. Apps should still poll the REST APIs as a fallback.
- Limitation: in-memory broker = one backend server. With several servers use a broker relay (Redis/RabbitMQ).

Files: `realtime/WebSocketConfig.java`, `realtime/RealtimePublisher.java`.

---

## 9. Admin dashboard summary

`GET /api/admin/dashboard/summary` (any admin). Users, bus bookings, local rides, FriendlyRide trips,
revenue (successful payments, gross, refunded), refunds pending/completed, open SOS, open tickets,
open user reports, pending driver verifications, pending operator approvals.
Each module table is checked first; if a module is missing, its numbers are `null` and listed in `notAvailable`.
**City Admin:** only numbers that can be filtered by `city_id` are shown; all others are hidden.
Note: the API leaves out empty (null) fields, so a hidden or unavailable number is simply **missing** from the JSON.

Assumed table names from other modules: `bus_bookings`, `local_rides`, `fr_trips`, `driver_profiles`, `bus_operators`
(status values PENDING/MORE_INFO/...). If those modules use other names, update `AdminDashboardController`.

---

## 10. Tests

Test classes: `support/SupportTicketIT`, `support/SafetyIT`, `support/ChatbotIT`, `i18n/I18nIT`,
`appconfig/AppConfigAndDashboardIT`, `realtime/RealtimeIT` (real embedded PostgreSQL, full app).

| Area | What is checked |
|---|---|
| Tickets | create, owner-only view, staff list/reply/status, reopen on reply, close, no reply after close, audit, notification, City Admin blocked, driver role check, assign only to support staff |
| SOS | raise with location, contact alert saved (LOG_TEST), location update, admin acknowledge (once), resolve needs note, audit trail, City Admin/customer blocked, user "safe" |
| Contacts | max 5, owner-only delete, phone validation |
| Block/report | self-block refused, idempotent block, unblock, report reasons, admin review with note, customer cannot review |
| Chatbot | English/Telugu/Hindi matches, fallback with ticket offer (en/te), role enforcement, admin topic answers, Admin CRUD + audit, Support Admin cannot edit |
| Languages | public list/bundles, disabled language 404, draft hidden until publish, English fallback, export/import, default rules, City Admin city scope |
| App config | all fields, follows Admin setting change |
| Dashboard | Super Admin numbers, City Admin hidden numbers, customer blocked |
| WebSocket | no token / bad token → 401, valid token passes security; publisher never throws |

**Results (11-Dec-2026, full backend tree, embedded PostgreSQL):**
SupportTicketIT 3/3, SafetyIT 4/4, ChatbotIT 4/4, I18nIT 3/3, RealtimeIT 2/2 passed.
AppConfigAndDashboardIT: 2/3 in the first run (test expected `null` but the API omits null fields); test corrected
and re-run – see `builds/reports/mvn-support.log` and `docs/13_Testing_Report.md` for the final number.

Fixed during testing: nested entity classes need an explicit `@Entity(name = "...")`, otherwise JPQL such as
`select s from SosIncident s` fails at start-up.

## 11. Status

| Feature | Status |
|---|---|
| Support tickets | COMPLETED (backend; tested) |
| SOS + trusted contacts | COMPLETED in backend with log-only alerts; real SMS delivery BLOCKED (needs SMS provider account) |
| Block / report | COMPLETED (backend; tested). Matching modules must still call `isBlocked` |
| Chatbot | COMPLETED (backend; tested) |
| Languages / translations | COMPLETED (backend; tested). Only en/te/hi translated |
| App config | COMPLETED (backend; tested) |
| WebSocket live updates | IMPLEMENTED (handshake security tested; message delivery to a real STOMP client not tested yet) |
| Dashboard summary | COMPLETED (backend; tested) – table names of other modules assumed, see section 9 |

## 12. Known limitations

- SOS alerts and notifications are written to the server log in the testing build (no SMS/push provider).
- SOS and tickets have no city, so City Admin cannot see them.
- Chatbot is keyword-based, not AI. Answers must be maintained by Admin.
- Only English, Telugu, Hindi texts exist; other languages need translators before switching on.
