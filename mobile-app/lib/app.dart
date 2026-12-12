import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import 'core/app_state.dart';
import 'core/intro_policy.dart';
import 'core/l10n.dart';
import 'features/auth/login_screen.dart';
import 'features/home/home_shell.dart';
import 'features/intro/intro_screen.dart';
import 'ui/theme.dart';
import 'ui/widgets.dart';

class RideBokkingApp extends StatelessWidget {
  const RideBokkingApp({super.key});

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    return MaterialApp(
      title: 'RideBokking',
      debugShowCheckedModeBanner: false,
      theme: buildTheme(Brightness.light, s.accent),
      darkTheme: buildTheme(Brightness.dark, s.accent),
      themeMode: s.themeMode,
      locale: s.locale,
      supportedLocales: AppStrings.supportedLanguages.map(Locale.new).toList(),
      localizationsDelegates: const [AppStringsDelegate(), ...GlobalMaterialLocalizations.delegates],
      builder: (context, child) => TestingBanner(child: child ?? const SizedBox()),
      home: const RootGate(),
    );
  }
}

/// Splash → (EverlastingLove intro once a day) → login or home.
class RootGate extends StatefulWidget {
  const RootGate({super.key});
  @override
  State<RootGate> createState() => _RootGateState();
}

class _RootGateState extends State<RootGate> {
  bool _introDone = false;

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    if (!s.ready) return const SplashScreen();
    if (!_introDone &&
        IntroPolicy.shouldShow(enabled: s.config.introEnabled, lastShown: s.prefs.introLastShown, now: DateTime.now())) {
      return IntroScreen(onDone: () {
        s.prefs.setIntroLastShown(IntroPolicy.dayKey(DateTime.now()));
        setState(() => _introDone = true);
      });
    }
    return s.loggedIn ? const HomeShell() : const LoginScreen();
  }
}

class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: RbColors.ink,
      body: Center(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const BrandMark(size: 72),
          const SizedBox(height: 20),
          Text('RideBokking',
              style: Theme.of(context).textTheme.headlineMedium?.copyWith(color: Colors.white, fontWeight: FontWeight.w800)),
          const SizedBox(height: 28),
          const SizedBox(width: 28, height: 28, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white)),
        ]),
      ),
    );
  }
}

/// Simple logo: a rounded square with a route line and two stops.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 48});
  final double size;
  @override
  Widget build(BuildContext context) {
    final accent = context.watch<AppState>().accent.color;
    return Semantics(
      label: 'RideBokking',
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          gradient: LinearGradient(colors: [accent, Color.lerp(accent, Colors.black, 0.35)!]),
          borderRadius: BorderRadius.circular(size * 0.3),
        ),
        child: Icon(Icons.alt_route_rounded, color: Colors.white, size: size * 0.6),
      ),
    );
  }
}
