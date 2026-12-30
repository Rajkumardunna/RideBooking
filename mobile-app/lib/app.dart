import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import 'core/app_state.dart';
import 'core/intro_policy.dart';
import 'core/l10n.dart';
import 'features/auth/login_screen.dart';
import 'features/home/home_shell.dart';
import 'features/home/launch_home.dart';
import 'features/intro/intro_screen.dart';
import 'features/intro/journey_splash.dart';
import 'ui/theme.dart';
import 'ui/widgets.dart';

class RideBokkingApp extends StatelessWidget {
  const RideBokkingApp({super.key});

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    return MaterialApp(
      title: 'RideBooking',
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

/// Splash → (daily welcome with the journey quote, once a day) → login or home.
class RootGate extends StatefulWidget {
  const RootGate({super.key});
  @override
  State<RootGate> createState() => _RootGateState();
}

class _RootGateState extends State<RootGate> {
  bool _introDone = false;

  /// Skip (or a tap) on the splash: go on now, and no welcome screen with the same scene after it.
  bool _skipped = false;

  /// The start-up splash stays until the Route of stars is back at Pothavaram (owner's ask, 19-Dec-2026), even
  /// when start-up finishes sooner. Null until the first build: already started (tests, restarts) = no splash.
  bool? _splashDone;
  Timer? _splashLimit;

  void _finishSplash() {
    _splashLimit?.cancel();
    if (mounted && _splashDone != true) setState(() => _splashDone = true);
  }

  void _skip() {
    final s = context.read<AppState>();
    s.prefs.setIntroLastShown(IntroPolicy.dayKey(DateTime.now()));
    s.skipStartupWait();
    _skipped = _introDone = true;
    _finishSplash();
  }

  @override
  void dispose() {
    _splashLimit?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    if (_splashDone == null) {
      _splashDone = s.ready;
      // Never longer than this for the animation alone (a paused or very slow phone).
      if (!s.ready) _splashLimit = Timer(SplashScreen.maxWait, _finishSplash);
    }
    if (_skipped && !s.ready) return const StartingScreen();
    if (!s.ready || _splashDone != true) return SplashScreen(onDone: _finishSplash, onSkip: _skip);
    // A signed-in session could not be checked (server not answering): explain and offer Try again, never spin forever.
    if (s.sessionCheckFailed) return const StartupProblemScreen();
    if (!_introDone &&
        IntroPolicy.shouldShow(enabled: s.config.introEnabled, lastShown: s.prefs.introLastShown, now: DateTime.now())) {
      return IntroScreen(onDone: () {
        s.prefs.setIntroLastShown(IntroPolicy.dayKey(DateTime.now()));
        setState(() => _introDone = true);
      });
    }
    if (!s.loggedIn && !s.config.customerBooking) return const LaunchHome();
    return s.loggedIn || s.guest ? const HomeShell() : const LoginScreen();
  }
}

/// First screen while the app starts: the "Journey Begins" animation with the brand text.
/// It stays until start-up has finished AND the route has gone round once (about 3.5 s); a tap or Skip ends the
/// wait at once, for the animation and for the server.
class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key, this.onDone, this.onSkip});

  /// The route is back at Pothavaram.
  final VoidCallback? onDone;

  /// The user tapped the screen or pressed Skip.
  final VoidCallback? onSkip;

  /// The longest the splash waits for the animation alone.
  static const maxWait = Duration(seconds: 6);

  @override
  Widget build(BuildContext context) => Scaffold(
        backgroundColor: RbColors.ink,
        body: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTap: onSkip,
          child: Stack(children: [
            Positioned.fill(
              child: JourneySplash(
                countLaunch: true,
                onRouteDone: onDone,
                footer: Semantics(
                  label: context.tr('splash_loading'),
                  child: const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.2, color: Color(0xFF8FA0B8))),
                ),
              ),
            ),
            if (onSkip != null)
              Positioned(
                top: 0,
                right: 0,
                child: SafeArea(
                  child: Padding(
                    padding: const EdgeInsets.all(12),
                    child: TextButton(
                      key: const Key('splash_skip'),
                      onPressed: onSkip,
                      style: TextButton.styleFrom(
                        foregroundColor: Colors.white,
                        shape: StadiumBorder(side: BorderSide(color: Colors.white.withValues(alpha: 0.35))),
                      ),
                      child: const Text('Skip'),
                    ),
                  ),
                ),
              ),
          ]),
        ),
      );
}

/// After Skip, when the sign-in still has to be checked and no profile is saved on this phone yet.
class StartingScreen extends StatelessWidget {
  const StartingScreen({super.key});
  @override
  Widget build(BuildContext context) => Scaffold(
        body: Center(
          child: Column(mainAxisSize: MainAxisSize.min, children: [
            const BrandMark(size: 64),
            const SizedBox(height: RbSpace.lg),
            const SizedBox(width: 24, height: 24, child: CircularProgressIndicator(strokeWidth: 2.4)),
            const SizedBox(height: RbSpace.md),
            Text(context.tr('splash_loading'), key: const Key('startup_waiting')),
          ]),
        ),
      );
}

/// Shown when the server did not answer while restoring a signed-in session. The sign-in is kept.
class StartupProblemScreen extends StatefulWidget {
  const StartupProblemScreen({super.key});
  @override
  State<StartupProblemScreen> createState() => _StartupProblemScreenState();
}

class _StartupProblemScreenState extends State<StartupProblemScreen> {
  bool _busy = false;

  Future<void> _retry() async {
    setState(() => _busy = true);
    await context.read<AppState>().retryStartup();
    if (mounted) setState(() => _busy = false);
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(RbSpace.xl),
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              const BrandMark(size: 64),
              const SizedBox(height: RbSpace.lg),
              Text(context.tr('startup_problem_title'), key: const Key('startup_problem'), textAlign: TextAlign.center, style: t.titleLarge),
              const SizedBox(height: RbSpace.sm),
              Text(context.tr('startup_problem_body'), textAlign: TextAlign.center, style: t.bodyMedium),
              const SizedBox(height: RbSpace.lg),
              FilledButton.icon(
                key: const Key('startup_retry'),
                onPressed: _busy ? null : _retry,
                icon: _busy
                    ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2.2, color: Colors.white))
                    : const Icon(Icons.refresh_rounded),
                label: Text(context.tr('retry')),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

/// RideBooking logo: a rounded tile with a winding route from a start ring to a destination pin.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 48});
  final double size;
  @override
  Widget build(BuildContext context) {
    final accent = context.watch<AppState>().accent.color;
    return Semantics(
      label: 'RideBooking',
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
