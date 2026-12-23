import 'dart:async';
import 'dart:io' show Platform;

import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter/services.dart';
import 'package:flutter_cache_manager/flutter_cache_manager.dart';

/// Keeps the ringtone uploaded in Admin on the phone, so it is downloaded once and rings without waiting.
final _ringtoneCache = CacheManager(Config('rb_ringtones', stalePeriod: const Duration(days: 365), maxNrOfCacheObjects: 3));

/// Rings like a phone call for a new ride request (Android side: RideRing.kt): the ringtone chosen in Admin in a loop,
/// vibration, and a call-style screen over the lock screen. Every call is safe where it is not available.
class RideRing {
  RideRing({required this.server});

  /// Address of the RideBooking server, for uploaded ringtones.
  final String Function() server;

  /// Downloads a ringtone and gives its path (tests replace it).
  static Future<String> Function(String url) download = (url) async => (await _ringtoneCache.getSingleFile(url)).path;

  final Map<String, String> _files = {};
  final Set<String> _loading = {};

  static const _channel = MethodChannel('ridebokking/ride_ring');

  /// Admin settings (localride.ring.*) as the server sends them; missing on an older server, then the defaults apply.
  static Map<String, Object> settings(Object? ring) {
    final r = ring is Map ? ring : const {};
    return {
      'tone': '${r['tone'] ?? 'OLD_PHONE_BELL'}',
      'volume': '${r['volume'] ?? 'ALARM'}',
      'vibrate': r['vibrate'] != false,
      'fullScreen': r['fullScreen'] != false,
    };
  }

  /// The uploaded ringtone on this phone, or null: built-in ringtone, or not downloaded yet. Then the download starts,
  /// so the next request has it; this one rings at once with the built-in bell.
  String? _file(Object? ring) {
    final url = ring is Map ? ring['url'] : null;
    if (url is! String || !url.startsWith('/api/public/ringtones/')) return null;
    final have = _files[url];
    if (have == null && _loading.add(url)) unawaited(_fetch(url));
    return have;
  }

  Future<void> _fetch(String url) async {
    try {
      _files[url] = await download('${server()}$url');
    } catch (_) {
      // No network: tried again with the next request.
    } finally {
      _loading.remove(url);
    }
  }

  /// Rings until [stop], and never longer than [seconds].
  Future<void> start({required Object? ring, required String title, required String text, required int seconds}) =>
      _call('start', {...settings(ring), 'file': ?_file(ring), 'title': title, 'text': text, 'seconds': seconds});

  Future<void> stop() => _call('stop');

  /// Gets the phone ready for ride requests (downloads an uploaded ringtone too) and returns what the driver still has to allow:
  /// "notifications", "full_screen", "battery" (empty = all fine).
  Future<List<String>> prepare(Object? ring) async {
    if (supported) _file(ring);
    return ((await _call('prepare', settings(ring))) as List?)?.map((e) => '$e').toList() ?? const [];
  }

  static bool get supported => !kIsWeb && (Platform.isAndroid || Platform.environment.containsKey('FLUTTER_TEST'));

  /// Android 13+: the "allow notifications" question. Does nothing when already answered.
  Future<void> askNotifications() => _call('askNotifications');

  Future<void> openSettings(String kind) => _call('openSettings', {'kind': kind});

  Future<Object?> _call(String method, [Map<String, Object>? args]) async {
    if (!supported) return null;
    try {
      return await _channel.invokeMethod<Object?>(method, args);
    } on PlatformException {
      return null;
    } on MissingPluginException {
      return null;
    }
  }
}
