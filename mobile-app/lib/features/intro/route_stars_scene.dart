/// "Route of stars" splash picture (chosen by the owner on 17-Dec-2026): a starry sky whose colours follow the time
/// of day, a faint dotted ground, and a glowing route that travels between cities, lighting each one as it passes.
///
/// Drawn in one CustomPainter (no images, no packages). Pure function of its inputs, so it can be tested.
library;

import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:material_ui/material_ui.dart';

import '../../core/splash_messages.dart';

const routeGlow = Color(0xFF33F0B5);
const _cometGold = Color(0xFFFFDC8C);

/// Sky colours (top, middle, bottom) for each part of the day.
const routeSky = <DayPart, List<Color>>{
  DayPart.morning: [Color(0xFF20164A), Color(0xFF4A3A8A), Color(0xFFC77D9A)],
  DayPart.afternoon: [Color(0xFF06283D), Color(0xFF0D5163), Color(0xFF1A7A7A)],
  DayPart.evening: [Color(0xFF1C0B2B), Color(0xFF4A1544), Color(0xFF8A2F4A)],
  DayPart.night: [Color(0xFF020410), Color(0xFF071028), Color(0xFF0D1A3D)],
};

/// Cities on the route: name and position inside the map box (0..1 across, 0..1 down).
const routeCities = <(String, double, double)>[
  ('Hyderabad', 0.30, 0.25),
  ('Warangal', 0.56, 0.0),
  ('Vijayawada', 0.70, 0.55),
  ('Vizag', 0.85, 0.18),
  ('Tirupati', 0.60, 1.0),
  ('Kurnool', 0.32, 0.85),
];

/// The order the route visits the cities (a loop back to the first).
const routeOrder = [0, 1, 3, 2, 4, 5, 0];

/// Where the glowing head of the route is: 0..1 along the loop, then a short pause before it starts again.
double routeProgress(double seconds) => (seconds * 0.12) % 1.15;

class RouteStarsPainter extends CustomPainter {
  RouteStarsPainter({
    required this.seconds,
    required this.part,
    required this.mapTop,
    required this.mapBottom,
    required this.centre,
    required this.logo,
    required this.glow,
    required this.reveal,
    this.rich = true,
  }) : super(repaint: seconds);

  final ValueListenable<double> seconds;
  final DayPart part;

  /// Top and bottom of the city map as fractions of the height (the text sits above it).
  final double mapTop;
  final double mapBottom;
  final Offset centre;
  final double logo;

  /// 0..1 logo halo strength.
  final double glow;

  /// 0..1 fade-in of the map.
  final double reveal;

  /// Full detail (blurred glows, comet sparks). Off for the simple / slow-phone mode.
  final bool rich;

  static final _stars = () {
    final r = math.Random(7);
    return List.generate(170, (_) => (r.nextDouble(), r.nextDouble() * 0.75, 0.4 + r.nextDouble() * 1.2, r.nextDouble() * 6.28, 0.6 + r.nextDouble() * 1.4));
  }();

  /// City [i] in screen coordinates.
  Offset city(int i, Size size) {
    final c = routeCities[i];
    final top = size.height * mapTop, h = size.height * (mapBottom - mapTop);
    return Offset(size.width * c.$2, top + h * c.$3);
  }

  /// Point at [s] (0..1) along the route loop: curved hops between cities.
  Offset pointAt(double s, Size size) {
    final n = routeOrder.length - 1;
    final f = s.clamp(0.0, 1.0) * n;
    final i = math.min(n - 1, f.floor());
    final k = f - i;
    final a = city(routeOrder[i], size), b = city(routeOrder[i + 1], size);
    final m = Offset((a.dx + b.dx) / 2, (a.dy + b.dy) / 2 - size.height * 0.05);
    final u = 1 - k;
    return a * (u * u) + m * (2 * u * k) + b * (k * k);
  }

  Path _route(Size size, double from, double to) {
    final p = Path();
    var first = true;
    for (var s = from; s <= to + 1e-9; s += 0.004) {
      final o = pointAt(s, size);
      if (first) {
        p.moveTo(o.dx, o.dy);
        first = false;
      } else {
        p.lineTo(o.dx, o.dy);
      }
    }
    return p;
  }

  void _glow(Canvas canvas, Offset c, double r, Color col, double a) {
    canvas.drawCircle(
      c,
      r,
      Paint()..shader = RadialGradient(colors: [col.withValues(alpha: a), col.withValues(alpha: 0)]).createShader(Rect.fromCircle(center: c, radius: r)),
    );
  }

  @override
  void paint(Canvas canvas, Size size) {
    final sec = seconds.value;
    final sky = routeSky[part]!;
    final full = Offset.zero & size;
    canvas.drawRect(full, Paint()..shader = ui.Gradient.linear(Offset.zero, Offset(0, size.height), sky, const [0, 0.55, 1]));

    // Stars (fewer and fainter in the afternoon).
    final starAlpha = part == DayPart.afternoon ? 0.45 : 0.9;
    final star = Paint();
    for (final s in rich ? _stars : _stars.take(70)) {
      final tw = 0.5 + 0.5 * math.sin(sec * s.$5 + s.$4);
      star.color = Colors.white.withValues(alpha: starAlpha * (0.3 + 0.7 * tw));
      canvas.drawCircle(Offset(s.$1 * size.width, s.$2 * size.height), s.$3, star);
    }

    // Soft halo behind the logo.
    if (glow > 0) _glow(canvas, centre, logo * (1.1 + 0.25 * glow), routeGlow, 0.22 * glow);

    if (reveal <= 0) return;
    canvas.saveLayer(full, Paint()..color = Colors.white.withValues(alpha: reveal));

    // Dotted ground under the map.
    final dot = Paint()..color = Colors.white.withValues(alpha: 0.07);
    for (var y = size.height * (mapTop - 0.04); y < size.height; y += 16) {
      for (var x = 8.0; x < size.width; x += 16) {
        canvas.drawRect(Rect.fromLTWH(x, y, 1.5, 1.5), dot);
      }
    }

    // Faint whole route, dashed.
    final faint = Paint()
      ..color = Colors.white.withValues(alpha: 0.13)
      ..strokeWidth = 2
      ..style = PaintingStyle.stroke;
    for (var s = 0.0; s < 1; s += 0.012) {
      canvas.drawLine(pointAt(s, size), pointAt(s + 0.004, size), faint);
    }

    // Glowing head travelling the loop, with a fading tail.
    final prog = routeProgress(sec);
    final head = math.min(1.0, prog);
    final tailFrom = math.max(0.0, head - 0.35);
    if (head > tailFrom) {
      final tail = _route(size, tailFrom, head);
      for (final (w, a, blur) in [(12.0, 0.10, 6.0), (5.0, 0.32, 2.0), (2.2, 0.95, 0.0)]) {
        final p = Paint()
          ..color = routeGlow.withValues(alpha: a)
          ..strokeWidth = w
          ..strokeCap = StrokeCap.round
          ..style = PaintingStyle.stroke;
        if (rich && blur > 0) p.maskFilter = MaskFilter.blur(BlurStyle.normal, blur);
        if (!rich && blur > 2) continue;
        canvas.drawPath(tail, p);
      }
    }
    if (prog < 1) {
      final h = pointAt(head, size);
      _glow(canvas, h, 40, _cometGold, 0.9);
      if (rich) {
        for (var i = 1; i < 8; i++) {
          final p = pointAt(math.max(0, head - i * 0.008), size);
          final j = math.sin(sec * 37 + i * 1.7) * 3;
          _glow(canvas, p + Offset(j, -j), 6, _cometGold, 0.4);
        }
      }
    }

    // Cities: soft light, a ring pulsing out, a bright dot and the name.
    for (var i = 0; i < routeCities.length; i++) {
      final c = city(i, size);
      final pulse = (sec * 0.8 + i) % 2;
      _glow(canvas, c, 26, routeGlow, 0.35);
      canvas.drawCircle(
        c,
        6 + pulse * 14,
        Paint()
          ..color = routeGlow.withValues(alpha: math.max(0, 0.6 - pulse * 0.3))
          ..strokeWidth = 1.5
          ..style = PaintingStyle.stroke,
      );
      canvas.drawCircle(c, 4, Paint()..color = Colors.white);
      final tp = TextPainter(
        text: TextSpan(text: routeCities[i].$1, style: TextStyle(color: Colors.white.withValues(alpha: 0.75), fontSize: 11, fontWeight: FontWeight.w600)),
        textDirection: TextDirection.ltr,
      )..layout();
      tp.paint(canvas, c + Offset(-tp.width / 2, 11));
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant RouteStarsPainter o) =>
      o.part != part || o.mapTop != mapTop || o.mapBottom != mapBottom || o.centre != centre || o.logo != logo ||
      o.glow != glow || o.reveal != reveal || o.rich != rich || o.seconds != seconds;
}
