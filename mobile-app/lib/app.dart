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
    return s.loggedIn || s.guest ? const HomeShell() : const LoginScreen();
  }
}

class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: Container(
        width: double.infinity,
        decoration: const BoxDecoration(
          gradient: LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: [RbColors.ink, RbColors.inkSoft]),
        ),
        child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
          TweenAnimationBuilder<double>(
            tween: Tween(begin: 0.85, end: 1),
            duration: const Duration(milliseconds: 700),
            curve: Curves.easeOutBack,
            builder: (context, v, child) => Transform.scale(scale: v, child: child),
            child: const BrandMark(size: 84),
          ),
          const SizedBox(height: 22),
          const Text('RideBokking',
              style: TextStyle(color: Colors.white, fontSize: 30, fontWeight: FontWeight.w800, letterSpacing: -0.6)),
          const SizedBox(height: 6),
          const Text('Bus · Carpool · Local rides', style: TextStyle(color: Color(0xFFB9C6D8), fontSize: 14)),
          const SizedBox(height: 36),
          const SizedBox(width: 26, height: 26, child: CircularProgressIndicator(strokeWidth: 2.5, color: Colors.white)),
        ]),
      ),
    );
  }
}

/// RideBokking logo: a rounded tile with a winding route from a start ring to a destination pin.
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
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [Color.lerp(accent, Colors.white, 0.08)!, Color.lerp(accent, RbColors.ink, 0.45)!],
          ),
          borderRadius: BorderRadius.circular(size * 0.28),
          boxShadow: [BoxShadow(color: accent.withValues(alpha: 0.35), blurRadius: size * 0.3, offset: Offset(0, size * 0.08))],
        ),
        child: CustomPaint(painter: _RoutePainter()),
      ),
    );
  }
}

class _RoutePainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final road = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeWidth = w * 0.085
      ..strokeCap = StrokeCap.round;
    final path = Path()
      ..moveTo(w * 0.27, w * 0.74)
      ..cubicTo(w * 0.27, w * 0.50, w * 0.70, w * 0.62, w * 0.70, w * 0.40);
    canvas.drawPath(path, road);
    // Start: ring
    canvas.drawCircle(Offset(w * 0.27, w * 0.74), w * 0.085,
        Paint()..color = Colors.white..style = PaintingStyle.stroke..strokeWidth = w * 0.06);
    // Destination: filled pin dot with a soft halo
    canvas.drawCircle(Offset(w * 0.70, w * 0.30), w * 0.16, Paint()..color = Colors.white.withValues(alpha: 0.22));
    canvas.drawCircle(Offset(w * 0.70, w * 0.30), w * 0.095, Paint()..color = Colors.white);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
