# 12 – Security Documentation

Simple English. Last updated: 11-Dec-2026.

## 1. Login and sessions

| Item | How it works |
|---|---|
| Passwords | Stored only as a BCrypt hash (cannot be turned back into the password). 8–72 characters. |
| OTP | 6 digits, valid 5 minutes, max 5 wrong tries, max 5 OTPs per number per hour. Stored only as a hash. |
| Access token | JWT, signed with HMAC-SHA512, valid 60 minutes. |
| Refresh token | Random 48 bytes, valid 30 days, stored only as a SHA-256 hash, **changed on every use**. |
| Session check | Every request checks the database: logged-out sessions, suspended and deleted users are blocked **at once**, not after the token expires. Role changes also apply at once. |
| Device history | Each login is a session with device name, platform, IP, last use. The user can log out any device. |
| Password reset | With OTP; logs out all devices. |

## 2. Permissions

- Roles: CUSTOMER, DRIVER, OPERATOR, SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN.
- Checked **on the server**, in three layers: URL rules (`SecurityConfig`), method rules (`@PreAuthorize`),
  and ownership checks in services (you can only see your own booking, an operator only its own buses).
- City Admin: only assigned cities (`admin_city_scopes`, `AdminScope`).
- DRIVER and OPERATOR roles are given **only** by their approval flows, not by editing roles.
- Only Super Admin can change settings, roles and make manual refunds.

## 3. Input and API safety

- All request bodies are validated (phone format, lengths, ranges). Errors return a clear code.
- Rate limiting per IP: 20/min on login/OTP APIs, 600/min on other APIs (HTTP 429).
- Errors never show stack traces to the user.
- CORS only allows the dashboards' addresses.
- File uploads (driver documents): file type allow-list + content check + size limit, random stored names, download only by owner or admin.

## 4. Money safety

See `11_Payment_Integration_Guide.md`: idempotency keys, row locks, single success per order, refund limits, audit.
Seats: row locks so two people can never book the same seat.

## 5. Audit log

Sensitive changes are saved in `audit_logs`: who, what, old value, new value, reason, time, IP.
Examples: settings, roles, suspension, refunds, city changes, approvals, admin overrides.
Admin changes require a reason.

## 6. Privacy

- Account deletion: name, phone, email, birth date are removed; bookings/payments stay for accounting but no longer point to a person.
- Aadhaar is **not** collected.
- Phone numbers are masked in logs of the notification test sender.
- Location is used only during rides/trip sharing; share links expire.

## 7. Secrets

- No real secret is in the code or documents.
- `.env.example` lists the names only. Real values go in the server environment.
- The testing JWT key works **only** in the testing environment; production refuses to start without its own `RB_JWT_SECRET` (≥ 64 characters).
- Test accounts exist only in the testing database.

## 8. Environment separation

Testing and production use different profiles, databases, keys and providers. Testing data
scripts are in a separate folder that production never loads.

## 9. Known security gaps (to fix before Live)

| Gap | Plan |
|---|---|
| Rate limits and settings cache are in memory (one server only) | Move to Redis when running more than one server |
| No automated dependency/vulnerability scan yet | Add OWASP dependency check to the build |
| HTTPS | Must be done by the load balancer/reverse proxy in production |
| Database backups | Use managed PostgreSQL (AWS RDS) automatic backups + point-in-time recovery; test a restore |
| Monitoring | `/actuator/health` exists; add CloudWatch/alerts in production |
| Penetration test | Needed before Live release |

## 10. Admin account protection (22-Dec-2026)

- One-time codes of admin accounts are not returned to the sign-in screen, and the shared tester code never works for them.
- Optional 2-step sign-in for admins (password, then a code). Settings and the lock-out variable are in the Configuration Guide.
- City Admins see bus analytics, settlements and resale lists of their own cities only.
- A password change signs out other devices. Ad uploads have a daily limit per person.
