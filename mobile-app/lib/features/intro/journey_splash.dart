/// "Journey Begins" splash: the RideBokking logo glows, then a car, a bus, a bike and an auto leave the logo one
/// after another along curved map-style routes that draw behind them, each ending at a gold location pin, and the
/// brand text settles in.
///
/// - Everything comes from [BrandingConfig] / [SplashConfig] (Super Admin settings, built-in translated defaults).
/// - One AnimationController and one CustomPainter; icons are the app's own Material icons (no new packages, no images).
/// - Reduced motion (phone accessibility setting): STATIC final layout or a short FADE, as configured.
/// - Slow phones: if early frames take too long, it switches to the configured fallback (SIMPLE or STATIC).
/// - It never holds the app back: the caller replaces it as soon as start-up is done, which disposes the controller.
library;

import 'dart:math' as math;
import 'dart:ui' show FrameTiming, PathMetric;

import 'package:flutter/scheduler.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/branding.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';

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

IconData splashVehicleIcon(SplashVehicle v) => switch (v) {
      SplashVehicle.car => Icons.directions_car_filled_rounded,
      SplashVehicle.bus => Icons.directions_bus_filled_rounded,
      SplashVehicle.bike => Icons.two_wheeler_rounded,
      SplashVehicle.auto => Icons.electric_rickshaw_rounded,
    };

/// Timeline (0..1 of the configured duration).
class SplashTimeline {
  const SplashTimeline(this.count);
  final int count;
  static const glowEnd = 0.16;
  static const travel = 0.46;

  double start(int i) => 0.13 + i * (count <= 1 ? 0 : 0.34 / (count - 1));

  /// Progress of vehicle [i] along its route at time [t] (0 before it leaves, 1 when it has arrived).
  double progress(int i, double t) => ((t - start(i)) / travel).clamp(0.0, 1.0);

  /// Text fade-in for line [line] (0 = name, 1 = services, 2 = tagline, 3 = devotional, 4 = closing line).
  static double text(int line, double t) => ((t - (0.5 + line * 0.07)) / 0.18).clamp(0.0, 1.0);
}

/// Route for vehicle [i] of [n]: from the logo centre to a different part of the screen, as a smooth curve.
/// The two lower routes swing out to the screen edges first, so they never cross the brand text under the logo.
Path splashRoute(int i, int n, Size size, Offset from) {
  final w = size.width, h = size.height;
  // (control 1, control 2, end) as fractions of the screen; the start is the logo centre.
  const routes = [
    [Offset(0.18, 0.36), Offset(0.30, 0.10), Offset(0.12, 0.12)], // upper left
    [Offset(0.84, 0.38), Offset(0.70, 0.12), Offset(0.88, 0.16)], // upper right
    [Offset(-0.16, 0.36), Offset(0.00, 0.76), Offset(0.11, 0.91)], // down the left edge
    [Offset(1.16, 0.38), Offset(1.00, 0.72), Offset(0.89, 0.87)], // down the right edge
  ];
  final r = routes[i % routes.length];
  Offset at(Offset f) => Offset(f.dx * w, f.dy * h);
  final c1 = at(r[0]), c2 = at(r[1]), to = at(r[2]);
  return Path()
    ..moveTo(from.dx, from.dy)
    ..cubicTo(c1.dx, c1.dy, c2.dx, c2.dy, to.dx, to.dy);
}

class JourneySplash extends StatefulWidget {
  const JourneySplash({super.key, this.footer, this.onAnimationDone});

  /// Shown under the closing line (a progress ring, or the welcome screen's quote and Continue button).
  final Widget? footer;
  final VoidCallback? onAnimationDone;

  @override
  State<JourneySplash> createState() => _JourneySplashState();
}

class _JourneySplashState extends State<JourneySplash> with SingleTickerProviderStateMixin {
  late final AnimationController _c;
  final _frameMs = <double>[];
  bool _lowEnd = false;
  bool _timing = false;
  bool _started = false;

  @override
  void initState() {
    super.initState();
    _c = AnimationController(vsync: this)
      ..addStatusListener((s) {
        if (s == AnimationStatus.completed) widget.onAnimationDone?.call();
      });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    final cfg = context.read<AppState>().config.splash;
    final mode = _mode(cfg);
    _c.duration = mode == SplashMode.fade ? const Duration(milliseconds: 450) : cfg.duration;
    if (mode == SplashMode.staticLayout) {
      _c.value = 1;
      WidgetsBinding.instance.addPostFrameCallback((_) => widget.onAnimationDone?.call());
    } else {
      if (mode == SplashMode.full) _watchFrames();
      _c.forward();
    }
  }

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
    String line(String field) => brand.text(field, lang, (k) => context.tr(k));
    final showDevotional = brand.showDevotional && s.prefs.faithQuotes;
    final tagline = line('tagline');
    final devotional = line('devotional');
    final closing = line('journeyTagline');

    return Semantics(
      label: [brand.appName, brand.servicesLine, tagline, if (showDevotional) devotional, closing].join('. '),
      child: ExcludeSemantics(
        child: Container(
          key: const Key('journey_splash'),
          decoration: const BoxDecoration(
            gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: [RbColors.ink, RbColors.inkSoft]),
          ),
          child: LayoutBuilder(builder: (context, box) {
            final size = Size(box.maxWidth, box.maxHeight);
            final logo = (size.shortestSide * 0.24).clamp(76.0, 120.0);
            final centre = Offset(size.width / 2, size.height * 0.34);
            return AnimatedBuilder(
              animation: _c,
              builder: (context, _) {
                final t = _c.value;
                final full = mode == SplashMode.full;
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
                Widget fade(int i, Widget child) {
                  final v = textIn(i);
                  return Opacity(opacity: v, child: Transform.translate(offset: Offset(0, 10 * (1 - v)), child: child));
                }

                return Stack(children: [
                  Positioned.fill(
                    child: RepaintBoundary(
                      child: CustomPaint(
                        painter: JourneyPainter(
                          t: full ? t : 1,
                          vehicles: cfg.vehicles,
                          style: cfg.routeStyle,
                          centre: centre,
                          logo: logo,
                          accent: accent,
                          glow: glow,
                          showVehicles: full,
                          showRoutes: mode != SplashMode.simple,
                          routeOpacity: mode == SplashMode.fade ? t : 1,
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
                    top: centre.dy + logo / 2 + 22,
                    bottom: 0,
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
                        fade(2, Text(tagline,
                            key: const Key('splash_tagline'),
                            textAlign: TextAlign.center,
                            style: const TextStyle(color: Color(0xFFF1E9DA), fontSize: 18, height: 1.35, fontWeight: FontWeight.w600))),
                        if (showDevotional) ...[
                          const SizedBox(height: 8),
                          fade(3, Text(devotional,
                              key: const Key('splash_devotional'),
                              textAlign: TextAlign.center,
                              style: const TextStyle(color: _gold, fontSize: 15, height: 1.4, fontStyle: FontStyle.italic))),
                        ],
                        const SizedBox(height: 18),
                        fade(4, Column(children: [
                          Container(width: 36, height: 2, color: _gold),
                          const SizedBox(height: 10),
                          Text(closing,
                              key: const Key('splash_journey_tagline'),
                              textAlign: TextAlign.center,
                              style: const TextStyle(color: Color(0xFF8FA0B8), fontSize: 12, letterSpacing: 2, fontWeight: FontWeight.w700)),
                        ])),
                        if (widget.footer != null) ...[const SizedBox(height: 26), widget.footer!],
                        const SizedBox(height: 24),
                      ]),
                    ),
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

/// Draws the routes, the moving vehicles and the destination pins. Pure function of its inputs (testable).
class JourneyPainter extends CustomPainter {
  JourneyPainter({
    required this.t,
    required this.vehicles,
    required this.style,
    required this.centre,
    required this.logo,
    required this.accent,
    required this.glow,
    this.showVehicles = true,
    this.showRoutes = true,
    this.routeOpacity = 1,
  });

  final double t;
  final List<SplashVehicle> vehicles;
  final RouteStyle style;
  final Offset centre;
  final double logo;
  final Color accent;
  final double glow;
  final bool showVehicles;
  final bool showRoutes;
  final double routeOpacity;

  @override
  void paint(Canvas canvas, Size size) {
    // Soft halo behind the logo (the "glow").
    if (glow > 0) {
      canvas.drawCircle(
        centre,
        logo * (0.9 + 0.15 * glow),
        Paint()
          ..shader = RadialGradient(colors: [accent.withValues(alpha: 0.22 * glow), accent.withValues(alpha: 0)])
              .createShader(Rect.fromCircle(center: centre, radius: logo * 1.05)),
      );
    }
    if (!showRoutes) return;
    final line = SplashTimeline(vehicles.length);
    for (var i = 0; i < vehicles.length; i++) {
      final p = showVehicles ? line.progress(i, t) : 1.0;
      if (p <= 0) continue;
      final metric = splashRoute(i, vehicles.length, size, centre).computeMetrics().first;
      final len = metric.length * Curves.easeInOutCubic.transform(p);
      final end = metric.getTangentForOffset(metric.length)!.position;
      final arrived = ((p - 0.9) / 0.1).clamp(0.0, 1.0);
      // A finished route steps back so the brand text stands out.
      _drawRoute(canvas, metric, len, 1 - 0.45 * (showVehicles ? arrived : 1));
      if (arrived > 0 || !showVehicles) _drawPin(canvas, end, showVehicles ? arrived : 1);
      if (showVehicles && p < 1) {
        final tan = metric.getTangentForOffset(len)!;
        // Leaves from behind the logo: small and faint at first, then full size; fades as it arrives.
        final emerge = Curves.easeOut.transform((p / 0.12).clamp(0.0, 1.0));
        final opacity = emerge * (1 - arrived);
        _drawVehicle(canvas, tan.position, tan.vector.dx < 0, vehicles[i], 0.55 + 0.45 * emerge, opacity);
      }
    }
  }

  void _drawRoute(Canvas canvas, PathMetric m, double len, double fade) {
    if (len <= 0) return;
    final a = routeOpacity * fade;
    if (style == RouteStyle.glow) {
      canvas.drawPath(
          m.extractPath(0, len),
          Paint()
            ..color = accent.withValues(alpha: 0.18 * a)
            ..style = PaintingStyle.stroke
            ..strokeWidth = 9
            ..strokeCap = StrokeCap.round
            ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 4));
    }
    final paint = Paint()
      ..color = Color.lerp(accent, Colors.white, 0.25)!.withValues(alpha: 0.55 * a)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.2
      ..strokeCap = StrokeCap.round;
    if (style == RouteStyle.dashed) {
      const dash = 7.0, gap = 6.0;
      for (var d = 0.0; d < len; d += dash + gap) {
        canvas.drawPath(m.extractPath(d, math.min(d + dash, len)), paint);
      }
    } else {
      canvas.drawPath(m.extractPath(0, len), paint);
    }
  }

  void _drawPin(Canvas canvas, Offset at, double v) {
    canvas.drawCircle(at, 13 * v, Paint()..color = _gold.withValues(alpha: 0.16 * v));
    canvas.drawCircle(at, 5.5 * v, Paint()..color = _gold.withValues(alpha: 0.95 * v));
    canvas.drawCircle(at, 2.2 * v, Paint()..color = RbColors.ink.withValues(alpha: v));
  }

  void _drawVehicle(Canvas canvas, Offset at, bool facingLeft, SplashVehicle v, double scale, double opacity) {
    if (opacity <= 0) return;
    final r = 17.0 * scale;
    canvas.drawCircle(at + const Offset(0, 2), r, Paint()..color = Colors.black.withValues(alpha: 0.25 * opacity));
    canvas.drawCircle(at, r, Paint()..color = Color.lerp(accent, RbColors.ink, 0.15)!.withValues(alpha: opacity));
    canvas.drawCircle(
        at,
        r,
        Paint()
          ..color = Colors.white.withValues(alpha: 0.5 * opacity)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.2);
    final icon = splashVehicleIcon(v);
    final tp = TextPainter(
      text: TextSpan(
        text: String.fromCharCode(icon.codePoint),
        style: TextStyle(
            fontSize: r * 1.15, fontFamily: icon.fontFamily, package: icon.fontPackage, color: Colors.white.withValues(alpha: opacity)),
      ),
      textDirection: TextDirection.ltr,
    )..layout();
    canvas.save();
    canvas.translate(at.dx, at.dy);
    if (facingLeft) canvas.scale(-1, 1);
    tp.paint(canvas, Offset(-tp.width / 2, -tp.height / 2));
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant JourneyPainter o) =>
      o.t != t || o.glow != glow || o.centre != centre || o.accent != accent || o.style != style || o.routeOpacity != routeOpacity;
}
