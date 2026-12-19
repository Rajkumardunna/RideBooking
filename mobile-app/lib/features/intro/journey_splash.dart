/// "Journey Begins" splash: the RideBooking logo glows over an evening city road. A bus and a motorbike travel
/// one way in the far lane, a car and an auto-rickshaw the other way in the near lane, all on screen together,
/// with headlights, shadows and a slowly moving skyline. Then the brand text settles in.
///
/// - Everything comes from [BrandingConfig] / [SplashConfig] (Super Admin settings, built-in translated defaults).
/// - Vehicles are drawn as vector side views in one CustomPainter (no images, no icon glyphs, no new packages).
/// - Reduced motion (phone accessibility setting): STATIC final layout or a short FADE, as configured.
/// - Slow phones: if early frames take too long, it switches to the configured fallback (SIMPLE or STATIC).
/// - It never holds the app back: the caller replaces it as soon as start-up is done, which disposes the
///   controller and the traffic ticker. Traffic eases to a stop after [SplashTraffic.driveSeconds].
library;

import 'dart:math' as math;

import 'package:flutter/foundation.dart' show ValueListenable;

import 'package:flutter/scheduler.dart';
import 'package:geolocator/geolocator.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/branding.dart';
import '../../core/prefs.dart';
import '../../core/route_places.dart';
import '../../core/splash_messages.dart';
import '../../ui/theme.dart';
import 'route_stars_scene.dart';

const _gold = Color(0xFFE7B75F);
const _mist = Color(0xFFB9C6D8);

/// How the splash is drawn right now.
enum SplashMode { full, simple, staticLayout, fade }

/// Chooses the mode from settings, the phone's reduced-motion setting and the slow-phone check.
SplashMode splashModeFor(SplashConfig c, {required bool reduceMotion, required bool lowEnd}) {
  if (!c.enabled) return SplashMode.staticLayout;
  if (reduceMotion) return c.reducedMotion == ReducedMotion.fade ? SplashMode.fade : SplashMode.staticLayout;
  if (lowEnd) return c.lowEndFallback == LowEndFallback.simple ? SplashMode.simple : SplashMode.staticLayout;
  return SplashMode.full;
}

/// Timeline (0..1 of the configured duration) for the logo glow, the traffic fade-in and the text.
class SplashTimeline {
  const SplashTimeline._();
  static const glowEnd = 0.18;

  /// Traffic fades in while the logo glows.
  static double traffic(double t) => Curves.easeOut.transform((t / 0.3).clamp(0.0, 1.0));

  /// Text fade-in for line [line] (0 = name, 1 = services, 2 = greeting, 3 = tagline, 4 = blessing, 5 = closing line).
  static double text(int line, double t) => ((t - (0.32 + line * 0.08)) / 0.2).clamp(0.0, 1.0);
}

/// Where a vehicle is on the road. [x] is the centre as a fraction of the screen width; [far] is the far lane.
class VehiclePlacement {
  const VehiclePlacement(this.x, {required this.far, required this.facingLeft});
  final double x;
  final bool far;
  final bool facingLeft;
}

/// Traffic plan: far lane (bus, motorbike) drives right, near lane (car, auto-rickshaw) drives left. All four
/// stay fully on screen together for the whole drive: each lane moves a quarter of the screen width, then eases
/// to a stop.
class SplashTraffic {
  const SplashTraffic._();

  /// Seconds of driving before the traffic eases to a stop (keeps the splash cheap and lets tests settle).
  static const driveSeconds = 8.0;

  /// How far each lane moves during the drive (fraction of the screen width).
  static const laneTravel = 0.25;

  /// Lane speed in screen widths per second at cruising speed.
  static double get laneSpeed => laneTravel / travelled(driveSeconds);

  /// Start position (vehicle centre, fraction of width), direction (+1 right, -1 left) and lane.
  static (double, double, bool) _plan(SplashVehicle v) => switch (v) {
        SplashVehicle.bus => (0.26, 1, true),
        SplashVehicle.bike => (0.64, 1, true),
        SplashVehicle.car => (0.78, -1, false),
        SplashVehicle.auto => (0.40, -1, false),
      };

  /// Distance travelled after [seconds]: full speed, then a smooth stop over the last two seconds.
  static double travelled(double seconds) {
    final s = seconds.clamp(0.0, driveSeconds);
    const brake = 2.0, cruise = driveSeconds - brake;
    if (s <= cruise) return s;
    final b = s - cruise;
    return cruise + b - b * b / (2 * brake);
  }

  static VehiclePlacement place(SplashVehicle v, double seconds) {
    final (x0, dir, far) = _plan(v);
    final x = x0 + dir * laneSpeed * travelled(seconds);
    return VehiclePlacement(x, far: far, facingLeft: dir < 0);
  }
}

class JourneySplash extends StatefulWidget {
  const JourneySplash(
      {super.key, this.footer, this.onAnimationDone, this.onRouteDone, this.countLaunch = false, this.tallFooter = false, this.clock});

  /// Shown under the closing line (a progress ring, or the welcome screen's quote and Continue button).
  final Widget? footer;
  final VoidCallback? onAnimationDone;

  /// Called once, when the Route of stars has travelled the whole loop back to Pothavaram (or at once when no
  /// route is animating: reduced motion, slow phone, the road scene). The start-up splash waits for this.
  final VoidCallback? onRouteDone;

  /// True for the start-up splash: this showing counts as one app open, so the next open gets the next blessing.
  /// The daily welcome passes false and repeats the blessing the start-up splash just showed.
  final bool countLaunch;

  /// The footer is tall (welcome screen quote and button): the route map is drawn smaller to leave it room.
  final bool tallFooter;

  /// Clock for the time-of-day words (tests); the phone's clock when null.
  final DateTime Function()? clock;

  @override
  State<JourneySplash> createState() => _JourneySplashState();
}

class _JourneySplashState extends State<JourneySplash> with TickerProviderStateMixin {
  late final AnimationController _c;
  late final Ticker _drive;
  final _driveSeconds = ValueNotifier<double>(0);
  final _frameMs = <double>[];
  bool _lowEnd = false;
  bool _timing = false;
  bool _started = false;
  int _launch = 0;
  bool _routeDoneSent = false;

  void _routeDone() {
    if (_routeDoneSent) return;
    _routeDoneSent = true;
    widget.onRouteDone?.call();
  }

  void _routeDoneSoon() => WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _routeDone();
      });

  /// Seconds the scene keeps moving: the road eases to a stop; the route keeps travelling a little longer.
  double _driveLimit = SplashTraffic.driveSeconds;

  @override
  void initState() {
    super.initState();
    _c = AnimationController(vsync: this)
      ..addStatusListener((s) {
        if (s == AnimationStatus.completed) widget.onAnimationDone?.call();
      });
    _drive = createTicker((elapsed) {
      final s = elapsed.inMicroseconds / 1e6;
      _driveSeconds.value = s;
      if (s >= routeFirstLoopDone) _routeDone();
      if (s >= _driveLimit) _drive.stop();
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    final app = context.read<AppState>();
    final cfg = app.config.splash;
    final shown = app.prefs.splashLaunches;
    _launch = widget.countLaunch ? shown : math.max(0, shown - 1);
    if (widget.countLaunch) app.prefs.setSplashLaunches(shown + 1);
    _places = routePlacesFor(app.prefs.splashState);
    if (widget.countLaunch) rememberSplashState(app.prefs);
    if (cfg.scene == SplashSceneStyle.routeStars) _driveLimit = 30;
    final mode = _mode(cfg);
    _c.duration = mode == SplashMode.fade ? const Duration(milliseconds: 450) : cfg.duration;
    if (mode != SplashMode.full || cfg.scene != SplashSceneStyle.routeStars) _routeDoneSoon();
    if (mode == SplashMode.staticLayout) {
      _c.value = 1;
      WidgetsBinding.instance.addPostFrameCallback((_) => widget.onAnimationDone?.call());
    } else {
      if (mode == SplashMode.full) {
        _watchFrames();
        _drive.start();
      }
      _c.forward();
    }
  }

  List<String> _places = routePlacesFor(null);

  SplashMode _mode(SplashConfig cfg) =>
      splashModeFor(cfg, reduceMotion: MediaQuery.maybeDisableAnimationsOf(context) ?? false, lowEnd: _lowEnd);

  /// Slow-phone check: if the first frames average more than 28 ms, switch to the configured fallback.
  void _watchFrames() {
    _timing = true;
    SchedulerBinding.instance.addTimingsCallback(_onTimings);
  }

  void _onTimings(List<FrameTiming> timings) {
    for (final t in timings) {
      _frameMs.add(t.totalSpan.inMicroseconds / 1000);
    }
    if (_frameMs.length < 12) return;
    _stopWatching();
    final avg = _frameMs.reduce((a, b) => a + b) / _frameMs.length;
    if (avg > 28 && mounted) {
      setState(() => _lowEnd = true);
      if (_drive.isActive) _drive.stop();
      _routeDone(); // the route stops moving on slow phones: do not keep the user waiting
      final cfg = context.read<AppState>().config.splash;
      if (cfg.lowEndFallback == LowEndFallback.staticLayout) {
        _c.value = 1;
      }
    }
  }

  void _stopWatching() {
    if (!_timing) return;
    _timing = false;
    SchedulerBinding.instance.removeTimingsCallback(_onTimings);
  }

  @override
  void dispose() {
    _stopWatching();
    _drive.dispose();
    _driveSeconds.dispose();
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final cfg = s.config.splash;
    final brand = s.config.branding;
    final lang = s.locale.languageCode;
    final mode = _mode(cfg);
    final accent = s.accent.color;
    // English words (owner's choice): time-of-day greeting, then a blessing that changes on every app open.
    // Super Admin text from the BRANDING settings still replaces a line.
    final now = (widget.clock ?? DateTime.now)();
    final part = dayPartOf(now);
    final (builtInGreeting, builtInLine) = splashGreetingFor(now);
    final admin = cfg.words[part];
    final greeting = admin?.$1 ?? builtInGreeting;
    final tagline = brand.override('tagline', lang) ?? admin?.$2 ?? builtInLine;
    final showDevotional = brand.showDevotional;
    final devotional = brand.override('devotional', lang) ??
        cfg.blessingFor(_launch) ??
        splashBlessingFor(_launch, includeFaith: s.prefs.faithQuotes);
    final closing = brand.override('journeyTagline', lang) ?? 'YOUR JOURNEY. YOUR DESTINATION.';
    final route = cfg.scene == SplashSceneStyle.routeStars;

    return Semantics(
      label: [brand.appName, brand.servicesLine, greeting, tagline, if (showDevotional) devotional, closing].join('. '),
      child: ExcludeSemantics(
        child: Container(
          key: const Key('journey_splash'),
          color: RbColors.ink,
          child: LayoutBuilder(builder: (context, box) {
            final size = Size(box.maxWidth, box.maxHeight);
            final scene = SplashScene.of(size);
            final logo = route ? (size.shortestSide * 0.2).clamp(64.0, 96.0) : (size.shortestSide * 0.22).clamp(72.0, 112.0);
            final centre = route
                ? Offset(size.width / 2, size.height * 0.1 + logo * 0.5)
                : Offset(size.width / 2, size.height * 0.2 + logo * 0.25);
            final mapTop = widget.tallFooter ? 0.54 : 0.56;
            final mapBottom = widget.tallFooter ? 0.68 : 0.83;
            final textBottom = route ? size.height * (mapTop - 0.05) : scene.textBottom;
            return AnimatedBuilder(
              animation: _c,
              builder: (context, _) {
                final t = _c.value;
                // Text and glow: animated in full/simple/fade modes, already there in the static layout.
                double textIn(int i) => switch (mode) {
                      SplashMode.full => SplashTimeline.text(i, t),
                      SplashMode.simple => ((t - 0.25 - i * 0.08) / 0.35).clamp(0.0, 1.0),
                      SplashMode.fade => t,
                      SplashMode.staticLayout => 1.0,
                    };
                final glow = switch (mode) {
                  SplashMode.full || SplashMode.simple => Curves.easeOut.transform((t / SplashTimeline.glowEnd).clamp(0.0, 1.0)),
                  _ => 1.0,
                };
                final traffic = switch (mode) {
                  SplashMode.full || SplashMode.simple => SplashTimeline.traffic(t),
                  SplashMode.fade => t,
                  SplashMode.staticLayout => 1.0,
                };
                final closingColor = route ? Colors.white.withValues(alpha: 0.78) : const Color(0xFF8FA0B8);
                Widget closingLine(String text) => Column(mainAxisSize: MainAxisSize.min, children: [
                      Container(width: 36, height: 2, color: _gold),
                      const SizedBox(height: 10),
                      Text(text,
                          key: const Key('splash_journey_tagline'),
                          textAlign: TextAlign.center,
                          style: TextStyle(color: closingColor, fontSize: 12, letterSpacing: 2, fontWeight: FontWeight.w700)),
                    ]);
                Widget fade(int i, Widget child) {
                  final v = textIn(i);
                  return Opacity(opacity: v, child: Transform.translate(offset: Offset(0, 10 * (1 - v)), child: child));
                }

                return Stack(children: [
                  Positioned.fill(
                    child: RepaintBoundary(
                      child: CustomPaint(
                        key: const Key('splash_scene'),
                        painter: route
                            ? RouteStarsPainter(
                                seconds: _driveSeconds,
                                part: part,
                                mapTop: mapTop,
                                mapBottom: mapBottom,
                                centre: centre,
                                logo: logo,
                                glow: glow,
                                reveal: traffic,
                                rich: mode == SplashMode.full,
                                places: _places,
                              )
                            : JourneyPainter(
                          seconds: _driveSeconds,
                          vehicles: cfg.vehicles,
                          style: cfg.routeStyle,
                          centre: centre,
                          logo: logo,
                          accent: accent,
                          glow: glow,
                          traffic: traffic,
                          rich: mode == SplashMode.full,
                        ),
                      ),
                    ),
                  ),
                  Positioned(
                    left: centre.dx - logo / 2,
                    top: centre.dy - logo / 2,
                    child: Opacity(
                      opacity: mode == SplashMode.fade ? t : 1,
                      child: Container(
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(logo * 0.28),
                          boxShadow: [
                            if (route) BoxShadow(color: routeGlow.withValues(alpha: 0.35 * glow), blurRadius: logo * 0.5 * glow),
                            BoxShadow(color: accent.withValues(alpha: 0.45 * glow), blurRadius: logo * 0.45 * glow, spreadRadius: logo * 0.04 * glow),
                            BoxShadow(color: _gold.withValues(alpha: 0.18 * glow), blurRadius: logo * 0.8 * glow),
                          ],
                        ),
                        child: BrandMark(size: logo),
                      ),
                    ),
                  ),
                  Positioned(
                    left: 24,
                    right: 24,
                    top: centre.dy + logo / 2 + 18,
                    bottom: size.height - textBottom,
                    child: SingleChildScrollView(
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        fade(0, Text(brand.appName,
                            key: const Key('splash_brand_name'),
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Colors.white, fontSize: 32, fontWeight: FontWeight.w800, letterSpacing: -0.6))),
                        const SizedBox(height: 6),
                        fade(1, Text(brand.servicesLine,
                            key: const Key('splash_services'),
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: _mist, fontSize: 13.5, letterSpacing: 0.2))),
                        const SizedBox(height: 22),
                        fade(2, Text(greeting,
                            key: const Key('splash_greeting'),
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Color(0xFFFFD36B), fontSize: 26, height: 1.25, fontWeight: FontWeight.w800))),
                        const SizedBox(height: 6),
                        fade(3, Text(tagline,
                            key: const Key('splash_tagline'),
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Color(0xFFF1E9DA), fontSize: 17, height: 1.35, fontWeight: FontWeight.w600))),
                        if (showDevotional) ...[
                          const SizedBox(height: 10),
                          fade(4, Text(devotional,
                              key: const Key('splash_devotional'),
                              textAlign: TextAlign.center,
                              style: const TextStyle(color: _gold, fontSize: 15, height: 1.4, fontStyle: FontStyle.italic))),
                        ],
                        if (!route) ...[
                          const SizedBox(height: 16),
                          fade(5, closingLine(closing)),
                          if (widget.footer != null) ...[const SizedBox(height: 22), widget.footer!],
                        ],
                        const SizedBox(height: 12),
                      ]),
                    ),
                  ),
                  if (route)
                    Positioned(
                      left: 24,
                      right: 24,
                      bottom: 24 + MediaQuery.paddingOf(context).bottom,
                      child: Column(mainAxisSize: MainAxisSize.min, children: [
                        fade(5, closingLine(closing)),
                        if (widget.footer != null) ...[const SizedBox(height: 18), widget.footer!],
                      ]),
                    ),
                ]);
              },
            );
          }),
        ),
      ),
    );
  }
}

/// Geometry of the road scene for a screen size (shared by the layout and the painter).
class SplashScene {
  const SplashScene._(this.size, this.roadTop, this.roadHeight, this.carLength);
  final Size size;
  final double roadTop;
  final double roadHeight;

  /// Length of the near-lane car; every other vehicle is sized from it in real-world proportions.
  final double carLength;

  factory SplashScene.of(Size size) {
    final roadHeight = (size.height * 0.2).clamp(110.0, 200.0);
    final carLength = (size.width * 0.27).clamp(84.0, 150.0);
    return SplashScene._(size, size.height - roadHeight, roadHeight, carLength);
  }

  static const farScale = 0.72;

  /// Ground line (where the wheels touch) of each lane.
  double laneY({required bool far}) => far ? roadTop + roadHeight * 0.36 : roadTop + roadHeight * 0.82;

  /// Real-world lengths relative to a 4.4 m car: bus 11 m, auto-rickshaw 2.7 m, motorbike 2.1 m.
  double length(SplashVehicle v, {required bool far}) {
    final k = switch (v) { SplashVehicle.car => 1.0, SplashVehicle.bus => 2.5, SplashVehicle.auto => 0.62, SplashVehicle.bike => 0.48 };
    return carLength * k * (far ? farScale : 1);
  }

  /// Text must end above the tallest far-lane vehicle (the bus is 0.29 of its length tall).
  double get textBottom => laneY(far: true) - length(SplashVehicle.bus, far: true) * 0.29 - 14;
}

/// Draws sky light, skyline, road and traffic. Pure function of its inputs (testable).
class JourneyPainter extends CustomPainter {
  JourneyPainter({
    required this.seconds,
    required this.vehicles,
    required this.style,
    required this.centre,
    required this.logo,
    required this.accent,
    required this.glow,
    required this.traffic,
    this.rich = true,
  }) : super(repaint: seconds);

  final ValueListenable<double> seconds;
  final List<SplashVehicle> vehicles;
  final RouteStyle style;
  final Offset centre;
  final double logo;
  final Color accent;
  final double glow;

  /// 0..1 fade-in of the road scene.
  final double traffic;

  /// Full detail (skyline windows, blurred light, beams). Off for the simple / slow-phone mode.
  final bool rich;

  @override
  void paint(Canvas canvas, Size size) {
    final scene = SplashScene.of(size);
    final sec = seconds.value;
    _sky(canvas, size, scene);
    // Soft halo behind the logo (the "glow").
    if (glow > 0) {
      canvas.drawCircle(
        centre,
        logo * (0.95 + 0.2 * glow),
        Paint()
          ..shader = RadialGradient(colors: [accent.withValues(alpha: 0.24 * glow), accent.withValues(alpha: 0)])
              .createShader(Rect.fromCircle(center: centre, radius: logo * 1.15)),
      );
    }
    if (traffic <= 0) return;
    canvas.saveLayer(Offset.zero & size, Paint()..color = Colors.white.withValues(alpha: traffic));
    _skyline(canvas, size, scene, SplashTraffic.travelled(sec));
    _road(canvas, size, scene, SplashTraffic.travelled(sec));
    // Far lane first (behind), then the near lane.
    for (final far in [true, false]) {
      for (final v in vehicles) {
        final p = SplashTraffic.place(v, sec);
        if (p.far != far) continue;
        final len = scene.length(v, far: far);
        final ground = Offset(p.x * size.width, scene.laneY(far: far));
        final dist = SplashTraffic.travelled(sec) * size.width * 0.1;
        _vehicle(canvas, v, ground, len, p.facingLeft, far, dist);
      }
    }
    canvas.restore();
  }

  // ---------------------------------------------------------------- background

  void _sky(Canvas canvas, Size size, SplashScene scene) {
    final rect = Offset.zero & size;
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Color(0xFF07111F), RbColors.ink, Color(0xFF14304A), Color(0xFF1E4A5A)],
          stops: [0, 0.45, 0.78, 1],
        ).createShader(rect),
    );
    // Warm dusk light low on the horizon, behind the city.
    final horizon = Offset(size.width * 0.5, scene.roadTop);
    canvas.drawCircle(
      horizon,
      size.width * 0.8,
      Paint()
        ..shader = RadialGradient(colors: [_gold.withValues(alpha: 0.16), _gold.withValues(alpha: 0)])
            .createShader(Rect.fromCircle(center: horizon, radius: size.width * 0.8)),
    );
  }

  void _skyline(Canvas canvas, Size size, SplashScene scene, double travelled) {
    // Two layers of buildings, drifting slowly (parallax), with a few lit windows.
    for (final layer in [0, 1]) {
      final rnd = math.Random(17 + layer);
      final base = scene.roadTop + 1;
      final maxH = scene.roadHeight * (layer == 0 ? 1.05 : 0.7);
      final drift = travelled * size.width * (layer == 0 ? 0.006 : 0.014);
      final color = layer == 0 ? const Color(0xFF0F2236) : const Color(0xFF0B1A2B);
      var x = -drift % 60 - 60;
      final body = Paint()..color = color;
      final lit = Paint()..color = _gold.withValues(alpha: layer == 0 ? 0.35 : 0.55);
      while (x < size.width + 60) {
        final w = 18 + rnd.nextDouble() * 34;
        final h = maxH * (0.35 + rnd.nextDouble() * 0.65);
        final r = Rect.fromLTWH(x, base - h, w, h);
        canvas.drawRect(r, body);
        if (rich) {
          for (var wy = r.top + 6; wy < r.bottom - 6; wy += 9) {
            for (var wx = r.left + 4; wx < r.right - 4; wx += 7) {
              if (rnd.nextDouble() < 0.12) canvas.drawRect(Rect.fromLTWH(wx, wy, 2.4, 3.2), lit);
            }
          }
        }
        x += w + 2 + rnd.nextDouble() * 6;
      }
    }
  }

  void _road(Canvas canvas, Size size, SplashScene scene, double travelled) {
    final road = Rect.fromLTWH(0, scene.roadTop, size.width, scene.roadHeight);
    canvas.drawRect(
      road,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [Color(0xFF1A2633), Color(0xFF111A24), Color(0xFF0A1018)],
        ).createShader(road),
    );
    // Kerb and pavement edge with a soft reflection of the city light.
    canvas.drawRect(Rect.fromLTWH(0, scene.roadTop, size.width, 3), Paint()..color = const Color(0xFF3B4A5A));
    canvas.drawRect(Rect.fromLTWH(0, scene.roadTop + 3, size.width, 2), Paint()..color = _gold.withValues(alpha: 0.18));
    // Lane divider between the two directions: long road markings (DASHED) or a continuous line.
    final y = scene.roadTop + scene.roadHeight * 0.52;
    final mark = Paint()..color = const Color(0xFFE9E3D3).withValues(alpha: 0.55);
    if (style == RouteStyle.dashed) {
      const dash = 34.0, gap = 22.0;
      final offset = (travelled * size.width * 0.02) % (dash + gap);
      for (var x = -offset; x < size.width; x += dash + gap) {
        canvas.drawRect(Rect.fromLTWH(x, y - 1.2, dash, 2.4), mark);
      }
    } else {
      canvas.drawRect(Rect.fromLTWH(0, y - 1.2, size.width, 2.4), mark);
    }
    // Edge line along the near side.
    canvas.drawRect(Rect.fromLTWH(0, scene.roadTop + scene.roadHeight * 0.95, size.width, 2), mark..color = mark.color.withValues(alpha: 0.3));
  }

  // ---------------------------------------------------------------- vehicles

  /// Draws [v] with its wheels on [ground] (centre of the vehicle), [len] long, facing right unless [left].
  void _vehicle(Canvas canvas, SplashVehicle v, Offset ground, double len, bool left, bool far, double dist) {
    canvas.save();
    canvas.translate(ground.dx, ground.dy);
    if (left) canvas.scale(-1, 1);
    // Ground shadow.
    canvas.drawOval(
      Rect.fromCenter(center: Offset(0, 1.5), width: len * 1.02, height: len * 0.07),
      Paint()
        ..color = Colors.black.withValues(alpha: 0.45)
        ..maskFilter = rich ? const MaskFilter.blur(BlurStyle.normal, 3) : null,
    );
    canvas.translate(-len / 2, 0); // local x: 0 = rear, len = front; y: 0 = ground, negative = up
    final tall = switch (v) { SplashVehicle.bike => 1.4, SplashVehicle.auto => 1.0, _ => 0.6 }; // height / length
    final hazeBox = Rect.fromLTWH(-len * 0.1, -len * tall, len * 1.2, len * (tall + 0.05));
    if (far) canvas.saveLayer(hazeBox, Paint());
    switch (v) {
      case SplashVehicle.car:
        _car(canvas, len, dist);
      case SplashVehicle.bus:
        _bus(canvas, len, dist);
      case SplashVehicle.auto:
        _auto(canvas, len, dist);
      case SplashVehicle.bike:
        _bike(canvas, len, dist);
    }
    if (far) {
      // Atmospheric haze: the far lane sits back a little. srcATop tints only the vehicle's own pixels.
      canvas.drawRect(hazeBox, Paint()
        ..color = const Color(0xFF14304A).withValues(alpha: 0.22)
        ..blendMode = BlendMode.srcATop);
      canvas.restore();
    }
    canvas.restore();
  }

  Paint _metal(Rect r, Color base) => Paint()
    ..shader = LinearGradient(
      begin: Alignment.topCenter,
      end: Alignment.bottomCenter,
      colors: [Color.lerp(base, Colors.white, 0.35)!, base, Color.lerp(base, Colors.black, 0.45)!],
      stops: const [0, 0.45, 1],
    ).createShader(r);

  Paint get _glass => Paint()..color = const Color(0xFF0E1B2A);

  void _wheel(Canvas canvas, Offset c, double r, double dist) {
    canvas.drawCircle(c, r, Paint()..color = const Color(0xFF07090C));
    canvas.drawCircle(c, r * 0.62, Paint()..color = const Color(0xFF9AA6B2));
    canvas.drawCircle(c, r * 0.48, Paint()..color = const Color(0xFF4A5560));
    // Spokes turn with the distance travelled.
    final spoke = Paint()
      ..color = const Color(0xFFC7D0D9)
      ..strokeWidth = math.max(1, r * 0.12);
    final a0 = dist / math.max(r, 1);
    for (var i = 0; i < 5; i++) {
      final a = a0 + i * 2 * math.pi / 5;
      canvas.drawLine(c, c + Offset(math.cos(a), math.sin(a)) * r * 0.56, spoke);
    }
    canvas.drawCircle(c, r * 0.14, Paint()..color = const Color(0xFFDDE3E8));
  }

  void _headlight(Canvas canvas, Offset at, double size) {
    canvas.drawCircle(at, size, Paint()..color = const Color(0xFFFFF4D6));
    if (!rich) return;
    canvas.drawCircle(
        at, size * 3, Paint()..color = const Color(0xFFFFE6A8).withValues(alpha: 0.28)..maskFilter = MaskFilter.blur(BlurStyle.normal, size * 1.6));
    if (style == RouteStyle.glow) {
      final beam = Path()
        ..moveTo(at.dx, at.dy - size * 0.6)
        ..lineTo(at.dx + size * 26, at.dy - size * 3)
        ..lineTo(at.dx + size * 26, at.dy + size * 4)
        ..close();
      canvas.drawPath(
          beam,
          Paint()
            ..shader = LinearGradient(colors: [const Color(0xFFFFE6A8).withValues(alpha: 0.32), const Color(0xFFFFE6A8).withValues(alpha: 0)])
                .createShader(beam.getBounds()));
    }
  }

  void _taillight(Canvas canvas, Rect r) {
    canvas.drawRRect(RRect.fromRectAndRadius(r, Radius.circular(r.height / 2)), Paint()..color = const Color(0xFFE0453A));
  }

  /// Sedan, 4.4 m: low bonnet, sloping glasshouse, two wheels.
  void _car(Canvas canvas, double l, double dist) {
    final h = l * 0.3, wr = l * 0.085;
    final body = Path()
      ..moveTo(0.02 * l, -wr * 0.9)
      ..lineTo(0.0, -h * 0.55)
      ..quadraticBezierTo(0.02 * l, -h * 0.66, 0.1 * l, -h * 0.66)
      ..lineTo(0.24 * l, -h * 0.68)
      ..quadraticBezierTo(0.34 * l, -h * 1.0, 0.44 * l, -h * 1.0)
      ..lineTo(0.62 * l, -h * 1.0)
      ..quadraticBezierTo(0.7 * l, -h * 0.98, 0.78 * l, -h * 0.66)
      ..lineTo(0.95 * l, -h * 0.6)
      ..quadraticBezierTo(1.0 * l, -h * 0.56, 1.0 * l, -h * 0.4)
      ..lineTo(0.99 * l, -wr * 0.9)
      ..close();
    canvas.drawPath(body, _metal(Rect.fromLTWH(0, -h, l, h), const Color(0xFF2E7D8C)));
    // Windows (two panes) with a light reflection.
    final glass = Path()
      ..moveTo(0.29 * l, -h * 0.7)
      ..quadraticBezierTo(0.37 * l, -h * 0.94, 0.45 * l, -h * 0.94)
      ..lineTo(0.61 * l, -h * 0.94)
      ..quadraticBezierTo(0.67 * l, -h * 0.92, 0.73 * l, -h * 0.7)
      ..close();
    canvas.drawPath(glass, _glass);
    canvas.drawLine(Offset(0.53 * l, -h * 0.94), Offset(0.53 * l, -h * 0.7), Paint()..color = const Color(0xFF2E7D8C)..strokeWidth = l * 0.018);
    canvas.drawLine(Offset(0.47 * l, -h * 0.9), Offset(0.4 * l, -h * 0.74),
        Paint()..color = Colors.white.withValues(alpha: 0.18)..strokeWidth = l * 0.012);
    // Shoulder line and door seam.
    canvas.drawLine(Offset(0.05 * l, -h * 0.52), Offset(0.96 * l, -h * 0.5), Paint()..color = Colors.white.withValues(alpha: 0.22)..strokeWidth = 1);
    canvas.drawLine(Offset(0.52 * l, -h * 0.66), Offset(0.52 * l, -wr * 1.2), Paint()..color = Colors.black.withValues(alpha: 0.25)..strokeWidth = 1);
    _headlight(canvas, Offset(0.975 * l, -h * 0.5), l * 0.016);
    _taillight(canvas, Rect.fromLTWH(0, -h * 0.6, l * 0.025, h * 0.1));
    _wheel(canvas, Offset(0.2 * l, -wr), wr, dist);
    _wheel(canvas, Offset(0.8 * l, -wr), wr, dist);
  }

  /// Intercity coach, 11 m: tall body, window band, entry door, brand stripe.
  void _bus(Canvas canvas, double l, double dist) {
    final h = l * 0.29, wr = l * 0.045;
    final shell = RRect.fromRectAndCorners(Rect.fromLTWH(0, -h, l, h - wr * 0.6),
        topLeft: Radius.circular(h * 0.14), topRight: Radius.circular(h * 0.22), bottomLeft: Radius.circular(h * 0.05), bottomRight: Radius.circular(h * 0.08));
    canvas.drawRRect(shell, _metal(shell.outerRect, const Color(0xFFE9E1CF)));
    // Window band.
    final band = RRect.fromRectAndRadius(Rect.fromLTWH(l * 0.03, -h * 0.9, l * 0.9, h * 0.36), Radius.circular(h * 0.05));
    canvas.drawRRect(band, _glass);
    final pillar = Paint()..color = const Color(0xFFE9E1CF);
    for (var i = 1; i < 9; i++) {
      final x = l * 0.03 + i * l * 0.1;
      canvas.drawRect(Rect.fromLTWH(x - l * 0.004, -h * 0.9, l * 0.008, h * 0.36), pillar);
    }
    canvas.drawRect(Rect.fromLTWH(l * 0.05, -h * 0.88, l * 0.5, h * 0.05), Paint()..color = Colors.white.withValues(alpha: 0.08));
    // Windscreen.
    final screen = Path()
      ..moveTo(l * 0.94, -h * 0.92)
      ..lineTo(l * 0.995, -h * 0.86)
      ..lineTo(l * 0.995, -h * 0.5)
      ..lineTo(l * 0.94, -h * 0.5)
      ..close();
    canvas.drawPath(screen, _glass);
    // Brand stripe (navy with a gold line) and the entry door.
    canvas.drawRect(Rect.fromLTWH(0, -h * 0.47, l, h * 0.1), Paint()..color = RbColors.ink);
    canvas.drawRect(Rect.fromLTWH(0, -h * 0.37, l, h * 0.025), Paint()..color = _gold);
    canvas.drawRRect(RRect.fromRectAndRadius(Rect.fromLTWH(l * 0.84, -h * 0.47, l * 0.07, h * 0.42), Radius.circular(2)),
        Paint()..color = const Color(0xFF1B2A3A));
    canvas.drawRect(Rect.fromLTWH(l * 0.05, -h * 0.25, l * 0.3, h * 0.12), Paint()..color = Colors.black.withValues(alpha: 0.12)); // luggage bay
    _headlight(canvas, Offset(l * 0.99, -h * 0.2), l * 0.008);
    _taillight(canvas, Rect.fromLTWH(0, -h * 0.3, l * 0.01, h * 0.14));
    _wheel(canvas, Offset(0.2 * l, -wr), wr, dist);
    _wheel(canvas, Offset(0.3 * l, -wr), wr, dist);
    _wheel(canvas, Offset(0.82 * l, -wr), wr, dist);
  }

  /// Auto-rickshaw, 2.7 m: black-and-yellow canopy, open side, small front wheel, driver.
  void _auto(Canvas canvas, double l, double dist) {
    final h = l * 0.62, wr = l * 0.1;
    // Lower body (green-black tub) and front cowl.
    final tub = Path()
      ..moveTo(0.02 * l, -wr * 0.8)
      ..lineTo(0.0, -h * 0.45)
      ..lineTo(0.7 * l, -h * 0.45)
      ..quadraticBezierTo(0.9 * l, -h * 0.47, 0.98 * l, -h * 0.3)
      ..lineTo(1.0 * l, -wr * 0.8)
      ..close();
    canvas.drawPath(tub, _metal(Rect.fromLTWH(0, -h * 0.5, l, h * 0.5), const Color(0xFF1F5B3A)));
    // Canopy: yellow, rounded, with the black roof edge.
    final canopy = Path()
      ..moveTo(0.02 * l, -h * 0.45)
      ..lineTo(0.02 * l, -h * 0.86)
      ..quadraticBezierTo(0.06 * l, -h * 1.0, 0.25 * l, -h * 1.0)
      ..lineTo(0.68 * l, -h * 1.0)
      ..quadraticBezierTo(0.8 * l, -h * 0.98, 0.86 * l, -h * 0.82)
      ..lineTo(0.86 * l, -h * 0.5)
      ..lineTo(0.78 * l, -h * 0.5)
      ..lineTo(0.78 * l, -h * 0.84)
      ..lineTo(0.32 * l, -h * 0.84)
      ..lineTo(0.32 * l, -h * 0.45)
      ..close();
    canvas.drawPath(canopy, _metal(Rect.fromLTWH(0, -h, l, h * 0.6), const Color(0xFFE2B33C)));
    canvas.drawLine(Offset(0.04 * l, -h * 0.97), Offset(0.84 * l, -h * 0.97), Paint()..color = const Color(0xFF15181C)..strokeWidth = l * 0.03);
    // Open side with the driver.
    canvas.drawRect(Rect.fromLTWH(0.32 * l, -h * 0.84, 0.46 * l, h * 0.39), Paint()..color = const Color(0xFF0D141C));
    final skin = Paint()..color = const Color(0xFF6B4A35);
    canvas.drawCircle(Offset(0.62 * l, -h * 0.72), l * 0.05, skin);
    canvas.drawRRect(RRect.fromRectAndRadius(Rect.fromLTWH(0.55 * l, -h * 0.66, l * 0.13, h * 0.2), Radius.circular(l * 0.03)),
        Paint()..color = const Color(0xFFCFD6DD));
    // Windscreen frame.
    canvas.drawLine(Offset(0.86 * l, -h * 0.82), Offset(0.95 * l, -h * 0.47),
        Paint()..color = const Color(0xFF9FB0C0).withValues(alpha: 0.7)..strokeWidth = l * 0.015);
    _headlight(canvas, Offset(0.985 * l, -h * 0.36), l * 0.022);
    _taillight(canvas, Rect.fromLTWH(0, -h * 0.4, l * 0.03, h * 0.07));
    _wheel(canvas, Offset(0.18 * l, -wr), wr, dist);
    _wheel(canvas, Offset(0.86 * l, -wr * 0.9), wr * 0.9, dist);
  }

  /// Motorbike, 2.1 m, with a helmeted rider.
  void _bike(Canvas canvas, double l, double dist) {
    final wr = l * 0.17;
    final rear = Offset(0.17 * l, -wr), front = Offset(0.83 * l, -wr);
    final frame = Paint()
      ..color = const Color(0xFF2B3440)
      ..strokeWidth = l * 0.04
      ..strokeCap = StrokeCap.round;
    // Body: tank, seat, side panel, fork.
    canvas.drawLine(rear, Offset(0.45 * l, -wr * 1.9), frame);
    canvas.drawLine(Offset(0.45 * l, -wr * 1.2), front, frame);
    canvas.drawLine(front, Offset(0.75 * l, -wr * 2.6), frame..strokeWidth = l * 0.03);
    final tank = Path()
      ..moveTo(0.42 * l, -wr * 1.9)
      ..quadraticBezierTo(0.55 * l, -wr * 2.55, 0.7 * l, -wr * 2.15)
      ..lineTo(0.66 * l, -wr * 1.75)
      ..close();
    canvas.drawPath(tank, _metal(Rect.fromLTWH(0.4 * l, -wr * 2.6, 0.32 * l, wr), const Color(0xFFB8322F)));
    canvas.drawRRect(RRect.fromRectAndRadius(Rect.fromLTWH(0.2 * l, -wr * 2.05, 0.26 * l, wr * 0.22), Radius.circular(wr * 0.1)),
        Paint()..color = const Color(0xFF111418));
    canvas.drawLine(Offset(0.3 * l, -wr * 1.3), Offset(0.12 * l, -wr * 1.05),
        Paint()..color = const Color(0xFF8C96A1)..strokeWidth = l * 0.025..strokeCap = StrokeCap.round); // exhaust
    // Rider: leg, torso leaning forward, arm, helmet with visor.
    final jacket = Paint()
      ..color = const Color(0xFF243447)
      ..strokeWidth = l * 0.085
      ..strokeCap = StrokeCap.round;
    canvas.drawLine(Offset(0.36 * l, -wr * 2.1), Offset(0.5 * l, -wr * 1.45), jacket..strokeWidth = l * 0.07);
    canvas.drawLine(Offset(0.5 * l, -wr * 1.45), Offset(0.52 * l, -wr * 0.95), jacket..strokeWidth = l * 0.06);
    canvas.drawLine(Offset(0.34 * l, -wr * 2.2), Offset(0.5 * l, -wr * 3.35), jacket..strokeWidth = l * 0.11);
    canvas.drawLine(Offset(0.5 * l, -wr * 3.1), Offset(0.72 * l, -wr * 2.6), jacket..strokeWidth = l * 0.05);
    final helmet = Offset(0.55 * l, -wr * 3.75);
    canvas.drawCircle(helmet, l * 0.075, _metal(Rect.fromCircle(center: helmet, radius: l * 0.075), const Color(0xFFD9DEE3)));
    canvas.drawArc(Rect.fromCircle(center: helmet, radius: l * 0.06), -0.6, 1.2, false,
        Paint()..color = const Color(0xFF0E1B2A)..style = PaintingStyle.stroke..strokeWidth = l * 0.03);
    _headlight(canvas, Offset(0.8 * l, -wr * 2.45), l * 0.022);
    _taillight(canvas, Rect.fromLTWH(0.12 * l, -wr * 2.0, l * 0.04, wr * 0.15));
    _wheel(canvas, rear, wr, dist);
    _wheel(canvas, front, wr, dist);
  }

  @override
  bool shouldRepaint(covariant JourneyPainter o) =>
      o.glow != glow || o.traffic != traffic || o.centre != centre || o.accent != accent || o.style != style || o.rich != rich ||
      o.vehicles != vehicles || o.seconds != seconds;
}

/// Saves the state the phone is in, for the next splash's route places. Uses the last known location only, and
/// only when location permission was already given: the splash never asks for permission and never waits.
Future<void> rememberSplashState(Prefs prefs) async {
  try {
    final perm = await Geolocator.checkPermission();
    if (perm != LocationPermission.always && perm != LocationPermission.whileInUse) return;
    final pos = await Geolocator.getLastKnownPosition();
    final state = pos == null ? null : stateNear(pos.latitude, pos.longitude);
    if (state != null && state != prefs.splashState) await prefs.setSplashState(state);
  } catch (_) {
    // No location service or plugin (tests, some phones): keep the last saved state.
  }
}
