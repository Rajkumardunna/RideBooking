import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:ridebokking/core/api_client.dart';
import 'package:ridebokking/core/app_state.dart';
import 'package:ridebokking/core/l10n.dart';
import 'package:ridebokking/core/prefs.dart';
import 'package:ridebokking/core/token_store.dart';
import 'package:ridebokking/ui/theme.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// A fake server: every call returns 404 unless [handler] answers it.
MockClient fakeServer([Future<http.Response?> Function(http.Request r)? handler]) => MockClient((r) async {
      final res = handler == null ? null : await handler(r);
      return res ?? http.Response('{"code":"NOT_FOUND","message":"not found"}', 404);
    });

Future<AppState> makeState({Map<String, Object> prefs = const {}, http.Client? client}) async {
  SharedPreferences.setMockInitialValues(prefs);
  final p = Prefs(await SharedPreferences.getInstance());
  final tokens = MemoryTokenStore();
  final api = ApiClient(baseUrl: () => 'http://test', tokens: tokens, client: client ?? fakeServer());
  return AppState(prefs: p, tokens: tokens, api: api)..ready = true;
}

/// The same MaterialApp setup as the real app, around any screen.
Widget wrap(AppState state, Widget child) => ChangeNotifierProvider<AppState>.value(
      value: state,
      child: Builder(builder: (context) {
        final s = context.watch<AppState>();
        return MaterialApp(
          theme: buildTheme(Brightness.light, s.accent),
          darkTheme: buildTheme(Brightness.dark, s.accent),
          themeMode: s.themeMode,
          locale: s.locale,
          supportedLocales: AppStrings.supportedLanguages.map(Locale.new).toList(),
          localizationsDelegates: const [AppStringsDelegate(), ...GlobalMaterialLocalizations.delegates],
          home: child,
        );
      }),
    );
