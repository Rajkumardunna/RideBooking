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
import 'ad_sound.dart';
import 'ad_video.dart';

/// Banner ads from Admin > Banner Ads (GET /api/public/banners), also the paid ads from "Promote my business".
/// The first one (Order 1) is the big top banner that slides by itself; all of them show as cards in
/// "Offers near you". A banner of a service that is off here is hidden. Tapping opens the link (a website or
/// WhatsApp in the browser/app, a phone call, or the matching screen for /bus, /ride, /carpool) and is counted
/// for the advertiser.
Future<List<Map<String, dynamic>>> loadHomeAds(AppState s) async {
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

/// What a banner link opens: 'web' (https link, WhatsApp too), 'tel' (phone call), 'bus' / 'ride' / 'carpool'
/// (app screens), or null (nothing).
String? bannerAction(String? link) {
  final l = (link ?? '').trim();
  if (RegExp(r'^https?://\S+$', caseSensitive: false).hasMatch(l)) return 'web';
  if (RegExp(r'^tel:\+?\d{6,15}$', caseSensitive: false).hasMatch(l)) return 'tel';
  if (l.startsWith('/bus')) return 'bus';
  if (l.startsWith('/ride') || l.startsWith('/local')) return 'ride';
  if (l.startsWith('/carpool') || l.startsWith('/friendly')) return 'carpool';
  return null;
}

/// A photo uploaded to the RideBooking server is saved as a path (/api/public/ad-images/...): put the server in front.
String adImageUrl(String url, String server) {
  if (url.startsWith('/')) {
    final base = server.endsWith('/') ? server.substring(0, server.length - 1) : server;
    return '$base$url';
  }
  return url;
}

/// Opens an ad and counts the tap.
Future<void> openAd(BuildContext context, Map<String, dynamic> b) async {
  final api = context.read<AppState>().api;
  final action = bannerAction(b['linkUrl'] as String?);
  if (action == null) return;
  unawaited(api.post('/api/public/banners/${b['id']}/click', null, null, false).then((_) {}, onError: (_) {}));
  Widget? screen;
  switch (action) {
    case 'web':
    case 'tel':
      await launchUrl(Uri.parse('${b['linkUrl']}'.trim()), mode: LaunchMode.externalApplication);
      return;
    case 'bus':
      screen = const BusSearchScreen();
    case 'ride':
      screen = const LocalRideScreen();
    case 'carpool':
      screen = const FriendlyHomeScreen();
  }
  if (screen != null && context.mounted) await Navigator.push(context, MaterialPageRoute(builder: (_) => screen!));
}

class _AdLabel extends StatelessWidget {
  const _AdLabel();
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
        decoration: BoxDecoration(color: Colors.black54, borderRadius: BorderRadius.circular(6)),
        child: Text(context.tr('banner_ad'), style: const TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.w700)),
      );
}

class _AdImage extends StatelessWidget {
  const _AdImage(this.b, {this.showTitleOnError = true});
  final Map<String, dynamic> b;
  final bool showTitleOnError;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final server = context.read<AppState>().api.baseUrl();
    return Image.network(
      adImageUrl('${b['imageUrl']}', server),
      fit: BoxFit.cover,
      errorBuilder: (_, _, _) => Container(
        color: cs.primaryContainer,
        alignment: Alignment.center,
        padding: const EdgeInsets.all(12),
        child: showTitleOnError
            ? Text('${b['title']}', textAlign: TextAlign.center, style: TextStyle(color: cs.onPrimaryContainer, fontWeight: FontWeight.w700))
            : Icon(Icons.storefront_rounded, color: cs.onPrimaryContainer),
      ),
    );
  }
}

/// The big top banner: picture with the title, one line and a button word; slides to the next ad every 5 s.
class HomeBanners extends StatefulWidget {
  const HomeBanners({super.key, this.ads});

  /// Shared list (the home loads it once for the banner and the Offers row); null = load here.
  final Future<List<Map<String, dynamic>>>? ads;
  @override
  State<HomeBanners> createState() => _HomeBannersState();
}

class _HomeBannersState extends State<HomeBanners> {
  static const slideEvery = Duration(seconds: 5);
  final _pages = PageController();
  late final Future<List<Map<String, dynamic>>> _load;
  Timer? _timer;
  int _page = 0;
  int _count = 0;
  List<Map<String, dynamic>> _list = const [];
  int _ticks = 0;

  /// A banner with a video stays 3 slide times (15 s) so the short video can be seen.
  static const videoTicks = 3;

  @override
  void initState() {
    super.initState();
    _load = widget.ads ?? loadHomeAds(context.read<AppState>());
    _timer = Timer.periodic(slideEvery, (_) => _next());
  }

  void _next() {
    if (!mounted || !_pages.hasClients || _count < 2) return;
    _ticks++;
    if (_page < _list.length && adVideoOf(_list[_page]) != null && _ticks < videoTicks) return;
    _ticks = 0;
    _pages.animateToPage((_page + 1) % _count, duration: const Duration(milliseconds: 450), curve: Curves.easeInOut);
  }

  @override
  void dispose() {
    _timer?.cancel();
    _pages.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final services = context.watch<AppState>().services;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: _load,
      builder: (context, snap) {
        final list = visibleBanners(snap.data ?? const [], services);
        _count = list.length;
        _list = list;
        if (list.isEmpty) return const SizedBox.shrink();
        if (_page >= list.length) _page = 0;
        final cs = Theme.of(context).colorScheme;
        return Padding(
          padding: const EdgeInsets.only(top: 4, bottom: 12),
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            AspectRatio(
              aspectRatio: 2 / 1,
              child: PageView.builder(
                key: const Key('home_banners'),
                controller: _pages,
                itemCount: list.length,
                onPageChanged: (i) => setState(() {
                  _page = i;
                  _ticks = 0;
                }),
                itemBuilder: (context, i) {
                  final b = list[i];
                  final hasLink = bannerAction(b['linkUrl'] as String?) != null;
                  final sub = '${b['subtitle'] ?? ''}'.trim();
                  return Semantics(
                    button: hasLink,
                    label: '${b['title']}',
                    child: GestureDetector(
                      onTap: () => openAd(context, b),
                      child: ClipRRect(
                        borderRadius: BorderRadius.circular(18),
                        child: Stack(fit: StackFit.expand, children: [
                          _AdImage(b),
                          // Video plays only on the banner that is showing
                          AdVideoLayer(ad: b, server: context.read<AppState>().api.baseUrl(), active: i == _page, place: 'banner'),
                          const DecoratedBox(
                            decoration: BoxDecoration(
                              gradient: LinearGradient(colors: [Color(0xB3000000), Color(0x40000000), Color(0x00000000)], stops: [0, .55, .85]),
                            ),
                          ),
                          Positioned(
                            left: 16,
                            right: 90,
                            bottom: 16,
                            child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                              Text('${b['title']}', maxLines: 2, overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(color: Colors.white, fontSize: 19, fontWeight: FontWeight.w800, height: 1.15)),
                              if (sub.isNotEmpty)
                                Padding(
                                  padding: const EdgeInsets.only(top: 4),
                                  child: Text(sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white, fontSize: 13)),
                                ),
                              if (hasLink)
                                Container(
                                  margin: const EdgeInsets.only(top: 8),
                                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                                  decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(10)),
                                  child: Text('${b['buttonLabel'] ?? ''}'.trim().isEmpty ? context.tr('ad_view') : '${b['buttonLabel']}',
                                      style: TextStyle(color: cs.primary, fontWeight: FontWeight.w700, fontSize: 13)),
                                ),
                            ]),
                          ),
                          const Positioned(top: 8, left: 8, child: _AdLabel()),
                          if (adVideoOf(b) != null) Positioned(bottom: 4, right: 4, child: AdSoundButton(spot: AdVideoLayer.spotOf(b, 'banner'))),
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

/// "Offers near you": every live ad as a card (photo, Ad tag, title, one line, button) in a row you swipe.
/// A card's video plays only while at least half of the card is in view.
class HomeOffers extends StatefulWidget {
  const HomeOffers({super.key, required this.ads});
  final Future<List<Map<String, dynamic>>> ads;

  static const cardWidth = 220.0;
  static const gap = 12.0;

  /// Cards (by index) at least half in view, for a row scrolled to [offset] and [width] wide.
  static bool cardInView(int i, double offset, double width) {
    final left = i * (cardWidth + gap);
    return left + cardWidth / 2 > offset && left + cardWidth / 2 < offset + width;
  }

  @override
  State<HomeOffers> createState() => _HomeOffersState();
}

class _HomeOffersState extends State<HomeOffers> {
  final _scroll = ScrollController();
  double _offset = 0;

  @override
  void initState() {
    super.initState();
    _scroll.addListener(() {
      // Only rebuild when a card comes into or goes out of view (about every 116 px)
      final step = (HomeOffers.cardWidth + HomeOffers.gap) / 2;
      if ((_scroll.offset / step).floor() != (_offset / step).floor()) setState(() => _offset = _scroll.offset);
    });
  }

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final ads = widget.ads;
    final services = context.watch<AppState>().services;
    final t = Theme.of(context).textTheme;
    final cs = Theme.of(context).colorScheme;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: ads,
      builder: (context, snap) {
        final list = visibleBanners(snap.data ?? const [], services);
        if (list.isEmpty) return const SizedBox.shrink();
        return Padding(
          padding: const EdgeInsets.only(top: 20),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(context.tr('offers_near_you'), style: t.titleMedium),
            Text(context.tr('offers_near_you_sub'), style: t.bodySmall),
            const SizedBox(height: 10),
            SizedBox(
              height: 214,
              child: LayoutBuilder(builder: (context, box) => ListView.separated(
                key: const Key('home_offers'),
                controller: _scroll,
                scrollDirection: Axis.horizontal,
                itemCount: list.length,
                separatorBuilder: (_, _) => const SizedBox(width: HomeOffers.gap),
                itemBuilder: (context, i) {
                  final b = list[i];
                  final hasLink = bannerAction(b['linkUrl'] as String?) != null;
                  final sub = '${b['subtitle'] ?? ''}'.trim();
                  return SizedBox(
                    width: HomeOffers.cardWidth,
                    child: Card(
                      margin: EdgeInsets.zero,
                      clipBehavior: Clip.antiAlias,
                      child: InkWell(
                        onTap: () => openAd(context, b),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          SizedBox(
                            height: 110,
                            child: Stack(fit: StackFit.expand, children: [
                              _AdImage(b, showTitleOnError: false),
                              AdVideoLayer(ad: b, server: context.read<AppState>().api.baseUrl(), active: HomeOffers.cardInView(i, _offset, box.maxWidth), place: 'offers'),
                              const Positioned(top: 8, left: 8, child: _AdLabel()),
                              if (adVideoOf(b) != null) Positioned(top: 2, right: 2, child: AdSoundButton(spot: AdVideoLayer.spotOf(b, 'offers'))),
                            ]),
                          ),
                          Padding(
                            padding: const EdgeInsets.fromLTRB(12, 10, 12, 0),
                            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                              Text('${b['title']}', maxLines: 1, overflow: TextOverflow.ellipsis, style: t.titleSmall?.copyWith(fontWeight: FontWeight.w700)),
                              Text(sub.isEmpty ? ' ' : sub, maxLines: 1, overflow: TextOverflow.ellipsis, style: t.bodySmall),
                              const SizedBox(height: 8),
                              Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                                if (hasLink)
                                  Flexible(
                                    child: Container(
                                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                                      decoration: BoxDecoration(color: cs.primary, borderRadius: BorderRadius.circular(8)),
                                      child: Text('${b['buttonLabel'] ?? ''}'.trim().isEmpty ? context.tr('ad_view') : '${b['buttonLabel']}',
                                          maxLines: 1, overflow: TextOverflow.ellipsis,
                                          style: TextStyle(color: cs.onPrimary, fontSize: 12, fontWeight: FontWeight.w700)),
                                    ),
                                  ),
                                const SizedBox(width: 6),
                                Text(context.tr('ad_sponsored'), style: t.labelSmall?.copyWith(color: cs.outline)),
                              ]),
                            ]),
                          ),
                        ]),
                      ),
                    ),
                  );
                },
              )),
            ),
          ]),
        );
      },
    );
  }
}

/// "Promote your business" card: opens the customer website page where businesses buy an ad plan.
/// Hidden when the server did not send the website address.
class PromoteBusinessCard extends StatelessWidget {
  const PromoteBusinessCard({super.key});

  static String? promoteUrl(String? site) {
    if (site == null || !RegExp(r'^https?://\S+$').hasMatch(site)) return null;
    return '${site.endsWith('/') ? site.substring(0, site.length - 1) : site}/promote';
  }

  @override
  Widget build(BuildContext context) {
    final url = promoteUrl(context.watch<AppState>().config.customerWebsiteUrl);
    if (url == null) return const SizedBox.shrink();
    final t = Theme.of(context).textTheme;
    return Padding(
      padding: const EdgeInsets.only(top: 16),
      child: Card(
        key: const Key('promote_business'),
        margin: EdgeInsets.zero,
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Row(children: [
            const Text('📣', style: TextStyle(fontSize: 26)),
            const SizedBox(width: 10),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(context.tr('promote_title'), style: t.titleSmall?.copyWith(fontWeight: FontWeight.w700)),
                Text(context.tr('promote_text'), style: t.bodySmall),
              ]),
            ),
            const SizedBox(width: 8),
            FilledButton(
              onPressed: () => launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication),
              child: Text(context.tr('promote_start')),
            ),
          ]),
        ),
      ),
    );
  }
}
