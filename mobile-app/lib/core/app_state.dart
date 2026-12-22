import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart' show TargetPlatform, defaultTargetPlatform;
import 'package:material_ui/material_ui.dart';

import '../ui/theme.dart';
import 'api_client.dart';
import 'branding.dart';
import 'l10n.dart';
import 'models.dart';
import 'prefs.dart';
import 'push.dart';
import 'services_availability.dart';
import 'token_store.dart';

/// Everything the whole app needs: server, login, user, theme, language, driver mode.
class AppState extends ChangeNotifier {
  AppState({required this.prefs, required this.tokens, ApiClient? api}) {
    this.api = api ?? ApiClient(baseUrl: () => prefs.serverUrl, tokens: tokens);
    this.api.language = locale.languageCode;
    this.api.onSessionExpired = _expired;
  }

  final Prefs prefs;
  final TokenStore tokens;
  late final ApiClient api;

  UserView? user;
  AppConfig config = AppConfig.fallback();
  bool ready = false;

  /// Services shown in the customer app, from the Admin > Cities switches (see [ServiceAvailability]).
  ServiceAvailability services = ServiceAvailability.all;
  List<City>? _serviceCities;
  double? _lat, _lng;
  bool sessionExpired = false;

  // ---------- startup ----------
  /// Longest the splash waits for optional start-up data (settings, translations). They keep loading after that
  /// and update the screens when they arrive; until then the cached or built-in values are used.
  static const optionalStartupWait = Duration(seconds: 6);

  /// Longest the splash waits to restore a signed-in session before offering "Try again".
  static const sessionRestoreWait = Duration(seconds: 20);

  /// True when a signed-in session could not be checked because the server did not answer. The app then shows
  /// a "Try again" screen instead of an endless splash (the sign-in is kept; nothing is logged out).
  bool sessionCheckFailed = false;

  final _skipStartup = Completer<void>();

  /// Goes up on every sign-in and sign-out, so a slow start-up check cannot undo what the person did meanwhile.
  int _session = 0;

  /// Skip on the splash: stop waiting for the server. Settings and the sign-in check go on in the background.
  void skipStartupWait() {
    if (!_skipStartup.isCompleted) _skipStartup.complete();
  }

  /// Start-up: never waits forever. Only restoring a signed-in session is required; everything else is optional.
  Future<void> init() async {
    final cached = decodeBrandingCache(prefs.brandingCache);
    if (cached != null) config = AppConfig.fromJson(cached);
    // A sleeping hosted server starts waking now, while the splash is on screen.
    unawaited(api.ping());
    final optional = Future.wait([loadConfig(), loadServerTranslations(), loadServiceCities()]);
    await Future.any<void>([optional.timeout(optionalStartupWait, onTimeout: () => const []), _skipStartup.future]);
    var checked = false;
    final session = _restoreSession().whenComplete(() => checked = true);
    await Future.any<void>([
      session,
      _skipStartup.future.then((_) async {
        final saved = await _savedProfile();
        if (checked) return;
        // Without a saved profile (first open after an update) the sign-in check is still needed.
        if (saved == null) return session;
        user = saved;
        _applyUserPrefs();
      }),
    ]);
    ready = true;
    notifyListeners();
    if (!checked) {
      await session;
      notifyListeners();
    }
    _startPush();
  }

  Future<UserView?> _savedProfile() async {
    try {
      if (await tokens.access() == null) return null;
      final raw = await tokens.profile();
      return raw == null ? null : UserView.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } catch (_) {
      return null; // unreadable: wait for the server instead
    }
  }

  Future<void> _saveProfile() async {
    final u = user;
    if (u == null) return;
    try {
      await tokens.saveProfile(jsonEncode(u.toJson()));
    } catch (_) {
      // Only a shortcut for the next start.
    }
  }

  /// Firebase push (only when the build has the Firebase settings). Sends the token for the signed-in login.
  void _startPush() {
    unawaited(initPush(onToken: () async {
      if (loggedIn) await registerPushToken(api);
    }));
  }

  /// "Try again" on the start-up problem screen.
  Future<void> retryStartup() async {
    sessionCheckFailed = false;
    notifyListeners();
    unawaited(loadConfig());
    unawaited(loadServiceCities());
    await _restoreSession();
    notifyListeners();
  }

  Future<void> _restoreSession() async {
    if (await tokens.access() == null) return;
    final session = _session;
    try {
      final me = await api.get('/api/me').timeout(sessionRestoreWait);
      if (session != _session) return; // signed out or in again meanwhile
      user = UserView.fromJson(me as Map<String, dynamic>);
      sessionCheckFailed = false;
      _applyUserPrefs();
      await _saveProfile();
    } on ApiException catch (e) {
      if (session != _session) return;
      if (e.isNetwork || (user != null && e.status >= 500)) {
        sessionCheckFailed = user == null; // after Skip the app is already open: stay there
      } else {
        await tokens.clear(); // the server answered: the saved sign-in is no longer valid
        _expired();
      }
    } on TimeoutException {
      if (session == _session) sessionCheckFailed = user == null;
    }
  }

  Future<void> loadConfig() async {
    try {
      final j = await api.get('/api/public/app-config', auth: false);
      if (j is Map<String, dynamic>) {
        config = AppConfig.fromJson(j);
        if (j['branding'] != null || j['splash'] != null) await prefs.setBrandingCache(brandingCacheOf(j));
        if (ready) notifyListeners(); // arrived after start-up: refresh the screens
      }
    } catch (_) {
      // Offline or endpoint not deployed yet: keep safe defaults.
    }
  }

  /// Active cities with their service switches. On failure the last known list (or "show everything") stays.
  Future<void> loadServiceCities() async {
    try {
      final j = await api.get('/api/public/cities', auth: false);
      if (j is List) {
        _serviceCities = j.whereType<Map<String, dynamic>>().map(City.fromJson).toList();
        _updateServices();
      }
    } catch (_) {
      // Offline: keep what we have; the backend still refuses bookings for services that are off.
    }
  }

  /// The active city nearest to the phone (home screen "Eluru, Andhra Pradesh" line and the bus card's From).
  /// Null until both the city list and the phone's location are known.
  City? get nearestCity {
    final list = _serviceCities;
    final la = _lat, ln = _lng;
    if (list == null || list.isEmpty || la == null || ln == null || (la == 0 && ln == 0)) return null;
    City? best;
    var bestKm = double.infinity;
    for (final c in list) {
      if (c.lat == 0 && c.lng == 0) continue;
      final d = distanceKm(la, ln, c.lat, c.lng);
      if (d < bestKm) {
        bestKm = d;
        best = c;
      }
    }
    return best;
  }

  double? get lat => _lat;
  double? get lng => _lng;

  /// The phone's position (home screen map). LocalRide and FriendlyRide then follow the nearby city's switches.
  void setServiceLocation(double? lat, double? lng) {
    _lat = lat;
    _lng = lng;
    _updateServices();
  }

  void _updateServices() {
    final list = _serviceCities;
    if (list == null) return;
    final next = ServiceAvailability.from(list, lat: _lat, lng: _lng);
    if (next != services) {
      services = next;
      if (ready) notifyListeners();
    }
  }

  /// Admin-published translations override the built-in ARB text.
  Future<void> loadServerTranslations() async {
    try {
      final j = await api.get('/api/public/i18n/${locale.languageCode}', auth: false);
      final map = j is Map<String, dynamic> && j['messages'] is Map ? j['messages'] as Map : j;
      if (map is Map) {
        AppStrings.mergeServer(locale.languageCode,
            map.map((k, v) => MapEntry('$k', '$v'))..removeWhere((k, v) => k == 'language' || k == 'messages'));
        if (ready) notifyListeners();
      }
    } catch (_) {}
  }

  // ---------- login ----------
  bool get loggedIn => user != null;

  /// Exploring without an account (public information only). Booking, payment and account screens ask to sign in.
  bool get guest => user == null && prefs.guestMode;

  Future<void> enterGuest() async {
    await prefs.setGuestMode(true);
    sessionExpired = false;
    notifyListeners();
  }

  /// Back to the welcome screen from guest mode.
  Future<void> leaveGuest() async {
    await prefs.setGuestMode(false);
    notifyListeners();
  }

  Future<void> onLoggedIn(Map<String, dynamic> tokenResponse) async {
    _session++;
    await tokens.save(tokenResponse['accessToken'] as String, tokenResponse['refreshToken'] as String);
    user = UserView.fromJson(tokenResponse['user'] as Map<String, dynamic>);
    sessionExpired = false;
    await _saveProfile();
    await prefs.setGuestMode(false);
    // The backend role decides the start screen: drivers open the Driver dashboard, everyone else Customer home.
    await prefs.setDriverMode(user!.isDriver);
    _applyUserPrefs();
    notifyListeners();
    // Push is optional: no Firebase in this build means nothing is sent (see core/push.dart).
    registerPushToken(api);
    _startPush();
  }

  Map<String, String> device() => {
        'deviceId': prefs.deviceId,
        'deviceName': 'RideBooking app',
        'platform': defaultTargetPlatform == TargetPlatform.iOS ? 'IOS' : 'ANDROID',
      };

  Future<void> refreshMe() async {
    user = UserView.fromJson(await api.get('/api/me') as Map<String, dynamic>);
    await _saveProfile();
    notifyListeners();
  }

  Future<void> logout() async {
    try {
      await api.post('/api/auth/logout');
    } catch (_) {}
    _session++;
    await tokens.clear();
    user = null;
    await prefs.setDriverMode(false);
    notifyListeners();
  }

  void _expired() {
    if (user != null) {
      user = null;
      sessionExpired = true;
      notifyListeners();
    }
  }

  // ---------- theme ----------
  ThemeMode get themeMode => switch (prefs.themeMode) {
        'LIGHT' => ThemeMode.light,
        'DARK' => ThemeMode.dark,
        _ => ThemeMode.system,
      };

  Accent get accent => AccentX.fromApi(prefs.accent);

  Future<void> setTheme(String mode) async {
    await prefs.setThemeMode(mode);
    notifyListeners();
    _saveRemote({'themeMode': mode});
  }

  Future<void> setAccent(Accent a) async {
    await prefs.setAccent(a.apiName);
    notifyListeners();
    _saveRemote({'accentColor': a.apiName});
  }

  /// Redraws screens after a phone-only setting changed (for example the daily quote preference).
  void refresh() => notifyListeners();

  // ---------- language ----------
  Locale get locale {
    final l = prefs.language ?? config.defaultLanguage;
    return Locale(AppStrings.supportedLanguages.contains(l) ? l : 'en');
  }

  Future<void> setLanguage(String code) async {
    await prefs.setLanguage(code);
    api.language = code;
    await loadServerTranslations();
    notifyListeners();
    _saveRemote({'preferredLanguage': code});
  }

  // ---------- driver mode ----------
  /// Driver dashboard: on by default for DRIVER accounts after login; others reach it only through
  /// "Drive with RideBooking" (driver application and its status).
  bool get driverMode => prefs.driverMode && loggedIn;

  Future<void> setDriverMode(bool v) async {
    await prefs.setDriverMode(v);
    notifyListeners();
  }

  // ---------- server ----------
  Future<void> setServer(String url) async {
    await prefs.setServerUrl(url);
    await loadConfig();
    await loadServiceCities();
    notifyListeners();
  }

  void _applyUserPrefs() {
    final u = user;
    if (u == null) return;
    if (prefs.language == null && AppStrings.supportedLanguages.contains(u.preferredLanguage)) {
      prefs.setLanguage(u.preferredLanguage);
      api.language = u.preferredLanguage;
    }
  }

  void _saveRemote(Map<String, Object?> body) {
    if (user == null) return;
    api.put('/api/me', body).catchError((_) => null);
  }
}
