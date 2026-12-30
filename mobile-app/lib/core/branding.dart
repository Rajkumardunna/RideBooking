/// Official branding text and splash animation settings, in one place.
///
/// Where the values come from (first match wins):
///  1. Super Admin settings sent in /api/public/app-config ("branding" and "splash"; every change needs a reason
///     and is audit-logged on the server). A language-specific value (te, hi) beats the all-language value ("*").
///  2. The app's built-in text in the user's language (assets/l10n: brand_tagline, brand_devotional,
///     brand_journey_tagline), which Admin-published translations can also override.
/// The last server values are kept on the phone, so the splash uses them from the next cold start.
library;

import 'dart:convert';

import 'splash_messages.dart';

/// Vehicles the splash can show, in the default order.
enum SplashVehicle { car, bus, bike, auto }

enum RouteStyle { dashed, solid, glow }

/// The picture behind the splash text: ROUTE_STARS (glowing route between cities under a starry sky, default
/// since 17-Dec-2026) or ROAD (the earlier evening city road with traffic).
enum SplashSceneStyle { routeStars, road }

/// What to show when the phone asks for less motion.
enum ReducedMotion { staticLayout, fade }

/// What to show when the phone is too slow for smooth animation.
enum LowEndFallback { simple, staticLayout }

T _enumFrom<T extends Enum>(List<T> values, Object? raw, T fallback, [Map<String, T> alias = const {}]) {
  final s = '${raw ?? ''}'.trim().toUpperCase();
  if (alias.containsKey(s)) return alias[s]!;
  for (final v in values) {
    if (v.name.toUpperCase() == s) return v;
  }
  return fallback;
}

class SplashConfig {
  const SplashConfig({
    this.enabled = true,
    this.duration = const Duration(milliseconds: 2600),
    this.vehicles = SplashVehicle.values,
    this.routeStyle = RouteStyle.dashed,
    this.reducedMotion = ReducedMotion.staticLayout,
    this.lowEndFallback = LowEndFallback.simple,
    this.scene = SplashSceneStyle.routeStars,
    this.words = const {},
    this.blessings = const [],
  });

  /// Super Admin words per part of the day: (headline, line); null = the built-in words.
  final Map<DayPart, (String?, String?)> words;

  /// Super Admin blessing lines (one per app open); empty = the built-in blessings.
  final List<String> blessings;

  /// Super Admin blessing for app open number [launch], or null when none were set.
  String? blessingFor(int launch) => blessings.isEmpty ? null : blessings[(launch < 0 ? 0 : launch) % blessings.length];

  final bool enabled;
  final Duration duration;
  final List<SplashVehicle> vehicles;
  final RouteStyle routeStyle;
  final ReducedMotion reducedMotion;
  final LowEndFallback lowEndFallback;
  final SplashSceneStyle scene;

  factory SplashConfig.fromJson(Object? j) {
    if (j is! Map) return const SplashConfig();
    final ms = j['durationMs'] is num ? (j['durationMs'] as num).toInt().clamp(1500, 6000) : 2600;
    final raw = j['vehicles'] is List ? (j['vehicles'] as List) : const [];
    final vehicles = <SplashVehicle>[];
    for (final v in raw) {
      final match = SplashVehicle.values.where((e) => e.name.toUpperCase() == '$v'.toUpperCase());
      if (match.isNotEmpty && !vehicles.contains(match.first)) vehicles.add(match.first);
    }
    return SplashConfig(
      enabled: j['enabled'] is bool ? j['enabled'] as bool : true,
      duration: Duration(milliseconds: ms),
      vehicles: vehicles.isEmpty ? SplashVehicle.values : vehicles,
      routeStyle: _enumFrom(RouteStyle.values, j['routeStyle'], RouteStyle.dashed),
      reducedMotion: _enumFrom(ReducedMotion.values, j['reducedMotion'], ReducedMotion.staticLayout,
          {'STATIC': ReducedMotion.staticLayout}),
      lowEndFallback: _enumFrom(LowEndFallback.values, j['lowEndFallback'], LowEndFallback.simple,
          {'STATIC': LowEndFallback.staticLayout}),
      scene: _enumFrom(SplashSceneStyle.values, j['scene'], SplashSceneStyle.routeStars,
          {'ROUTE_STARS': SplashSceneStyle.routeStars}),
      words: _words(j['text']),
      blessings: [
        if (j['text'] is Map && (j['text'] as Map)['blessings'] is List)
          for (final b in (j['text'] as Map)['blessings'] as List)
            if ('$b'.trim().isNotEmpty) '$b'.trim(),
      ],
    );
  }

  static Map<DayPart, (String?, String?)> _words(Object? t) {
    if (t is! Map) return const {};
    String? clean(Object? v) => v is String && v.trim().isNotEmpty ? v.trim() : null;
    return {
      for (final p in DayPart.values)
        if (t[p.name] is Map) p: (clean((t[p.name] as Map)['greeting']), clean((t[p.name] as Map)['line'])),
    };
  }
}

class BrandingConfig {
  const BrandingConfig({
    this.appName = 'RideBooking',
    this.services = const ['BookTheBus', 'FriendlyRide', 'LocalRide'],
    this.overrides = const {},
    this.showDevotional = true,
  });

  final String appName;

  /// Service display names in order (bus, FriendlyRide, LocalRide).
  final List<String> services;

  /// tagline / devotional / journeyTagline → language ("*", "te", "hi") → text.
  final Map<String, Map<String, String>> overrides;
  final bool showDevotional;

  /// Built-in translation key for each configurable text.
  static const textKeys = {
    'tagline': 'brand_tagline',
    'devotional': 'brand_devotional',
    'journeyTagline': 'brand_journey_tagline',
  };

  String get servicesLine => services.join(' · ');

  /// Super Admin text for [field] in [lang] (language value first, then all languages), or null when not set.
  String? override(String field, String lang) {
    final o = overrides[field];
    final v = o?[lang] ?? o?['*'];
    return v != null && v.trim().isNotEmpty ? v.trim() : null;
  }

  /// The text to show for [field] in [lang]: server override for the language, then for all languages,
  /// then the built-in translation via [translate].
  String text(String field, String lang, String Function(String key) translate) {
    final o = overrides[field];
    final v = o?[lang] ?? o?['*'];
    if (v != null && v.trim().isNotEmpty) return v.trim();
    return translate(textKeys[field] ?? field);
  }

  factory BrandingConfig.fromJson(Object? j) {
    if (j is! Map) return const BrandingConfig();
    final name = j['appName'];
    final svc = j['services'];
    final services = svc is List
        ? svc.map((e) => e is Map ? '${e['name'] ?? ''}' : '$e').where((e) => e.isNotEmpty).toList()
        : const <String>[];
    final overrides = <String, Map<String, String>>{};
    if (j['text'] is Map) {
      (j['text'] as Map).forEach((field, langs) {
        if (langs is Map && textKeys.containsKey('$field')) {
          overrides['$field'] = {
            for (final e in langs.entries)
              if ('${e.value}'.trim().isNotEmpty) '${e.key}': '${e.value}'.trim(),
          };
        }
      });
    }
    return BrandingConfig(
      appName: name is String && name.trim().isNotEmpty ? name.trim() : 'RideBooking',
      services: services.isEmpty ? const ['BookTheBus', 'FriendlyRide', 'LocalRide'] : services,
      overrides: overrides,
      showDevotional: j['showDevotional'] is bool ? j['showDevotional'] as bool : true,
    );
  }
}

/// The part of app-config kept on the phone for the next cold start (no personal data).
String brandingCacheOf(Map<String, dynamic> appConfig) =>
    jsonEncode({
      'branding': appConfig['branding'],
      'splash': appConfig['splash'],
      // So the booking home does not flash at the next start while customer booking is off.
      if (appConfig['customerBooking'] == false) ...{
        'customerBooking': false,
        'launch': appConfig['launch'],
        'portals': appConfig['portals'],
      },
    });

Map<String, dynamic>? decodeBrandingCache(String? raw) {
  if (raw == null || raw.isEmpty) return null;
  try {
    final j = jsonDecode(raw);
    return j is Map<String, dynamic> ? j : null;
  } catch (_) {
    return null;
  }
}
