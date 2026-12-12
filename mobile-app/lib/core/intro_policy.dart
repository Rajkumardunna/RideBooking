/// EverlastingLove intro rule: show at most once per calendar day, and only if the Admin flag is on.
class IntroPolicy {
  static String dayKey(DateTime now) =>
      '${now.year.toString().padLeft(4, '0')}-${now.month.toString().padLeft(2, '0')}-${now.day.toString().padLeft(2, '0')}';

  static bool shouldShow({required bool enabled, required String? lastShown, required DateTime now}) =>
      enabled && lastShown != dayKey(now);
}
