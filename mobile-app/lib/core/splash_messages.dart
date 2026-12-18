/// Words on the start-up splash (English only, by the owner's choice on 17-Dec-2026).
///
/// - Line 1 and 2 follow the phone's clock: morning, afternoon, evening, night.
/// - Line 3 is a journey blessing that changes on every app open: the English journey quotes, in a shuffled order
///   per round, so none repeats until all have been shown. Faith-inspired ones follow the user's setting.
/// - Super Admin text (BRANDING settings) still wins over these built-in lines.
library;

import 'journey_quotes.dart';

enum DayPart { morning, afternoon, evening, night }

/// Morning 5–11, afternoon 11–16, evening 16–20, night 20–5 (phone's local time).
DayPart dayPartOf(DateTime now) {
  final h = now.hour;
  if (h >= 5 && h < 11) return DayPart.morning;
  if (h >= 11 && h < 16) return DayPart.afternoon;
  if (h >= 16 && h < 20) return DayPart.evening;
  return DayPart.night;
}

/// The line under the headline, the same at every time of day (owner's choice on 18-Dec-2026, replacing
/// "A fresh road, a fresh start." etc.). Super Admin can change it per time of day (SPLASH settings).
const splashDefaultLine = 'Every journey has a purpose.';

/// Headline and line under it for each part of the day (built-in; Super Admin words win, see SplashConfig.words).
const splashGreetings = <DayPart, (String, String)>{
  DayPart.morning: ('Good morning!', splashDefaultLine),
  DayPart.afternoon: ('Good afternoon!', splashDefaultLine),
  DayPart.evening: ('Good evening!', splashDefaultLine),
  DayPart.night: ('Travelling tonight?', splashDefaultLine),
};

(String, String) splashGreetingFor(DateTime now) => splashGreetings[dayPartOf(now)]!;

/// The blessing for app open number [launch] (0, 1, 2, ...): every quote once per round, a fresh order each round.
String splashBlessingFor(int launch, {bool includeFaith = true}) {
  final all = journeyQuotes['en']!;
  final pool = [for (var i = 0; i < all.length; i++) if (includeFaith || !faithQuoteIndexes.contains(i)) i];
  final n = launch < 0 ? 0 : launch;
  final round = n ~/ pool.length;
  var order = roundOrder(round, pool);
  // Never the same line twice in a row across the end of a round.
  if (round > 0 && order.first == roundOrder(round - 1, pool).last) {
    order = [...order.skip(1), order.first];
  }
  return all[order[n % pool.length]];
}
