/// Sign-up page words and the launch offer (Admin > Launch offer), from /api/public/app-config.
/// Texts come per language with the numbers already filled in; a missing language shows English.
class LaunchConfig {
  const LaunchConfig({this.title = const {}, this.text = const {}, this.driver = const LaunchCard(), this.bus = const LaunchCard()});

  final Map<String, String> title;
  final Map<String, String> text;
  final LaunchCard driver;
  final LaunchCard bus;

  static Map<String, String> texts(Object? j) => j is Map ? {for (final e in j.entries) '${e.key}': '${e.value}'} : const {};

  static String pick(Map<String, String> t, String lang) => t[lang] ?? t['en'] ?? '';

  factory LaunchConfig.fromJson(Object? j) => j is Map
      ? LaunchConfig(title: texts(j['title']), text: texts(j['text']), driver: LaunchCard.fromJson(j['driver']), bus: LaunchCard.fromJson(j['bus']))
      : const LaunchConfig();
}

class LaunchCard {
  const LaunchCard({this.open = false, this.text = const {}, this.offer = const {}, this.spotsLeft = const {}, this.price = const {}, this.counts = const {}, this.image});

  /// The free-months offer is on and has spots left. The sign-up itself is always possible.
  final bool open;
  final Map<String, String> text;
  final Map<String, String> offer;
  final Map<String, String> spotsLeft;

  /// Monthly price line, shown also when the offer is closed.
  final Map<String, String> price;

  /// "12 registered · 5 in process · 2 rejected"; empty when Admin hides it.
  final Map<String, String> counts;
  final String? image;

  factory LaunchCard.fromJson(Object? j) => j is Map
      ? LaunchCard(
          open: j['open'] == true,
          text: LaunchConfig.texts(j['text']),
          offer: LaunchConfig.texts(j['offer']),
          spotsLeft: LaunchConfig.texts(j['spotsLeft']),
          price: LaunchConfig.texts(j['price']),
          counts: LaunchConfig.texts(j['counts']),
          image: j['image'] is String ? j['image'] as String : null,
        )
      : const LaunchCard();
}
