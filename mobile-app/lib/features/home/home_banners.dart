import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../core/services_availability.dart';
import '../bus/bus_search_screen.dart';
import '../friendly/friendly_home_screen.dart';
import '../local/local_ride_screen.dart';

/// Banner ads from Admin > Banner Ads (GET /api/public/banners): pictures that slide by themselves on the customer
/// home. A banner of a service that is off here is hidden. Tapping opens the link (a website in the browser, or the
/// matching screen for /bus, /ride, /carpool) and is counted for the advertiser.
class HomeBanners extends StatefulWidget {
  const HomeBanners({super.key});
  @override
  State<HomeBanners> createState() => _HomeBannersState();
}

/// Banners whose service is shown here.
List<Map<String, dynamic>> visibleBanners(List<Map<String, dynamic>> list, ServiceAvailability s) => list.where((b) {
      switch (b['service']) {
        case 'BUS':
          return s.bus;
        case 'LOCAL_RIDE':
          return s.localRide;
        case 'FRIENDLY_RIDE':
          return s.friendlyRide;
        default:
          return true;
      }
    }).take(10).toList();

/// What a banner link opens: 'web' (https link), 'bus' / 'ride' / 'carpool' (app screens), or null (nothing).
String? bannerAction(String? link) {
  final l = (link ?? '').trim();
  if (RegExp(r'^https?://\S+$', caseSensitive: false).hasMatch(l)) return 'web';
  if (l.startsWith('/bus')) return 'bus';
  if (l.startsWith('/ride') || l.startsWith('/local')) return 'ride';
  if (l.startsWith('/carpool') || l.startsWith('/friendly')) return 'carpool';
  return null;
}

class _HomeBannersState extends State<HomeBanners> {
  static const slideEvery = Duration(seconds: 5);
  final _pages = PageController();
  late final Future<List<Map<String, dynamic>>> _load;
  Timer? _timer;
  int _page = 0;
  int _count = 0;

  @override
  void initState() {
    super.initState();
    final s = context.read<AppState>();
    _load = () async {
      try {
        final q = <String, String>{};
        if (s.lat != null && s.lng != null) {
          q['lat'] = '${s.lat}';
          q['lng'] = '${s.lng}';
        }
        return ((await s.api.get('/api/public/banners', auth: false, query: q)) as List).cast<Map<String, dynamic>>();
      } catch (_) {
        return <Map<String, dynamic>>[];
      }
    }();
    _timer = Timer.periodic(slideEvery, (_) => _next());
  }

  void _next() {
    if (!mounted || !_pages.hasClients || _count < 2) return;
    _pages.animateToPage((_page + 1) % _count, duration: const Duration(milliseconds: 450), curve: Curves.easeInOut);
  }

  @override
  void dispose() {
    _timer?.cancel();
    _pages.dispose();
    super.dispose();
  }

  Future<void> _tap(Map<String, dynamic> b) async {
    final api = context.read<AppState>().api;
    final action = bannerAction(b['linkUrl'] as String?);
    if (action == null) return;
    unawaited(api.post('/api/public/banners/${b['id']}/click', null, null, false).then((_) {}, onError: (_) {}));
    Widget? screen;
    switch (action) {
      case 'web':
        await launchUrl(Uri.parse('${b['linkUrl']}'.trim()), mode: LaunchMode.externalApplication);
        return;
      case 'bus':
        screen = const BusSearchScreen();
      case 'ride':
        screen = const LocalRideScreen();
      case 'carpool':
        screen = const FriendlyHomeScreen();
    }
    if (screen != null && mounted) await Navigator.push(context, MaterialPageRoute(builder: (_) => screen!));
  }

  @override
  Widget build(BuildContext context) {
    final services = context.watch<AppState>().services;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: _load,
      builder: (context, snap) {
        final list = visibleBanners(snap.data ?? const [], services);
        _count = list.length;
        if (list.isEmpty) return const SizedBox.shrink();
        if (_page >= list.length) _page = 0;
        final cs = Theme.of(context).colorScheme;
        return Padding(
          padding: const EdgeInsets.only(top: 16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            AspectRatio(
              aspectRatio: 12 / 5,
              child: PageView.builder(
                key: const Key('home_banners'),
                controller: _pages,
                itemCount: list.length,
                onPageChanged: (i) => setState(() => _page = i),
                itemBuilder: (context, i) {
                  final b = list[i];
                  return Semantics(
                    button: bannerAction(b['linkUrl'] as String?) != null,
                    label: '${b['title']}',
                    child: GestureDetector(
                      onTap: () => _tap(b),
                      child: ClipRRect(
                        borderRadius: BorderRadius.circular(18),
                        child: Stack(fit: StackFit.expand, children: [
                          Image.network(
                            '${b['imageUrl']}',
                            fit: BoxFit.cover,
                            errorBuilder: (_, _, _) => Container(
                              color: cs.primaryContainer,
                              alignment: Alignment.center,
                              padding: const EdgeInsets.all(12),
                              child: Text('${b['title']}', textAlign: TextAlign.center, style: TextStyle(color: cs.onPrimaryContainer, fontWeight: FontWeight.w700)),
                            ),
                          ),
                          Positioned(
                            top: 8,
                            right: 8,
                            child: Container(
                              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                              decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(6)),
                              child: Text(context.tr('banner_ad'), style: const TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.w700)),
                            ),
                          ),
                        ]),
                      ),
                    ),
                  );
                },
              ),
            ),
            if (list.length > 1)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  for (var i = 0; i < list.length; i++)
                    AnimatedContainer(
                      duration: const Duration(milliseconds: 200),
                      margin: const EdgeInsets.symmetric(horizontal: 3),
                      width: i == _page ? 18 : 7,
                      height: 7,
                      decoration: BoxDecoration(color: i == _page ? cs.primary : cs.outlineVariant, borderRadius: BorderRadius.circular(4)),
                    ),
                ]),
              ),
          ]),
        );
      },
    );
  }
}
