# 24 – Splash Animation and Branding Text

## 0. Update 17-Dec-2026: "Route of stars" splash, English words that change

Chosen by the owner from animated samples. What changed in the Android app:

- **Picture:** a starry sky whose colours follow the phone's clock (morning violet-pink, afternoon teal, evening
  plum, night deep navy). A glowing green route travels between Hyderabad, Warangal, Vizag, Vijayawada, Tirupati and
  Kurnool; each city glows and pulses. Code: `mobile-app/lib/features/intro/route_stars_scene.dart`.
  The earlier evening road scene is kept: the server can ask for it with `splash.scene = ROAD` (no setting row yet;
  default is `ROUTE_STARS`).
- **Words are English in every app language** (owner's choice). Code: `mobile-app/lib/core/splash_messages.dart`.
  - Greeting + line by time of day: morning 5–11 "Good morning! / A fresh road, a fresh start.", afternoon 11–16
    "Good afternoon! / Stay cool, ride easy. We will get you there.", evening 16–20 "Good evening! / Someone at home
    is waiting for you.", night 20–5 "Travelling tonight? / Rest easy and travel safe."
  - Blessing line: a new one on **every app open** (the 28 English journey quotes, none repeated until all are shown,
    never the same twice in a row). Faith-inspired lines follow the user's faith-quotes setting. The open count is
    kept on the phone (`splashLaunches`); the daily welcome repeats the line the start-up splash just showed.
  - Why it never changed before: the splash showed two fixed texts (`brand_tagline`, `brand_devotional`); only the
    daily welcome had changing quotes, and those changed once a day.
- Super Admin BRANDING text (`branding.tagline`, `branding.devotional`, `branding.journey_tagline`) still replaces
  the line, as before; `branding.devotional.enabled=false` hides the blessing line.
- Tests: `mobile-app/test/splash_test.dart` (time of day, blessing rotation, open counter, scene choice, English only).


Simple English. Written 14-Dec-2026 (app 0.3.0 build 6). Android app only (the web portals do not have a splash).

## 1. What the user sees ("Journey Begins", premium road scene, redesigned 14-Dec-2026)

1. The existing RideBooking logo (unchanged `BrandMark`) glows over an evening city: dusk sky, a two-layer skyline with
   lit windows (slow parallax) and a road with kerb, lane marks and edge line.
2. All four vehicle types are on screen together from the first frame, drawn as realistic side views with metallic
   paint, glass, rotating wheels, headlights, tail lights and soft ground shadows:
   - far lane, driving right: a bus and a motorbike with rider (slightly smaller and hazier: depth);
   - near lane, driving left: a car and an auto-rickshaw.
3. Real-world proportions: bus 11 m, car 4.4 m, auto 2.7 m, motorbike 2.1 m. No icons, no pins, no dotted route lines.
4. Each lane moves a quarter of the screen width and eases to a stop after 8 seconds; no vehicle ever leaves the screen.
5. The brand text fades in below the logo, one line after another: name, services line, tagline, devotional line,
   gold divider, closing line. Text always stays above the traffic.
6. The app moves on **as soon as start-up is finished**. It never waits for the animation to end.

Everything is drawn in one `CustomPainter` (no images, no icon glyphs, no new packages or fonts).
Frame strip: `ridebokking-dev-work/splash/premium-road-splash-frames.png` (Flutter test renderer; text shows as blocks there
because the test renderer has no real fonts).

Where it appears:
- **Start-up splash** (`SplashScreen` in `lib/app.dart`): while the app loads its settings. On a fast phone this can be under a second, so only the start of the animation shows. That is by design.
- **Daily welcome** (`IntroScreen`, at most once a day, Admin switch `app.intro.everlasting_love.enabled`): the full animation, plus today's journey thought and a Continue button. It continues by itself after the animation length + 1.4 s, or at once with a tap.

## 2. Default text (built in, English / Telugu / Hindi)

| Field | English default | Translation key |
|---|---|---|
| Brand name | RideBooking | – (setting `branding.app_name`) |
| Services line | BookTheBus · FriendlyRide · LocalRide | – (from the server's service list) |
| Tagline | Every journey has a purpose. | `brand_tagline` |
| Devotional line | May God's blessings travel with you. | `brand_devotional` |
| Closing line | YOUR JOURNEY. YOUR DESTINATION. | `brand_journey_tagline` |

Telugu and Hindi texts are in `mobile-app/assets/l10n/app_te.arb` and `app_hi.arb`. **They are first drafts by the developer
and should be checked by a native speaker.** Admin-published translations (Languages page) can also replace them.

## 3. Changing the text (Super Admin only)

Admin portal → System Configuration → category **BRANDING**. Every change needs a reason and is written to the audit log.
City Admin, Support Admin and app users cannot change it (server rule, tested).

| Setting | Meaning |
|---|---|
| `branding.app_name` | Brand name (cannot be empty) |
| `branding.tagline`, `.te`, `.hi` | Tagline for all languages / Telugu only / Hindi only. `-` = built-in text |
| `branding.devotional`, `.te`, `.hi` | Devotional line, same rules |
| `branding.devotional.enabled` | `true`/`false`: show the devotional line |
| `branding.journey_tagline`, `.te`, `.hi` | Closing line, same rules |

Rules checked by the server: 1–120 characters, no `<` or `>`. A person who turned off "faith-inspired quotes" in the app's
settings also does not see the devotional line.

The phone keeps the last values it received, so a change shows from the **next** app start (the first start after
install uses the built-in text).

## 4. Animation settings (Super Admin, category SPLASH)

| Setting | Default | Allowed |
|---|---|---|
| `splash.animation.enabled` | true | true / false (false = still final layout) |
| `splash.animation.duration_ms` | 2600 | 1500–6000 |
| `splash.animation.vehicles` | CAR,BUS,BIKE,AUTO | any subset of those four (each keeps its own lane) |
| `splash.animation.route_style` | DASHED | Road look: DASHED (broken lane line), SOLID (solid line), GLOW (adds headlight beams) |
| `splash.animation.reduced_motion` | STATIC | STATIC (no movement) or FADE (short fade-in) |
| `splash.animation.low_end_fallback` | SIMPLE | SIMPLE (logo glow + text only) or STATIC |

**Reduced motion:** when the phone's accessibility setting asks for less motion ("Remove animations"), the app follows
`reduced_motion`. **Slow phones:** the app measures the first 12 frames; if they average more than 28 ms it switches to
`low_end_fallback`. The animation uses one controller and one painter; it is freed the moment the splash is left.

## 5. Code

| Part | File |
|---|---|
| Settings rows | `backend/.../db/migration/V9__branding_splash_settings.sql` |
| Server config + validation | `backend/.../appconfig/BrandingConfig.java` (used by `/api/public/app-config` → `branding`, `splash`) |
| App model, overrides, device cache | `mobile-app/lib/core/branding.dart` |
| Animation | `mobile-app/lib/features/intro/journey_splash.dart` |
| Tests | `BrandingConfigIT` (4), `mobile-app/test/splash_test.dart` (13) |

## 6. Names and labels customers see

- Launcher name is exactly **RideBooking** on Android (`AndroidManifest.xml`) and iOS (`CFBundleDisplayName`).
  The application id stays `com.ridebokking.test` (not changed).
- No customer- or staff-facing screen shows DEV, TEST, TESTING, "Testing server" or "RideBooking DEV": splash, login, OTP
  notices, payment screens, About, notifications, the three web portals. The server environment is still reported by
  `/api/public/app-config` (`environment`) and used internally (profiles, OTP test tooling, sandbox payments, Render config).
- The web environment badge now only appears when the server cannot be reached ("Server unreachable").
- The admin page for one-time codes is **Verification Codes** (`/verification-codes`, Super Admin and Support Admin).
  It only returns codes on DEV/testing servers in TEST OTP mode (server rule unchanged).
- Simulated payments say "Simulated payment: no money is charged" instead of "test payment".
- Developer line (default "Developed by Rajkumardhunna"; Super Admin changes it or turns it off in Admin > Website content > Footer) stays only in the app's About dialog, the staff portals' sidebars/sign-in pages and the
  customer website footer; it is not on the splash, login or profile screens.
- Tests: `mobile-app/test/guest_and_branding_test.dart` (every en/te/hi text is checked for environment words),
  `admin-web/src/test/routing.test.tsx`, the `envbadge`, `api` and `signin` tests in each web app.

## 7. Guest mode (mobile app)

Login screen offers: Password sign-in, OTP sign-in (switch), Forgot password, Create account and **Continue as Guest**.
A guest can browse Home, BookTheBus search and seats, FriendlyRide and LocalRide. Booking, payment, My Trips, Alerts,
support tickets, saved places and the account need sign-in: a sheet explains why and offers Sign in, Create account or
Keep exploring. After a successful sign-in the action the guest started continues (for example the booking), without
starting over. The server still requires a signed-in user for every booking, payment and trip endpoint; guest mode
changes only what the app shows. Test: "guest: protected action asks to sign in, then continues after a successful sign-in".

## 8. Admin portal address (one Main Admin Portal)

- Super Admin, City Admin and Support Admin all sign in at the admin site's `/`; the role decides the dashboard and menu.
  The old addresses `/super-admin`, `/city-admin` and `/support-admin` still get an entry page and lead to that sign-in.
- Every menu page is built as its own entry page (`dist/<page>/index.html` and `dist/<page>.html`, same app), so a
  direct link or a browser refresh works on any static host, even without a rewrite rule. Role checks are unchanged.
- Recommended on Render static sites as well: Redirects/Rewrites → Rewrite `/*` → `/index.html` (covers dynamic pages
  such as the customer `/share/:token` and `/bus/trip/:id`). This is a Render setting for the project owner.
- Hosted web builds must be built with `VITE_API_BASE=https://<api host>`; otherwise they call `http://<host>:8080`.
- The mobile app shows staff a link to the admin (or operator) portal only when the server sends one: set `RB_PUBLIC_ADMIN_WEB_URL` and
  `RB_PUBLIC_OPERATOR_WEB_URL` (https) on the backend. Without them no link is shown on hosted servers (no localhost links).

## 9. Not verified yet

- Not seen on a physical phone or a low-end device; frames were checked with the Flutter test renderer only.
- iOS: same Flutter code, but not built (needs a Mac with Xcode and an Apple developer account).
