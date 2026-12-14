# 24 – Splash Animation and Branding Text

Simple English. Written 14-Dec-2026 (app 0.3.0 build 6). Android app only (the web portals do not have a splash).

## 1. What the user sees ("Journey Begins")

1. The existing RideBokking logo (unchanged `BrandMark`) in the centre of the dark navy screen, with a soft teal and gold glow.
2. A car, a bus, a bike and an auto leave from behind the logo one after another. Each follows its own curved,
   map-style route; the route line draws itself behind the vehicle (dashed by default).
3. Upper vehicles go to the upper corners. Lower vehicles swing out along the screen edges so they never cross the text.
4. Each route ends at a small gold location pin; the vehicle fades out there and the route steps back (dims).
5. The brand text fades in: name, services line, tagline, devotional line, gold divider, closing line.
6. The app moves on **as soon as start-up is finished**. It never waits for the animation to end.

Vehicle icons are the app's own Material icons (directions_car_filled, directions_bus_filled, two_wheeler,
electric_rickshaw) in round teal markers, so they look like map markers, not cartoons. No new packages, images or fonts.
Frame strip: `ridebokking-dev-work/splash/journey-splash-frames.png` (rendered by Flutter's test renderer).

Where it appears:
- **Start-up splash** (`SplashScreen` in `lib/app.dart`): while the app loads its settings. On a fast phone this can be under a second, so only the start of the animation shows. That is by design.
- **Daily welcome** (`IntroScreen`, at most once a day, Admin switch `app.intro.everlasting_love.enabled`): the full animation, plus today's journey thought and a Continue button. It continues by itself after the animation length + 1.4 s, or at once with a tap.

## 2. Default text (built in, English / Telugu / Hindi)

| Field | English default | Translation key |
|---|---|---|
| Brand name | RideBokking | – (setting `branding.app_name`) |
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
| `splash.animation.vehicles` | CAR,BUS,BIKE,AUTO | any order/subset of those four |
| `splash.animation.route_style` | DASHED | DASHED, SOLID, GLOW |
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
| Tests | `BrandingConfigIT` (4), `mobile-app/test/splash_test.dart` (11) |

## 6. Not verified yet

- Not seen on a physical phone or a low-end device; frames were checked with the Flutter test renderer only.
- iOS: same Flutter code, but not built (needs a Mac with Xcode and an Apple developer account).
