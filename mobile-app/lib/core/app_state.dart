import 'package:flutter/foundation.dart' show TargetPlatform, defaultTargetPlatform;
import 'package:material_ui/material_ui.dart';

import '../ui/theme.dart';
import 'api_client.dart';
import 'branding.dart';
import 'l10n.dart';
import 'models.dart';
import 'prefs.dart';
import 'push.dart';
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
  bool sessionExpired = false;

  // ---------- startup ----------
  Future<void> init() async {
    final cached = decodeBrandingCache(prefs.brandingCache);
    if (cached != null) config = AppConfig.fromJson(cached);
    await loadConfig();
    if (await tokens.access() != null) {
      try {
        user = UserView.fromJson(await api.get('/api/me') as Map<String, dynamic>);
        _applyUserPrefs();
      } on ApiException catch (e) {
        if (!e.isNetwork) await tokens.clear();
      }
    }
    await loadServerTranslations();
    ready = true;
    notifyListeners();
  }

  Future<void> loadConfig() async {
    try {
      final j = await api.get('/api/public/app-config', auth: false);
      if (j is Map<String, dynamic>) {
        config = AppConfig.fromJson(j);
        if (j['branding'] != null || j['splash'] != null) await prefs.setBrandingCache(brandingCacheOf(j));
      }
    } catch (_) {
      // Offline or endpoint not deployed yet: keep safe defaults.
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
    await tokens.save(tokenResponse['accessToken'] as String, tokenResponse['refreshToken'] as String);
    user = UserView.fromJson(tokenResponse['user'] as Map<String, dynamic>);
    sessionExpired = false;
    await prefs.setGuestMode(false);
    // The backend role decides the start screen: drivers open the Driver dashboard, everyone else Customer home.
    await prefs.setDriverMode(user!.isDriver);
    _applyUserPrefs();
    notifyListeners();
    // Push is optional: no Firebase in this build means nothing is sent (see core/push.dart).
    registerPushToken(api);
  }

  Map<String, String> device() => {
        'deviceId': prefs.deviceId,
        'deviceName': 'RideBokking Test app',
        'platform': defaultTargetPlatform == TargetPlatform.iOS ? 'IOS' : 'ANDROID',
      };

  Future<void> refreshMe() async {
    user = UserView.fromJson(await api.get('/api/me') as Map<String, dynamic>);
    notifyListeners();
  }

  Future<void> logout() async {
    try {
      await api.post('/api/auth/logout');
    } catch (_) {}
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
  /// "Drive with RideBokking" (driver application and its status).
  bool get driverMode => prefs.driverMode && loggedIn;

  Future<void> setDriverMode(bool v) async {
    await prefs.setDriverMode(v);
    notifyListeners();
  }

  // ---------- server ----------
  Future<void> setServer(String url) async {
    await prefs.setServerUrl(url);
    await loadConfig();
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
