# 01 – Project Overview

Simple English. Last updated: 11-Dec-2026.

## What is RideBooking?

RideBooking is one app for travel in India. It has three services:

| Service | What it does |
|---|---|
| **BookTheBus** | Book bus tickets from many bus operators. Choose seats, pay, get a QR e-ticket. |
| **FriendlyRide** | Share a car between cities with other people going the same way. The driver and passengers share the cost. Free during launch. |
| **LocalRide** | Book a bike, auto or cab for a trip inside one city. |

Developed by Rajkumardunna.

## Who uses it?

| User | Uses | What they do |
|---|---|---|
| Customer | Mobile app | Books buses, carpools and local rides |
| Driver | Mobile app (driver mode) | Gives local rides or carpool trips. Must be verified first. |
| Bus operator staff | Operator web dashboard | Manages buses, routes, trips, bookings, boarding |
| Super Admin | Admin web dashboard | Controls everything |
| City Admin | Admin web dashboard | Controls only their own cities |
| Support Admin | Admin web dashboard | Helps customers: tickets, SOS, refunds view |

One person can be a customer and a driver with the same account.

## Main parts

See `04_Technical_Architecture.md`. In short: one Java backend, one PostgreSQL database,
one Flutter mobile app, two React web dashboards.

## Current stage

We are building the **Testing APK**. It uses:

- a separate testing database with sample data,
- a **sandbox** payment simulator (no real money),
- log-only SMS/email/push (no real messages are sent),
- fixed test accounts.

The **Live APK will not be built** until the user tests and approves the Testing APK
(see `18_Build_And_Release_Guide.md`).

## Where to read next

| If you want to… | Read |
|---|---|
| See what each feature does and its status | `03_Feature_Implementation_Report.md` |
| Set up and run the project | `README.md`, `14_Deployment_Guide.md` |
| Know what is not finished | `16_Known_Issues.md` |
| See all changes so far | `17_Development_Change_Log.md` |
