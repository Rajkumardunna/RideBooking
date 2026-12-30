import 'dart:async';

import 'package:flutter/services.dart' show Clipboard, ClipboardData;
import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/api_client.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/auth_gate.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../bus/bus_search_screen.dart';
import '../bus/my_bookings_screen.dart';
import '../driver/driver_home_screen.dart';
import '../friendly/friendly_home_screen.dart';
import '../local/local_ride_screen.dart';
import '../notifications/notifications_screen.dart';
import '../profile/profile_screen.dart';
import '../settings/app_update_ui.dart';
import 'birthday_card.dart';
import 'bus_first_home.dart';
import 'home_banners.dart';
import 'launch_home.dart';
import '../support/sos_screen.dart';
import '../support/support_home_screen.dart';

/// Main screen. Customer (and guest): Home, My Trips, Alerts, Profile. Driver: Drive, Alerts, Profile.
/// Guests see Home and Profile fully; My Trips and Alerts explain why an account is needed.
class HomeShell extends StatefulWidget {
  const HomeShell({super.key});
  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  int _tab = 0;
  bool? _driver;
  bool? _booking;

  void _goTo(int i) => setState(() => _tab = i);

  @override
  void initState() {
    super.initState();
    // Tell the user about a newer app version once the home screen is showing.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) maybeShowUpdateNotice(context);
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final driver = s.driverMode;
    // Driver and customer have different tabs: a switch starts at the first one (Drive or Home).
    // The same when Super Admin turns customer booking on or off (then there is no My Trips tab).
    final booking = s.config.customerBooking;
    if ((_driver != null && _driver != driver) || (_booking != null && _booking != booking)) _tab = 0;
    _driver = driver;
    _booking = booking;
    final guest = !s.loggedIn;
    final pages = driver
        ? const [DriverHomeScreen(), NotificationsScreen(), ProfileScreen()]
        : !booking
        ? const [LaunchHome(), NotificationsScreen(), ProfileScreen()]
        : [
            CustomerHome(onOpenTab: _goTo),
            guest
                ? const GuestPromptView(icon: Icons.confirmation_number_outlined, titleKey: 'guest_trips_title', bodyKey: 'guest_trips_body')
                : const MyTripsScreen(),
            guest
                ? const GuestPromptView(icon: Icons.notifications_none_rounded, titleKey: 'guest_alerts_title', bodyKey: 'guest_alerts_body')
                : const NotificationsScreen(),
            const ProfileScreen(),
          ];
    if (_tab >= pages.length) _tab = 0;
    return Scaffold(
      body: IndexedStack(index: _tab, children: pages),
      floatingActionButton: _tab == 0 && s.loggedIn && driver ? const SosButton() : null,
      bottomNavigationBar: NavigationBar(
        selectedIndex: _tab,
        onDestinationSelected: _goTo,
        labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
        destinations: [
          NavigationDestination(
              icon: Icon(driver ? Icons.speed_outlined : Icons.home_outlined),
              selectedIcon: Icon(driver ? Icons.speed : Icons.home_rounded),
              label: context.tr(driver ? 'nav_drive' : 'nav_home')),
          if (!driver && booking)
            NavigationDestination(
                icon: const Icon(Icons.confirmation_number_outlined),
                selectedIcon: const Icon(Icons.confirmation_number),
                label: context.tr('nav_trips')),
          NavigationDestination(
              icon: _AlertsIcon(selected: false, enabled: s.loggedIn),
              selectedIcon: _AlertsIcon(selected: true, enabled: s.loggedIn),
              label: context.tr('nav_alerts')),
          NavigationDestination(
              icon: const Icon(Icons.person_outline_rounded),
              selectedIcon: const Icon(Icons.person_rounded),
              label: context.tr('nav_profile')),
        ],
      ),
    );
  }
}

/// Bell with the unread count (signed-in users only).
class _AlertsIcon extends StatefulWidget {
  const _AlertsIcon({required this.selected, required this.enabled});
  final bool selected;
  final bool enabled;
  @override
  State<_AlertsIcon> createState() => _AlertsIconState();
}

class _AlertsIconState extends State<_AlertsIcon> {
  int _count = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant _AlertsIcon old) {
    super.didUpdateWidget(old);
    if (old.enabled != widget.enabled) _load();
  }

  Future<void> _load() async {
    if (!widget.enabled) {
      if (mounted) setState(() => _count = 0);
      return;
    }
    try {
      final r = await context.read<AppState>().api.get('/api/notifications/unread-count') as Map<String, dynamic>;
      if (mounted) setState(() => _count = toInt(r['count']));
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    final icon = Icon(widget.selected ? Icons.notifications_rounded : Icons.notifications_none_rounded);
    if (_count <= 0) return icon;
    return Badge(label: Text(_count > 99 ? '99+' : '$_count'), child: icon);
  }
}

/// Customer home: greeting, map with "Where are you going?", services, live/upcoming trip, routes, offers, safety.
class CustomerHome extends StatefulWidget {
  const CustomerHome({super.key, this.onOpenTab});
  final ValueChanged<int>? onOpenTab;
  @override
  State<CustomerHome> createState() => _CustomerHomeState();
}

class _CustomerHomeState extends State<CustomerHome> with WidgetsBindingObserver {
  static const _fallback = LatLng(17.385, 78.4867); // Hyderabad
  LatLng? _here;
  bool _located = false;
  bool _locating = false;
  LocationProblem? _problem;
  int _refresh = 0;
  // Ads are loaded once per refresh for both the top banner and the Offers row (each load counts views).
  Future<List<Map<String, dynamic>>>? _ads;
  int _adsFor = -1;

  Future<List<Map<String, dynamic>>> _homeAds(AppState s) {
    if (_ads == null || _adsFor != _refresh) {
      _adsFor = _refresh;
      _ads = loadHomeAds(s);
    }
    return _ads!;
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _locate();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// Back from the phone's Location or app settings: try again if there is still no location.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && _located && _here == null) _locate(quiet: true);
  }

  Future<void> _locate({bool quiet = false}) async {
    if (_locating) return;
    _locating = true;
    final p = await currentPosition(quiet: quiet);
    _locating = false;
    if (!mounted) return;
    context.read<AppState>().setServiceLocation(p?.latitude, p?.longitude);
    setState(() {
      _here = p == null ? null : LatLng(p.latitude, p.longitude);
      _problem = lastLocationProblem;
      _located = true;
    });
  }

  /// Tap on "Location is off" and similar: open the fix (Location switch or app permissions), then try again.
  Future<void> _fixLocation() async {
    if (_problem == LocationProblem.serviceOff || _problem == LocationProblem.deniedForever) {
      await openLocationFix(_problem); // tried again when the person comes back (didChangeAppLifecycleState)
      return;
    }
    setState(() => _located = false);
    await _locate();
  }

  void _open(Widget screen) => Navigator.push(context, MaterialPageRoute(builder: (_) => screen));

  String _greetingKey() {
    final h = DateTime.now().hour;
    return h < 12 ? 'good_morning' : (h < 17 ? 'good_afternoon' : 'good_evening');
  }

  /// Bus-first order, as in the approved mockup: bus search card, recent searches, rides in your city, top
  /// banner ad, bus offers, offers near you, promote my business. Live and upcoming trips (signed in) sit under
  /// the bus card when there are any; the guest banner and popular routes come after the ads.
  List<Widget> _busFirst(AppState s) => [
        const HomeBusCard(),
        if (s.loggedIn) BirthdayCard(key: ValueKey('bd$_refresh')),
        if (s.loggedIn) _UpcomingTrips(key: ValueKey('up$_refresh'), onSeeAll: () => widget.onOpenTab?.call(1)),
        if (s.loggedIn) HomeRecentSearches(key: ValueKey('rs$_refresh')),
        const HomeRidesCard(),
        const SizedBox(height: RbSpace.lg),
        HomeBanners(key: ValueKey('bn$_refresh'), ads: _homeAds(s)),
        OffersCarousel(key: ValueKey('of$_refresh'), titleKey: 'home_bus_offers'),
        HomeOffers(key: ValueKey('ao$_refresh'), ads: _homeAds(s)),
        const PromoteBusinessCard(),
        if (!s.loggedIn) ...[
          const SizedBox(height: RbSpace.lg),
          _GuestBanner(onSignIn: () => requireLogin(context)),
        ],
        _PopularRoutes(key: ValueKey('pr$_refresh')),
      ];

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final t = Theme.of(context).textTheme;
    final first = s.user?.fullName.split(' ').first;
    final sv = s.services;
    final tiles = <Widget>[
      if (sv.localRide)
        _ServiceTile(
          key: const Key('service_local'),
          color: RbService.local,
          icon: Icons.two_wheeler_rounded,
          title: 'LocalRide',
          subtitle: localKinds(context, sv.localVehicles),
          onTap: () => _open(const LocalRideScreen()),
        ),
      if (sv.bus)
        _ServiceTile(
          key: const Key('service_bus'),
          color: RbService.bus,
          icon: Icons.directions_bus_filled_rounded,
          title: 'BookTheBus',
          subtitle: context.tr('bus_short'),
          onTap: () => _open(const BusSearchScreen()),
        ),
      if (sv.friendlyRide)
        _ServiceTile(
          key: const Key('service_friendly'),
          color: RbService.friendly,
          icon: Icons.groups_2_rounded,
          title: 'FriendlyRide',
          subtitle: context.tr('friendly_short'),
          onTap: () => _open(const FriendlyHomeScreen()),
        ),
    ];
    return SafeArea(
      bottom: false,
      child: RefreshIndicator(
        onRefresh: () async {
          setState(() => _refresh++);
          await Future.wait([s.loadConfig(), s.loadServiceCities(), _locate()]);
        },
        child: ListView(padding: const EdgeInsets.fromLTRB(RbSpace.md, RbSpace.sm, RbSpace.md, 96), children: [
          // ---------------- header
          Row(children: [
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(context.tr(_greetingKey()), style: t.bodyMedium),
                Text(first == null || first.isEmpty ? context.tr('hello_guest') : context.tr('hello_name', {'name': first}),
                    style: t.titleLarge, maxLines: 1, overflow: TextOverflow.ellipsis),
                if (sv.bus)
                  HomeCityLine(problem: _located && _here == null ? _problem : null, onFixLocation: _fixLocation),
              ]),
            ),
            IconButton.filledTonal(
              tooltip: context.tr('nav_alerts'),
              icon: const Icon(Icons.notifications_none_rounded),
              onPressed: () async {
                if (await requireLogin(context, reasonKey: 'signin_reason_alerts')) widget.onOpenTab?.call(2);
              },
            ),
            const SizedBox(width: 6),
            Semantics(
              button: true,
              label: context.tr('nav_profile'),
              child: InkWell(
                customBorder: const CircleBorder(),
                onTap: () => widget.onOpenTab?.call(3),
                child: CircleAvatar(
                  radius: 21,
                  backgroundColor: s.accent.color,
                  child: first == null || first.isEmpty
                      ? const Icon(Icons.person_outline_rounded, color: Colors.white)
                      : Text(first[0].toUpperCase(), style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800)),
                ),
              ),
            ),
          ]),
          const SizedBox(height: RbSpace.md),

          // ---------------- bus-first home (Dec 2026): bus card, recent searches, rides in your city, ads, offers
          if (sv.bus) ..._busFirst(s),

          // ---------------- map-first home, kept for places where BookTheBus is off (Admin > Cities)
          if (!sv.bus) ...[
          // ---------------- top banner ad (first ad, Order 1; slides to the next ones)
          HomeBanners(key: ValueKey('bn$_refresh'), ads: _homeAds(s)),

          // ---------------- map + where to (LocalRide; hidden when LocalRide is off for the user's city)
          if (sv.localRide) ...[
            _MapHero(
              here: _here,
              located: _located,
              fallback: _fallback,
              onWhereTo: () => _open(const LocalRideScreen()),
              problem: _problem,
              onRetryLocation: _fixLocation,
            ),
            const SizedBox(height: RbSpace.lg),
          ],

          // ---------------- services (only those turned on in Admin > Cities)
          Text(context.tr('home_services'), style: t.titleMedium),
          const SizedBox(height: RbSpace.sm),
          if (tiles.isEmpty)
            Text(context.tr('no_services_here'), style: t.bodyMedium)
          else
            IntrinsicHeight(
              child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                for (var i = 0; i < tiles.length; i++) ...[
                  if (i > 0) const SizedBox(width: 10),
                  Expanded(child: tiles[i]),
                ],
              ]),
            ),

          // ---------------- Offers near you (all live ads as cards)
          HomeOffers(key: ValueKey('ao$_refresh'), ads: _homeAds(s)),

          // ---------------- live and upcoming trips (signed in)
          if (s.loggedIn) _UpcomingTrips(key: ValueKey('up$_refresh'), onSeeAll: () => widget.onOpenTab?.call(1)),

          // ---------------- guest banner
          if (!s.loggedIn) ...[
            const SizedBox(height: RbSpace.lg),
            _GuestBanner(onSignIn: () => requireLogin(context)),
          ],

          // ---------------- recent searches (signed in)
          if (s.loggedIn) _RecentSearches(key: ValueKey('rs$_refresh')),

          // ---------------- popular routes
          _PopularRoutes(key: ValueKey('pr$_refresh')),

          // ---------------- offers
          OffersCarousel(key: ValueKey('of$_refresh')),

          // ---------------- businesses: buy an ad on the customer website
          const PromoteBusinessCard(),
          ],

          // ---------------- safety and support
          const SizedBox(height: RbSpace.lg),
          Text(context.tr('home_help'), style: t.titleMedium),
          const SizedBox(height: RbSpace.sm),
          Row(children: [
            Expanded(
              child: _HelpTile(
                icon: Icons.shield_outlined,
                color: RbColors.danger,
                title: context.tr('safety_title'),
                subtitle: context.tr('safety_short'),
                onTap: () async {
                  if (s.loggedIn) {
                    _open(const SosScreen());
                  } else {
                    _showGuestSafety(context);
                  }
                },
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: _HelpTile(
                icon: Icons.support_agent_rounded,
                color: s.accent.color,
                title: context.tr('support'),
                subtitle: context.tr('support_short'),
                onTap: () async {
                  if (await requireLogin(context, reasonKey: 'signin_reason_support') && context.mounted) {
                    _open(const SupportHomeScreen());
                  }
                },
              ),
            ),
          ]),
        ]),
      ),
    );
  }
}

void _showGuestSafety(BuildContext context) {
  showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(RbSpace.lg, 0, RbSpace.lg, RbSpace.lg),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            const Icon(Icons.emergency_outlined, color: RbColors.danger),
            const SizedBox(width: 10),
            Expanded(child: Text(ctx.tr('emergency_title'), style: Theme.of(ctx).textTheme.titleLarge)),
          ]),
          const SizedBox(height: RbSpace.md),
          Text(ctx.tr('emergency_guest_body')),
          const SizedBox(height: RbSpace.md),
          FilledButton.icon(
            onPressed: () {
              Navigator.pop(ctx);
              requireLogin(context, reasonKey: 'signin_reason_safety');
            },
            icon: const Icon(Icons.login_rounded),
            label: Text(ctx.tr('sign_in')),
          ),
        ]),
      ),
    ),
  );
}

class _MapHero extends StatelessWidget {
  const _MapHero({required this.here, required this.located, this.problem, required this.fallback, required this.onWhereTo, required this.onRetryLocation});
  final LatLng? here;
  final bool located;
  final LocationProblem? problem;
  final LatLng fallback;
  final VoidCallback onWhereTo;
  final VoidCallback onRetryLocation;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    final center = here ?? fallback;
    return Container(
      decoration: BoxDecoration(borderRadius: BorderRadius.circular(24), boxShadow: RbShadow.card(context)),
      clipBehavior: Clip.antiAlias,
      child: Column(children: [
        SizedBox(
          height: 170,
          child: Stack(children: [
            FlutterMap(
              key: ValueKey(center),
              options: MapOptions(
                initialCenter: center,
                initialZoom: 14,
                interactionOptions: const InteractionOptions(flags: InteractiveFlag.none),
              ),
              children: [
                osmTiles(),
                if (here != null)
                  MarkerLayer(markers: [
                    Marker(
                      point: here!,
                      width: 28,
                      height: 28,
                      child: Container(
                        decoration: BoxDecoration(
                          color: cs.primary,
                          shape: BoxShape.circle,
                          border: Border.all(color: Colors.white, width: 4),
                          boxShadow: [BoxShadow(color: cs.primary.withValues(alpha: 0.4), blurRadius: 12)],
                        ),
                      ),
                    ),
                  ]),
              ],
            ),
            Positioned(
              left: 12,
              top: 12,
              child: GestureDetector(
                key: const Key('location_chip'),
                onTap: located && here == null ? onRetryLocation : null,
                child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                decoration: BoxDecoration(
                  color: (dark ? RbColors.cardDark : Colors.white).withValues(alpha: 0.92),
                  borderRadius: BorderRadius.circular(99),
                ),
                child: Row(mainAxisSize: MainAxisSize.min, children: [
                  Icon(here != null ? Icons.my_location_rounded : Icons.location_searching_rounded, size: 16, color: cs.primary),
                  const SizedBox(width: 6),
                  Text(
                    context.tr(here != null ? 'pickup_current' : (located ? locationProblemKey(problem) : 'locating')),
                    style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 12.5),
                  ),
                  if (located && here == null) ...[
                    const SizedBox(width: 4),
                    Icon(Icons.refresh_rounded, size: 16, color: cs.primary),
                  ],
                ]),
                ),
              ),
            ),
          ]),
        ),
        Material(
          color: dark ? RbColors.cardDark : Colors.white,
          child: InkWell(
            key: const Key('where_to'),
            onTap: onWhereTo,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(RbSpace.md, 14, RbSpace.md, 14),
              child: Row(children: [
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(color: cs.primary.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(12)),
                  child: Icon(Icons.search_rounded, color: cs.primary),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(context.tr('where_to'), style: Theme.of(context).textTheme.titleMedium),
                    Text(context.tr('where_to_hint'), style: Theme.of(context).textTheme.bodySmall),
                  ]),
                ),
                Icon(Icons.arrow_forward_rounded, color: cs.primary),
              ]),
            ),
          ),
        ),
      ]),
    );
  }
}

class _ServiceTile extends StatelessWidget {
  const _ServiceTile({super.key, required this.color, required this.icon, required this.title, required this.subtitle, required this.onTap});
  final Color color;
  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    return Semantics(
      button: true,
      label: '$title. $subtitle',
      child: Material(
        color: dark ? RbColors.cardDark : Colors.white,
        borderRadius: BorderRadius.circular(20),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onTap,
          child: Container(
            padding: const EdgeInsets.fromLTRB(12, 14, 12, 14),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(20),
              border: Border.all(color: color.withValues(alpha: dark ? 0.35 : 0.18)),
              gradient: LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: [color.withValues(alpha: dark ? 0.16 : 0.08), color.withValues(alpha: 0.0)],
              ),
            ),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(13)),
                child: Icon(icon, color: Colors.white, size: 24),
              ),
              const SizedBox(height: 12),
              FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerLeft,
                child: Text(title, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 14.5)),
              ),
              const SizedBox(height: 2),
              Text(subtitle, maxLines: 2, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.bodySmall),
            ]),
          ),
        ),
      ),
    );
  }
}

class _HelpTile extends StatelessWidget {
  const _HelpTile({required this.icon, required this.color, required this.title, required this.subtitle, required this.onTap});
  final IconData icon;
  final Color color;
  final String title;
  final String subtitle;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) => InfoCard(
        onTap: onTap,
        padding: const EdgeInsets.all(14),
        child: Row(children: [
          Icon(icon, color: color),
          const SizedBox(width: 10),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
              Text(subtitle, maxLines: 1, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.bodySmall),
            ]),
          ),
        ]),
      );
}

class _GuestBanner extends StatelessWidget {
  const _GuestBanner({required this.onSignIn});
  final VoidCallback onSignIn;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(RbSpace.md),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(20),
        gradient: LinearGradient(colors: [RbColors.ink, Color.lerp(RbColors.ink, cs.primary, 0.5)!]),
      ),
      child: Row(children: [
        const Icon(Icons.explore_outlined, color: Colors.white, size: 30),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(context.tr('guest_banner_title'), style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, fontSize: 15)),
            const SizedBox(height: 2),
            Text(context.tr('guest_banner_body'), style: const TextStyle(color: Color(0xFFD5DEEA), fontSize: 13)),
          ]),
        ),
        const SizedBox(width: 8),
        FilledButton(
          style: FilledButton.styleFrom(
              minimumSize: const Size(0, 40), backgroundColor: Colors.white, foregroundColor: RbColors.ink),
          onPressed: onSignIn,
          child: Text(context.tr('sign_in')),
        ),
      ]),
    );
  }
}

/// A heading with an optional "See all" action, used by the home sections.
class _SectionHead extends StatelessWidget {
  const _SectionHead(this.title, {this.action, this.onAction});
  final String title;
  final String? action;
  final VoidCallback? onAction;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: RbSpace.lg, bottom: RbSpace.sm),
        child: Row(children: [
          Expanded(child: Semantics(header: true, child: Text(title, style: Theme.of(context).textTheme.titleMedium))),
          if (action != null) TextButton(onPressed: onAction, child: Text(action!)),
        ]),
      );
}

/// Live LocalRide (if any) and the next bus trips. Shows nothing when there is nothing to show.
class _UpcomingTrips extends StatelessWidget {
  const _UpcomingTrips({super.key, this.onSeeAll});
  final VoidCallback? onSeeAll;

  static bool _activeRide(String st) => !(st == 'COMPLETED' || st == 'NO_DRIVER' || st.startsWith('CANCELLED') || st == 'REJECTED');

  Future<List<Map<String, dynamic>>> _load(ApiClient api) async {
    final out = <Map<String, dynamic>>[];
    try {
      final rides = ApiClient.items(await api.get('/api/localride/rides'));
      for (final r in rides.cast<Map<String, dynamic>>()) {
        if (_activeRide('${r['status']}')) out.add({'kind': 'LOCAL', ...r});
      }
    } catch (_) {}
    try {
      final now = DateTime.now();
      final bookings = ((await api.get('/api/bus/bookings')) as List).cast<Map<String, dynamic>>();
      final next = bookings.where((b) {
        final t = b['trip'] as Map<String, dynamic>? ?? const {};
        final dep = toDate(t['departureAt']);
        return '${b['status']}' == 'CONFIRMED' && dep != null && dep.isAfter(now);
      }).toList()
        ..sort((a, b) => (toDate((a['trip'] as Map)['departureAt']) ?? now).compareTo(toDate((b['trip'] as Map)['departureAt']) ?? now));
      out.addAll(next.take(2).map((b) => {'kind': 'BUS', ...b}));
    } catch (_) {}
    return out;
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: _load(api),
      builder: (context, snap) {
        final list = snap.data ?? const [];
        if (list.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          _SectionHead(context.tr('your_trips'), action: context.tr('see_all'), onAction: onSeeAll),
          for (final x in list)
            Padding(
              padding: const EdgeInsets.only(bottom: 10),
              child: x['kind'] == 'LOCAL' ? _LiveRideCard(r: x) : _BusTripCard(b: x),
            ),
        ]);
      },
    );
  }
}

class _LiveRideCard extends StatelessWidget {
  const _LiveRideCard({required this.r});
  final Map<String, dynamic> r;
  @override
  Widget build(BuildContext context) {
    return InfoCard(
      onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => LocalRideTrackScreen(rideId: toInt(r['id'])))),
      child: Row(children: [
        Container(
          width: 46,
          height: 46,
          decoration: BoxDecoration(color: RbService.local.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(14)),
          child: Icon(vehicleIcon('${r['vehicleType']}'), color: RbService.local),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(context.tr('live_ride'), style: const TextStyle(fontWeight: FontWeight.w800)),
            Text('${r['rideRef'] ?? ''} · ${Fmt.money(toDouble(r['finalFare'] ?? r['estFare']))}',
                style: Theme.of(context).textTheme.bodySmall),
          ]),
        ),
        StatusChip('${r['status']}'),
      ]),
    );
  }
}

class _BusTripCard extends StatelessWidget {
  const _BusTripCard({required this.b});
  final Map<String, dynamic> b;
  @override
  Widget build(BuildContext context) {
    final t = b['trip'] as Map<String, dynamic>? ?? const {};
    final dep = toDate(t['departureAt']);
    return InfoCard(
      onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: toInt(b['id'])))),
      child: Row(children: [
        Container(
          width: 46,
          height: 46,
          decoration: BoxDecoration(color: RbService.bus.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(14)),
          child: const Icon(Icons.directions_bus_filled_rounded, color: RbService.bus),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('${t['fromCity']} → ${t['toCity']}', maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w800)),
            Text('${Fmt.dateTime(dep)} · ${t['operatorName'] ?? ''}', maxLines: 1, overflow: TextOverflow.ellipsis,
                style: Theme.of(context).textTheme.bodySmall),
          ]),
        ),
        const Icon(Icons.qr_code_2_rounded),
      ]),
    );
  }
}

class _RecentSearches extends StatelessWidget {
  const _RecentSearches({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: () async {
        try {
          return ((await api.get('/api/bus/searches/recent')) as List).cast<Map<String, dynamic>>();
        } catch (_) {
          return <Map<String, dynamic>>[];
        }
      }(),
      builder: (context, snap) {
        final list = snap.data ?? const [];
        if (list.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          _SectionHead(context.tr('recent_searches')),
          for (final r in list.take(3))
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: InfoCard(
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                onTap: () => openBusRoute(context, r),
                child: Row(children: [
                  const Icon(Icons.history_rounded),
                  const SizedBox(width: 12),
                  Expanded(child: Text('${r['fromCity']} → ${r['toCity']}', style: const TextStyle(fontWeight: FontWeight.w600))),
                  const Icon(Icons.chevron_right_rounded),
                ]),
              ),
            ),
        ]);
      },
    );
  }
}

/// Opens bus results for a route map (fromCityId, fromCity, toCityId, toCity), today, 1 passenger.
void openBusRoute(BuildContext context, Map<String, dynamic> r) {
  final from = City(toInt(r['fromCityId']), '${r['fromCity']}', '', '', 0, 0);
  final to = City(toInt(r['toCityId']), '${r['toCity']}', '', '', 0, 0);
  Navigator.push(context, MaterialPageRoute(builder: (_) => BusResultsScreen(from: from, to: to, date: Fmt.istNow(), passengers: 1)));
}

class _PopularRoutes extends StatelessWidget {
  const _PopularRoutes({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: () async {
        try {
          return ((await api.get('/api/public/bus/popular-routes', auth: false)) as List).cast<Map<String, dynamic>>();
        } catch (_) {
          return <Map<String, dynamic>>[];
        }
      }(),
      builder: (context, snap) {
        final list = snap.data ?? const [];
        if (list.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          _SectionHead(context.tr('popular_routes')),
          SizedBox(
            height: 92,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              itemCount: list.length.clamp(0, 10),
              separatorBuilder: (_, _) => const SizedBox(width: 10),
              itemBuilder: (context, i) {
                final r = list[i];
                return SizedBox(
                  width: 176,
                  child: InfoCard(
                    padding: const EdgeInsets.all(12),
                    onTap: () => openBusRoute(context, r),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                      Row(children: [
                        const Icon(Icons.directions_bus_outlined, size: 18, color: RbService.bus),
                        const SizedBox(width: 6),
                        Expanded(
                          child: Text('${r['fromCity']}',
                              maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                        ),
                      ]),
                      const SizedBox(height: 4),
                      Row(children: [
                        const Icon(Icons.south_east_rounded, size: 16),
                        const SizedBox(width: 6),
                        Expanded(
                          child: Text('${r['toCity']}',
                              maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
                        ),
                      ]),
                    ]),
                  ),
                );
              },
            ),
          ),
        ]);
      },
    );
  }
}

/// Offers on the customer home: cards that slide by themselves every few seconds (left to right, then back to the
/// first), and can be swiped by hand. Dots under the cards show which offer is shown.
class OffersCarousel extends StatefulWidget {
  const OffersCarousel({super.key, this.titleKey = 'offers'});

  /// Heading text key ("Offers", or "Bus offers for you" on the bus-first home).
  final String titleKey;
  @override
  State<OffersCarousel> createState() => _OffersCarouselState();
}

class _OffersCarouselState extends State<OffersCarousel> {
  static const slideEvery = Duration(seconds: 4);
  final _pages = PageController(viewportFraction: 0.86);
  late final Future<List<Map<String, dynamic>>> _load;
  Timer? _timer;
  int _page = 0;
  int _count = 0;

  @override
  void initState() {
    super.initState();
    final api = context.read<AppState>().api;
    _load = () async {
      try {
        return ((await api.get('/api/public/bus/offers', auth: false)) as List).cast<Map<String, dynamic>>();
      } catch (_) {
        return <Map<String, dynamic>>[];
      }
    }();
    _load.then((l) {
      if (!mounted) return;
      _count = l.length;
      if (_count > 1) _timer = Timer.periodic(slideEvery, (_) => _next());
    });
  }

  void _next() {
    if (!mounted || !_pages.hasClients || _count < 2) return;
    final to = (_page + 1) % _count;
    _pages.animateToPage(to, duration: const Duration(milliseconds: 450), curve: Curves.easeInOut);
  }

  @override
  void dispose() {
    _timer?.cancel();
    _pages.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: _load,
      builder: (context, snap) {
        final list = snap.data ?? const [];
        if (list.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          _SectionHead(context.tr(widget.titleKey)),
          SizedBox(
            height: 120,
            child: PageView.builder(
              key: const Key('offers_carousel'),
              controller: _pages,
              padEnds: false,
              itemCount: list.length,
              onPageChanged: (i) => setState(() => _page = i),
              itemBuilder: (context, i) {
                final o = list[i];
                return Padding(
                  padding: const EdgeInsets.only(right: 10),
                  child: Container(
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(20),
                      gradient: LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [cs.primary, Color.lerp(cs.primary, RbColors.ink, 0.5)!],
                      ),
                    ),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        const Icon(Icons.local_offer_rounded, color: Colors.white, size: 18),
                        const SizedBox(width: 6),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                          decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.2), borderRadius: BorderRadius.circular(6)),
                          child: Text('${o['code']}', style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, letterSpacing: 0.5)),
                        ),
                        const Spacer(),
                        TextButton(
                          key: Key('offer_copy_$i'),
                          style: TextButton.styleFrom(
                              foregroundColor: Colors.white,
                              minimumSize: const Size(0, 28),
                              tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                              visualDensity: VisualDensity.compact,
                              padding: const EdgeInsets.symmetric(horizontal: 8)),
                          onPressed: () async {
                            await Clipboard.setData(ClipboardData(text: '${o['code']}'));
                            if (context.mounted) {
                              ScaffoldMessenger.of(context)
                                  .showSnackBar(SnackBar(content: Text(context.tr('offer_code_copied', {'code': o['code']}))));
                            }
                          },
                          child: Text(context.tr('copy')),
                        ),
                      ]),
                      const Spacer(),
                      Text('${o['title'] ?? ''}',
                          maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, fontSize: 15)),
                      Text('${o['description'] ?? ''}',
                          maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Color(0xFFE6ECF4), fontSize: 12.5)),
                    ]),
                  ),
                );
              },
            ),
          ),
          if (list.length > 1)
            Padding(
              padding: const EdgeInsets.only(top: 8),
              child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                for (var i = 0; i < list.length; i++)
                  AnimatedContainer(
                    duration: const Duration(milliseconds: 250),
                    margin: const EdgeInsets.symmetric(horizontal: 3),
                    width: i == _page ? 18 : 7,
                    height: 7,
                    decoration: BoxDecoration(color: i == _page ? cs.primary : cs.outlineVariant, borderRadius: BorderRadius.circular(4)),
                  ),
              ]),
            ),
        ]);
      },
    );
  }
}

/// Trips tab: bus bookings plus ride lists. A service turned off in Admin > Cities has no tab.
class MyTripsScreen extends StatelessWidget {
  const MyTripsScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final sv = context.watch<AppState>().services;
    final tabs = <(Tab, Widget)>[
      (Tab(icon: const Icon(Icons.directions_bus_outlined, size: 20), text: context.tr('tab_bus')), const MyBookingsList()),
      if (sv.friendlyRide)
        (const Tab(icon: Icon(Icons.groups_2_outlined, size: 20), text: 'FriendlyRide'), const MyFriendlyRequests()),
      if (sv.localRide) (const Tab(icon: Icon(Icons.two_wheeler_outlined, size: 20), text: 'LocalRide'), const MyLocalRides()),
    ];
    return DefaultTabController(
      key: ValueKey(tabs.length),
      length: tabs.length,
      child: Scaffold(
        appBar: AppBar(
          title: Text(context.tr('nav_trips')),
          bottom: tabs.length < 2 ? null : TabBar(tabs: [for (final t in tabs) t.$1]),
        ),
        body: tabs.length < 2 ? tabs.first.$2 : TabBarView(children: [for (final t in tabs) t.$2]),
      ),
    );
  }
}
