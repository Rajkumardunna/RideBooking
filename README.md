# RideBokking

One app for travel:

- **BookTheBus** – bus ticket booking
- **FriendlyRide** – intercity carpooling (free during launch)
- **LocalRide** – bike, auto and cab rides inside a city

Developed by Rajkumardunna.

> Status: **Testing build in progress.** Not for public release. See `docs/03_Feature_Implementation_Report.md`
> for what is done and `docs/16_Known_Issues.md` for what is not.

## Folders

| Folder | What is inside |
|---|---|
| `backend/` | Java 21 + Spring Boot API (all business logic) |
| `mobile-app/` | Flutter app for Android and iOS (customer + driver) |
| `admin-web/` | Admin dashboard (React + TypeScript) |
| `operator-web/` | Bus operator dashboard (React + TypeScript) |
| `customer-web/` | Customer website: BookTheBus, FriendlyRide, LocalRide (React + TypeScript) |
| `database/` | Database notes, copies of the schema scripts, seed data notes |
| `infrastructure/` | Deployment files (AWS-ready) |
| `tests/` | Cross-module test plans and API test scripts |
| `docs/` | All documentation (simple English) |
| `builds/testing/` | Testing APK files |
| `builds/reports/` | Build and test logs/reports |
| `scripts/` | Helper scripts to build and run |

## Tools needed (on this PC they are in `D:\DevTools`)

| Tool | Version | Where |
|---|---|---|
| Java JDK | 21 | `D:\DevTools\jdk21` |
| Maven | 3.9 | `D:\apache-maven-3.9.6` |
| Flutter | 3.50.3 | `D:\DevTools\flutter` |
| Android SDK | 36 | `%LOCALAPPDATA%\Android\Sdk` |
| Node.js | 18+ | installed |

PostgreSQL does **not** need to be installed for testing: the backend starts its own
PostgreSQL (the real database program, downloaded by Maven).

## Quick start (testing environment)

1. **Start the backend**
   ```
   powershell -File scripts\run-backend.ps1
   ```
   It listens on `http://localhost:8080`. The first start takes a few minutes (it creates the database).
2. **Run the admin dashboard**: `cd admin-web` then `npm install` and `npm run dev`
3. **Run the operator dashboard**: `cd operator-web` then `npm install` and `npm run dev`
   **Run the customer website**: `cd customer-web` then `npm install` and `npm run dev`, then open `http://localhost:5175`.
   Anyone can search and look around as a guest; signing in is asked for only when booking.
4. **Install the testing APK** from `builds/testing/` on an Android phone or emulator.
   In the app, open *Settings → Server address* and enter your PC address, for example `http://192.168.1.10:8080`.
   (The Android emulator uses `http://10.0.2.2:8080` automatically.)

## Test accounts (testing environment only)

Password for all: `Test@12345` – OTP for all: `123456`

| Role | Mobile |
|---|---|
| Super Admin | 9000000001 |
| City Admin (Hyderabad) | 9000000002 |
| Support Admin | 9000000003 |
| Bus operator owner | 9000000010 |
| Bus boarding staff | 9000000011 |
| Customer (male) | 9000000020 |
| Customer (female) | 9000000021 |
| Driver – bike / auto / cab / carpool | 9000000030 / 31 / 32 / 33 |

These accounts exist only in the testing database. They are never created in production.

## Run the backend tests

```
powershell -File scripts\backend-mvn.ps1 -Goals test
```
The log is written to `builds\reports\mvn-target.log`.

## Documentation

Start with `docs/01_Project_Overview.md`.
