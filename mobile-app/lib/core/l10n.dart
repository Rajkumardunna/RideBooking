import 'dart:convert';

import 'package:flutter/services.dart' show rootBundle;
import 'package:material_ui/material_ui.dart';

/// App text in many languages.
/// - Built-in text comes from ARB files in assets/l10n (app_en.arb, app_te.arb, app_hi.arb).
/// - Admin-published text from the server (/api/public/i18n/{lang}) overrides built-in text.
/// - Missing keys fall back to English, then to the key itself.
/// Adding a language = add assets/l10n/app_xx.arb and list it in [supportedLanguages].
class AppStrings {
  AppStrings(this.locale, this._values, this._english);

  final Locale locale;
  final Map<String, String> _values;
  final Map<String, String> _english;

  static const supportedLanguages = <String>['en', 'te', 'hi'];
  static const nativeNames = <String, String>{'en': 'English', 'te': 'తెలుగు', 'hi': 'हिन्दी'};

  /// Server overrides per language, filled by [mergeServer].
  static final Map<String, Map<String, String>> _server = {};
  static final Map<String, Map<String, String>> _cache = {};

  static AppStrings of(BuildContext context) =>
      Localizations.of<AppStrings>(context, AppStrings) ?? AppStrings(const Locale('en'), const {}, const {});

  /// Text for [key]; {name} placeholders are replaced from [args].
  String t(String key, [Map<String, Object?> args = const {}]) {
    var s = _server[locale.languageCode]?[key] ?? _values[key] ?? _english[key] ?? key;
    args.forEach((k, v) => s = s.replaceAll('{$k}', '${v ?? ''}'));
    return s;
  }

  /// The built-in English text of [key].
  String? english(String key) => _english[key];

  bool has(String key) => _values.containsKey(key) || _english.containsKey(key);

  static Future<Map<String, String>> loadArb(String lang) async {
    final cached = _cache[lang];
    if (cached != null) return cached;
    try {
      // Decoded here, not with loadString: loadString hands files over 50 KB (Telugu and Hindi are) to a
      // background isolate, which is slower to start than decoding ~70 KB and never finishes inside widget tests.
      final bytes = await rootBundle.load('assets/l10n/app_$lang.arb');
      final raw = utf8.decode(bytes.buffer.asUint8List(bytes.offsetInBytes, bytes.lengthInBytes));
      final map = (jsonDecode(raw) as Map<String, dynamic>)
        ..removeWhere((k, v) => k.startsWith('@') || v is! String);
      final result = map.map((k, v) => MapEntry(k, v as String));
      _cache[lang] = result;
      return result;
    } catch (_) {
      return const {};
    }
  }

  static void mergeServer(String lang, Map<String, String> values) {
    _server[lang] = {...?_server[lang], ...values};
  }

  static void clearServer() => _server.clear();
}

class AppStringsDelegate extends LocalizationsDelegate<AppStrings> {
  const AppStringsDelegate();

  @override
  bool isSupported(Locale locale) => AppStrings.supportedLanguages.contains(locale.languageCode);

  @override
  Future<AppStrings> load(Locale locale) async {
    final en = await AppStrings.loadArb('en');
    final values = locale.languageCode == 'en' ? en : await AppStrings.loadArb(locale.languageCode);
    return AppStrings(locale, values, en);
  }

  @override
  bool shouldReload(AppStringsDelegate old) => false;
}

extension TrX on BuildContext {
  String tr(String key, [Map<String, Object?> args = const {}]) => AppStrings.of(this).t(key, args);
}
