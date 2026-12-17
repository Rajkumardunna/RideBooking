import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/journey_quotes.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';
import 'journey_splash.dart';

/// Today's journey quote in the app language (English if the language has no quotes).
String todaysQuote(BuildContext context) {
  final s = context.read<AppState>();
  return quoteFor(DateTime.now(), s.locale.languageCode, includeFaith: s.prefs.faithQuotes);
}

/// Daily welcome: the RideBooking name with today's journey quote, at most once per day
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
  void didChangeDependencies() {
    super.didChangeDependencies();
    // Long enough to see the journey animation and read the text; one tap continues earlier.
    _timer ??= Timer(context.read<AppState>().config.splash.duration + const Duration(milliseconds: 1400), _finish);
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
        child: JourneySplash(
          tallFooter: true,
          footer: Column(children: [
            _TodaysQuote(quote: todaysQuote(context)),
            const SizedBox(height: 22),
            FilledButton.tonal(
              key: const Key('welcome_continue'),
              style: FilledButton.styleFrom(
                backgroundColor: Colors.white.withValues(alpha: 0.12),
                foregroundColor: Colors.white,
                minimumSize: const Size(180, 48),
              ),
              onPressed: _finish,
              child: Text(context.tr('continue')),
            ),
          ]),
        ),
      ),
    );
  }
}

/// Today's journey thought on the daily welcome (kept from the earlier welcome screen).
class _TodaysQuote extends StatelessWidget {
  const _TodaysQuote({required this.quote});
  final String quote;
  @override
  Widget build(BuildContext context) => Semantics(
        label: '${context.tr('todays_journey_thought')}: $quote',
        child: ExcludeSemantics(
          child: Column(children: [
            Text(quote,
                key: const Key('daily_quote'),
                textAlign: TextAlign.center,
                style: const TextStyle(color: Color(0xFFF1E9DA), fontSize: 15, height: 1.45, fontStyle: FontStyle.italic)),
            const SizedBox(height: 6),
            Text(context.tr('todays_journey_thought').toUpperCase(),
                style: const TextStyle(color: Color(0xFF8FA0B8), fontSize: 10.5, letterSpacing: 1.4, fontWeight: FontWeight.w700)),
          ]),
        ),
      );
}
