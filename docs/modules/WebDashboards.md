# Web Dashboards (Admin + Bus Operator)

Simple English. Last updated: 12-Dec-2026. Testing build.

| App | Folder | Dev address | Who |
|---|---|---|---|
| Admin dashboard | `admin-web/` | http://localhost:5173 | Super Admin, City Admin, Support Admin |
| Bus Operator dashboard | `operator-web/` | http://localhost:5174 | Operator owner, manager, booking staff, boarding staff |

User guides: `docs/10_Admin_Dashboard_Guide.md`, `docs/09_Bus_Operator_Guide.md`.

## 1. Stack

- Vite 5 + React 18 + TypeScript 5 (strict), react-router 6. Versions are pinned to work on **Node 18** (this PC has Node 18.20.8).
- No UI library: own design system in `src/ui/styles.css` (CSS variables, light / dark / system theme, accents TEAL, INDIGO, CORAL, AMBER, EMERALD, responsive sidebar that becomes a drawer on small screens).
- Tests: Vitest 2 + Testing Library + jsdom.
- Server address: `VITE_API_BASE` (default `http://localhost:8080`, see `.env.example`). The backend allows CORS from `localhost:*`.
- Both apps show an orange **TESTING** badge and the credit "Developed by Rajkumardunna".

## 2. Shared code (copied, kept identical in both apps)

| File | What it does |
|---|---|
| `src/lib/api.ts` | `ApiClient`: JWT in localStorage (`rb.admin.*` / `rb.operator.*`), bearer header, **on 401 one shared refresh (`/api/auth/refresh`) then retry**, logout when refresh fails, server errors → `ApiError(status, code, message)`, network failure → `NETWORK`. `blob()` downloads protected files (driver documents). `normalizePage` reads both Spring page shapes. |
| `src/lib/auth.tsx` | `AuthProvider` (reloads `/api/me` on start), `useAuth`, `RequireRole`, `useCan`, theme + accent. |
| `src/ui/components.tsx` | Formatters (₹, India time), `useAsync`, toasts, loading / empty / error / **"Not available yet"** states (404/405 → not available, 403 → no permission), badges, fields, modal, **ReasonDialog** (reason ≥ 3 characters), `DataTable` with pager, SVG `BarChart`, `KeyValues`. |
| `src/ui/resource.tsx` | `ApiTable` (paged list from a URL), `ActionButton` (asks reason, then runs), `RunButton`, schema forms with validation (`FormButton` / `FormModal`, optional reason). |
| `src/ui/policy.tsx` | Bus refund tiers (check + table + editor) and dynamic price rules (fields + checks). |
| `src/Login.tsx` | Mobile + password login with validation. Admin allows only admin roles; operator allows anyone and then checks `/api/operator/me`. |

## 3. Admin dashboard (25 sections)

Menu (`src/nav.ts`) – each item lists the roles that see it; the server checks again.

| Group | Sections | Main APIs |
|---|---|---|
| Overview | Dashboard, Reports | `/api/admin/dashboard/summary`, `/api/admin/users/stats`, `/api/admin/payments/reconciliation`, `/api/admin/bus/analytics` |
| People | Customers, Drivers, Vehicles, Bus Operators | `/api/admin/users*`, `/api/admin/drivers*`, `/api/admin/vehicles*`, `/api/admin/bus/operators*`, `/api/admin/bus/corporate*` |
| Network | Cities, Service Areas, Routes, Pricing | `/api/admin/cities`, `/api/admin/service-areas`, `/api/public/bus/popular-routes`, `/api/admin/localride/fares`, `/api/admin/bus/pricing-rules`, `/api/admin/bus/cancellation-policy` |
| Operations | Bookings & Rides, SOS & Safety, Support Tickets, Chatbot | `/api/admin/bus/bookings*`, `/api/admin/bus/trips/{id}/cancel`, `/api/admin/bus/resale`, `/api/admin/localride/rides*`, `/api/admin/friendlyride/trips*`, `/api/admin/sos*`, `/api/admin/safety/reports*`, `/api/admin/support/tickets*`, `/api/admin/chatbot/intents*`, `/api/chatbot/ask` |
| Money | Payments & Refunds, Settlements, Subscriptions, Bonuses, Offers, Insurance | `/api/admin/payments*`, `/api/admin/settlements*`, `/api/admin/bus/settlements*`, `/api/admin/subscriptions*`, `/api/admin/bonuses*`, `/api/admin/bus/offers*`, `/api/admin/bus/insurance-partners` |
| Platform | Languages, Notifications, Roles & Permissions, Audit Logs, System Configuration | `/api/admin/languages*`, `/api/admin/translations*`, `/api/admin/notification-templates`, `/api/admin/notifications`, `/api/admin/users/{id}/roles`, `/api/admin/audit-logs`, `/api/admin/settings*` |

Rules built into the pages:
- Every sensitive change asks for a **reason** (≥ 3 characters) that the server stores in the audit log.
- Refund amount cannot be more than what is left to refund, at most 2 decimals.
- Driver/vehicle/document REJECT, MORE_INFO and SUSPEND need a note; APPROVE does not.
- Bus override cancellation: whole-number refund 0–100% and at least one passenger.
- Offers: percent 1–100, flat > 0, end after start. LocalRide peak hours `HH:MM-HH:MM,…`.
- **Insurance** shows a red **BLOCKED** banner (no authorised partner / policy API). Partners are added inactive.
- SOS contact alerts sent by `LOG_TEST` are labelled "Not really sent (testing)".

## 4. Operator dashboard

Start: login → `GET /api/operator/me`. 403 → **registration page** (register with `POST /api/bus/operators/register`, or see pending / rejected / suspended message). Otherwise the menu is filtered by `staffRole`.

| Page | Roles | APIs |
|---|---|---|
| Account & Status | all (owner edits) | `/api/operator/me`, `PUT /api/operator/profile` |
| Buses | all (owner/manager edit) | `/api/operator/buses` |
| Seat Layouts (visual editor) | all (owner/manager create) | `/api/operator/layouts` |
| Routes & Stops | all (owner/manager create) | `/api/operator/routes`, `/api/public/cities` |
| Trips & Schedules (+ status, delay, location, passenger list, cancel) | all; create / cancel owner/manager | `/api/operator/trips`, `/trips/bulk`, `/trips/{id}/status`, `/location`, `/passengers`, `/cancel` |
| Prices & Cancellation | all; rules owner/manager; tiers owner | `/api/operator/pricing-rules`, `/api/operator/cancellation-policy` |
| Bookings | owner, manager, booking staff | `/api/operator/bookings` |
| Boarding Scan (QR text, scanner, optional camera) | owner, manager, boarding staff | `/api/operator/boarding/scan` |
| Analytics & Reports (CSV) | owner, manager | `/api/operator/analytics` |
| Settlements | owner, manager | `/api/operator/settlements` |
| Staff | owner, manager | `/api/operator/staff` |

The seat editor (`src/ui/SeatEditor.tsx`) generates rows × columns with an aisle, one or two decks, then lets staff rename seats, set seater / semi-sleeper / sleeper, window / aisle / middle and ladies-only. It checks unique numbers, one seat per cell and the 80-seat limit, then sends the server's `SeatSpec` shape (`row`/`col`).

## 5. How to run

```
cd admin-web      (or operator-web)
npm install --ignore-scripts      then: node node_modules\esbuild\install.js
npm run dev       Admin on 5173, Operator on 5174
npm test          unit tests (Vitest)
npm run build     type check (tsc) + production build into dist/
```
On this PC npm is slow and the shell stops commands after ~20 s, so `npm-install.cmd <name>`, `run-checks.cmd <name>` (tests + build), `run-build.cmd <name>` (build only) and `admin-web\run-all-checks.cmd` (both apps) run as separate processes and write logs to `builds/reports/<name>-npm.log`, `<name>-checks.log`, `<name>-build.log`.

## 6. Tests

| App | Test files | What they prove |
|---|---|---|
| admin-web | `api.test.ts`, `ui.test.tsx`, `modules.test.tsx` | Bearer header; refresh + retry on 401; one shared refresh for parallel calls; logout when refresh fails; error codes; network error; page normalising; 25 menu sections and role filtering; RequireRole; setting value checks; **setting change needs a reason** (no API call without it); **refund limits**; form validation; tables (rows, empty, "Not available yet"); every menu item has a page; driver decisions, override limits, offers, peak hours, translation import; Insurance BLOCKED banner. |
| operator-web | `api.test.ts`, `seat.test.tsx`, `operator.test.tsx` | Same API client tests; seat layout generation / validation; staff-role menu (boarding staff vs booking staff), RequireStaff; route, schedule, refund-tier and price-rule checks; QR normalising. |

Results are recorded in the final report and in `builds/reports/admin-checks.log` / `operator-checks.log`.

## 7. Server endpoints

Added on 12-Dec-2026 (IMPLEMENTED – backend test classes `BusRouteTripAdminIT` and `RideReportsIT` written; see doc 13 for whether they have run):

| Endpoint | Used by |
|---|---|
| `GET /api/admin/bus/routes` – all operators' routes with stops (Super Admin; City Admin only own cities) | Admin → Routes ("All operator routes" table) |
| `GET /api/admin/bus/resale` without `tripId` – newest 200 listings, optional `status` | Admin → Bus → Resale (trip id is now optional) |
| `PUT /api/operator/routes/{id}/active` – route off/on with reason; off only blocks new trips | Operator → Routes ("Turn off / Turn on") |
| `PUT /api/operator/trips/{id}` – fare any time; departure only while no seat is held or booked | Operator → Trips ("Edit") |
| `GET /api/admin/reports/localride` and `/friendlyride` – daily report, `format=csv` for download | Admin → Reports (LocalRide / FriendlyRide tabs, "Download CSV") |

Still missing:
- Operator: delete a seat layout; change the bus of a trip.
- Admin: driver list shows user id only – name/phone come from the driver detail call (a name in the list would need the server to include it).
- Excel (.xlsx) and PDF exports (CSV opens in Excel).

## 8. Blocked

- Travel insurance: no authorised partner / policy API.
- Real SMS / push (SOS contacts, passenger updates): testing uses log-only senders.
- Automatic bank payout of driver and operator settlements: no payout provider.
- Real payment gateway: sandbox simulator in testing.
