import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

/// Small key/value settings kept on the phone (not secret).
/// Tokens are NOT stored here; they go to secure storage (see token_store.dart).
class Prefs {
  Prefs(this._p);
  final SharedPreferences _p;

  static Future<Prefs> load() async => Prefs(await SharedPreferences.getInstance());

  /// Server address built into the app. DEV APKs are built with
  /// `--dart-define=RB_API_BASE=https://<public DEV API>` so testers never type a server address.
  /// Without it (local development) the Android emulator reaches the PC at 10.0.2.2.
  static const defaultServer = String.fromEnvironment('RB_API_BASE', defaultValue: 'http://10.0.2.2:8080');

  /// Environment the APK was built for (DEV, TESTING ...), shown as a badge even before the server answers.
  static const buildEnvironment = String.fromEnvironment('RB_ENV', defaultValue: 'TESTING');

  /// Builds with a built-in HTTPS server (DEV and Live APKs) always use it: an address saved by an older local or
  /// testing build must never override it (those builds have no Server settings screen to correct it).
  /// Local builds (no built-in HTTPS address) use the address typed in Server settings, if any.
  String get serverUrl => resolveServerUrl(saved: _p.getString('serverUrl'), builtIn: defaultServer);
  static bool get hasBuiltInServer => defaultServer.startsWith('https://');

  /// The address the app talks to: a built-in HTTPS address always wins; otherwise the saved one, if any.
  static String resolveServerUrl({required String? saved, required String builtIn}) =>
      builtIn.startsWith('https://') || saved == null || saved.isEmpty ? builtIn : saved;
  Future<void> setServerUrl(String v) => _p.setString('serverUrl', v.trim().replaceAll(RegExp(r'/+$'), ''));

  String get themeMode => _p.getString('themeMode') ?? 'SYSTEM';
  Future<void> setThemeMode(String v) => _p.setString('themeMode', v);

  String get accent => _p.getString('accent') ?? 'TEAL';
  Future<void> setAccent(String v) => _p.setString('accent', v);

  String? get language => _p.getString('language');
  Future<void> setLanguage(String v) => _p.setString('language', v);

  /// Date (yyyy-MM-dd) when the daily welcome (RideBooking name and journey quote) was last shown.
  String? get introLastShown => _p.getString('introLastShown');
  Future<void> setIntroLastShown(String v) => _p.setString('introLastShown', v);

  /// Daily journey quote: include the two faith-inspired quotes (on by default; can be turned off in Profile).
  /// Last branding + splash settings from the server (used by the splash at the next cold start).
  String? get brandingCache => _p.getString('brandingCache');
  Future<void> setBrandingCache(String v) => _p.setString('brandingCache', v);

  /// How many times the start-up splash has been shown (picks the next splash blessing).
  int get splashLaunches => _p.getInt('splashLaunches') ?? 0;
  Future<void> setSplashLaunches(int v) => _p.setInt('splashLaunches', v);

  /// State the phone was last seen in, for the splash route's places (see core/route_places.dart).
  String? get splashState => _p.getString('splashState');
  Future<void> setSplashState(String v) => _p.setString('splashState', v);

  /// Home bus search card: the last From/To the person searched ("id|name"), filled in again next time.
  String? get lastBusFrom => _p.getString('lastBusFrom');
  String? get lastBusTo => _p.getString('lastBusTo');
  Future<void> setLastBusRoute(String from, String to) async {
    await _p.setString('lastBusFrom', from);
    await _p.setString('lastBusTo', to);
  }

  /// Recent bus searches the person cleared on the home screen ("fromId-toId-date"); hidden on this phone only.
  List<String> get hiddenRecentSearches => _p.getStringList('hiddenRecentSearches') ?? const [];
  Future<void> setHiddenRecentSearches(List<String> v) => _p.setStringList('hiddenRecentSearches', v);

  bool get faithQuotes => _p.getBool('faithQuotes') ?? true;
  Future<void> setFaithQuotes(bool v) => _p.setBool('faithQuotes', v);

  /// Guest mode: exploring without an account. No account or token is created for guests.
  bool get guestMode => _p.getBool('guestMode') ?? false;
  Future<void> setGuestMode(bool v) => _p.setBool('guestMode', v);

  bool get driverMode => _p.getBool('driverMode') ?? false;
  Future<void> setDriverMode(bool v) => _p.setBool('driverMode', v);

  /// Build number whose optional update notice the user chose to see later (asked again for a newer build).
  int get updateDismissedBuild => _p.getInt('updateDismissedBuild') ?? 0;
  Future<void> setUpdateDismissedBuild(int v) => _p.setInt('updateDismissedBuild', v);

  String get deviceId {
    var id = _p.getString('deviceId');
    if (id == null) {
      id = 'dev-${DateTime.now().microsecondsSinceEpoch.toRadixString(36)}';
      _p.setString('deviceId', id);
    }
    return id;
  }

  List<Map<String, dynamic>> getJsonList(String key) {
    final raw = _p.getString(key);
    if (raw == null) return [];
    try {
      return (jsonDecode(raw) as List).cast<Map<String, dynamic>>();
    } catch (_) {
      return [];
    }
  }

  Future<void> setJsonList(String key, List<Map<String, dynamic>> v) => _p.setString(key, jsonEncode(v));
}
