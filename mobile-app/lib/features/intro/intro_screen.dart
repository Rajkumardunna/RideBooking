import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/journey_quotes.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';

/// Today's journey quote in the app language (English if the language has no quotes).
String todaysQuote(BuildContext context) {
  final s = context.read<AppState>();
  return quoteFor(DateTime.now(), s.locale.languageCode, includeFaith: s.prefs.faithQuotes);
}

/// RideBokking brand block with today's journey quote: used by the splash screen and the daily welcome.
class BrandQuoteView extends StatelessWidget {
  const BrandQuoteView({super.key, this.large = false, this.footer});
  final bool large;
  final Widget? footer;

  @override
  Widget build(BuildContext context) {
    final quote = todaysQuote(context);
    final reduce = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    return Container(
      width: double.infinity,
      decoration: const BoxDecoration(
        gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: [RbColors.ink, RbColors.inkSoft]),
      ),
      child: Stack(children: [
        const Positioned.fill(child: CustomPaint(painter: _RoadLinesPainter())),
        SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.symmetric(horizontal: 32, vertical: 24),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                TweenAnimationBuilder<double>(
                  tween: Tween(begin: reduce ? 1 : 0.85, end: 1),
                  duration: const Duration(milliseconds: 600),
                  curve: Curves.easeOutBack,
                  builder: (context, v, child) => Transform.scale(scale: v, child: child),
                  child: BrandMark(size: large ? 92 : 84),
                ),
                const SizedBox(height: 22),
                Text('RideBokking',
                    style: TextStyle(color: Colors.white, fontSize: large ? 34 : 30, fontWeight: FontWeight.w800, letterSpacing: -0.6)),
                const SizedBox(height: 6),
                const Text('BookTheBus · FriendlyRide · LocalRide',
                    textAlign: TextAlign.center, style: TextStyle(color: Color(0xFFB9C6D8), fontSize: 13.5, letterSpacing: 0.2)),
                const SizedBox(height: 34),
                TweenAnimationBuilder<double>(
                  tween: Tween(begin: reduce ? 1 : 0, end: 1),
                  duration: const Duration(milliseconds: 700),
                  curve: Curves.easeOut,
                  builder: (context, v, child) => Opacity(opacity: v, child: Transform.translate(offset: Offset(0, 8 * (1 - v)), child: child)),
                  child: Semantics(
                    label: '${context.tr('todays_journey_thought')}: $quote',
                    child: ExcludeSemantics(
                      child: Column(children: [
                        Container(width: 36, height: 2, color: const Color(0xFFE7B75F)),
                        const SizedBox(height: 14),
                        Text(
                          quote,
                          key: const Key('daily_quote'),
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            color: const Color(0xFFF1E9DA),
                            fontSize: large ? 21 : 17,
                            height: 1.45,
                            fontStyle: FontStyle.italic,
                            fontWeight: FontWeight.w500,
                          ),
                        ),
                        const SizedBox(height: 10),
                        Text(context.tr('todays_journey_thought').toUpperCase(),
                            style: const TextStyle(color: Color(0xFF8FA0B8), fontSize: 11, letterSpacing: 1.4, fontWeight: FontWeight.w700)),
                      ]),
                    ),
                  ),
                ),
                if (footer != null) ...[const SizedBox(height: 36), footer!],
              ]),
            ),
          ),
        ),
      ]),
    );
  }
}

/// Faint curving road lines behind the brand (decoration only).
class _RoadLinesPainter extends CustomPainter {
  const _RoadLinesPainter();
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = Colors.white.withValues(alpha: 0.045)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 18
      ..strokeCap = StrokeCap.round;
    final w = size.width, h = size.height;
    canvas.drawPath(
        Path()
          ..moveTo(-40, h * 0.18)
          ..cubicTo(w * 0.35, h * 0.05, w * 0.55, h * 0.42, w + 40, h * 0.30),
        p);
    canvas.drawPath(
        Path()
          ..moveTo(-40, h * 0.86)
          ..cubicTo(w * 0.30, h * 0.70, w * 0.70, h * 1.0, w + 40, h * 0.78),
        p..strokeWidth = 10);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// Daily welcome: the RideBokking name with today's journey quote, at most once per day
/// (Admin can turn it off). Continues by itself after a few seconds, or with one tap.
class IntroScreen extends StatefulWidget {
  const IntroScreen({super.key, required this.onDone});
  final VoidCallback onDone;

  @override
  State<IntroScreen> createState() => _IntroScreenState();
}

class _IntroScreenState extends State<IntroScreen> {
  Timer? _timer;
  bool _done = false;

  @override
  void initState() {
    super.initState();
    _timer = Timer(const Duration(milliseconds: 3200), _finish);
  }

  void _finish() {
    if (_done) return;
    _done = true;
    _timer?.cancel();
    widget.onDone();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: RbColors.ink,
      body: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: _finish,
        child: BrandQuoteView(
          large: true,
          footer: FilledButton.tonal(
            key: const Key('welcome_continue'),
            style: FilledButton.styleFrom(
              backgroundColor: Colors.white.withValues(alpha: 0.12),
              foregroundColor: Colors.white,
              minimumSize: const Size(180, 48),
            ),
            onPressed: _finish,
            child: Text(context.tr('continue')),
          ),
        ),
      ),
    );
  }
}
