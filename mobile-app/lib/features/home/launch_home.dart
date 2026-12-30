import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../app.dart' show BrandMark;
import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../core/launch_config.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../auth/login_screen.dart';
import '../auth/register_screen.dart';
import 'home_banners.dart' show adImageUrl;

/// Home while Super Admin keeps "Customer booking" off (Admin > Launch offer): only Driver sign-up and Bus operator
/// sign-up, with the launch offer and its spots left. Signed-out people see it instead of the sign-in screen.
class LaunchHome extends StatelessWidget {
  const LaunchHome({super.key});

  Future<void> _driver(BuildContext context) async {
    final s = context.read<AppState>();
    if (!s.loggedIn) {
      final ok = await Navigator.of(context).push<bool>(MaterialPageRoute(builder: (_) => const RegisterScreen()));
      if (ok != true) return;
    }
    // Driver mode opens the licence and vehicle papers steps, or the dashboard of an approved driver.
    await s.setDriverMode(true);
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final t = Theme.of(context).textTheme;
    final lang = s.locale.languageCode;
    final launch = s.config.launch;
    final portal = s.config.operatorPortalUrl;
    return Scaffold(
      body: SafeArea(
        child: RefreshIndicator(
          onRefresh: s.loadConfig,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            Row(children: [
              const BrandMark(size: 40),
              const SizedBox(width: 12),
              Expanded(child: Text('RideBooking', style: t.titleLarge)),
              if (!s.loggedIn)
                TextButton(
                  key: const Key('launch_signin'),
                  onPressed: () => Navigator.of(context)
                      .push<bool>(MaterialPageRoute(builder: (_) => const LoginScreen(returnOnSuccess: true))),
                  child: Text(context.tr('sign_in')),
                ),
            ]),
            const SizedBox(height: RbSpace.md),
            Text(LaunchConfig.pick(launch.title, lang), style: t.headlineSmall),
            const SizedBox(height: 6),
            Text(LaunchConfig.pick(launch.text, lang), style: t.bodyMedium),
            const SizedBox(height: RbSpace.lg),
            _SignUpCard(
              icon: Icons.local_taxi_rounded,
              title: context.tr('launch_driver_signup'),
              card: launch.driver,
              child: FilledButton(
                key: const Key('launch_driver'),
                onPressed: () => _driver(context),
                child: Text(context.tr(s.user?.isDriver == true ? 'launch_open_driver' : 'launch_driver_signup')),
              ),
            ),
            const SizedBox(height: RbSpace.md),
            _SignUpCard(
              icon: Icons.directions_bus_filled_rounded,
              title: context.tr('launch_bus_signup'),
              card: launch.bus,
              child: portal == null
                  ? Text(context.tr('launch_bus_contact'))
                  : FilledButton(
                      key: const Key('launch_bus'),
                      onPressed: () => launchUrl(operatorSignUp(portal), mode: LaunchMode.externalApplication),
                      child: Text(context.tr('launch_bus_signup')),
                    ),
            ),
          ]),
        ),
      ),
    );
  }

  /// The operator portal with its sign-up form open.
  static Uri operatorSignUp(String portal) => Uri.parse('${portal.replaceAll(RegExp(r'/+$'), '')}/?signup=1');
}

/// A free first ride: Admin's text for the customer or the driver, in the app language. Nothing on other rides.
class FirstRideNote extends StatelessWidget {
  const FirstRideNote({super.key, required this.text});
  final Object? text;

  @override
  Widget build(BuildContext context) {
    if (text is! Map) return const SizedBox.shrink();
    final cs = Theme.of(context).colorScheme;
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.symmetric(vertical: 8),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(color: cs.primary.withValues(alpha: 0.10), borderRadius: BorderRadius.circular(12)),
      child: Text(LaunchConfig.pick(LaunchConfig.texts(text), Localizations.localeOf(context).languageCode),
          style: const TextStyle(fontWeight: FontWeight.w700)),
    );
  }
}

class _SignUpCard extends StatelessWidget {
  const _SignUpCard({required this.icon, required this.title, required this.card, required this.child});
  final IconData icon;
  final String title;
  final LaunchCard card;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final t = Theme.of(context).textTheme;
    final cs = Theme.of(context).colorScheme;
    return InfoCard(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        if (card.image != null) ...[
          ClipRRect(
            borderRadius: BorderRadius.circular(14),
            child: AspectRatio(
              aspectRatio: 2,
              child: Image.network(adImageUrl(card.image!, s.api.baseUrl()), fit: BoxFit.cover, errorBuilder: (_, _, _) => const SizedBox.shrink()),
            ),
          ),
          const SizedBox(height: 12),
        ],
        Row(children: [
          Icon(icon, color: cs.primary, size: 30),
          const SizedBox(width: 12),
          Expanded(child: Text(title, style: t.titleLarge)),
        ]),
        LaunchOfferBox(card: card),
        if (card.price.isNotEmpty) ...[
          const SizedBox(height: 12),
          Text(LaunchConfig.pick(card.price, s.locale.languageCode), style: const TextStyle(fontWeight: FontWeight.w700)),
        ],
        const SizedBox(height: 12),
        Text(LaunchConfig.pick(card.text, s.locale.languageCode)),
        if (card.counts.isNotEmpty) ...[
          const SizedBox(height: 8),
          Row(children: [
            Icon(Icons.groups_rounded, size: 18, color: cs.onSurfaceVariant),
            const SizedBox(width: 6),
            Expanded(child: Text(LaunchConfig.pick(card.counts, s.locale.languageCode), style: t.bodySmall)),
          ]),
        ],
        const SizedBox(height: RbSpace.md),
        child,
      ]),
    );
  }
}

/// "First 999 drivers free: Bike 7 months, ..." with the spots left. Nothing when the offer is off or full.
class LaunchOfferBox extends StatelessWidget {
  const LaunchOfferBox({super.key, required this.card});
  final LaunchCard card;

  @override
  Widget build(BuildContext context) {
    if (!card.open) return const SizedBox.shrink();
    final lang = context.watch<AppState>().locale.languageCode;
    final cs = Theme.of(context).colorScheme;
    return Container(
      margin: const EdgeInsets.only(top: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(color: cs.primary.withValues(alpha: 0.10), borderRadius: BorderRadius.circular(14)),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Text(LaunchConfig.pick(card.offer, lang), style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
        const SizedBox(height: 8),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
          decoration: BoxDecoration(color: cs.primary, borderRadius: BorderRadius.circular(99)),
          child: Text(LaunchConfig.pick(card.spotsLeft, lang), style: TextStyle(color: cs.onPrimary, fontWeight: FontWeight.w700, fontSize: 13)),
        ),
      ]),
    );
  }
}
