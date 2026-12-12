import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../app.dart';
import '../../core/app_state.dart';
import '../../core/l10n.dart';
import '../../ui/theme.dart';
import '../bus/bus_search_screen.dart';
import '../bus/my_bookings_screen.dart';
import '../driver/driver_home_screen.dart';
import '../friendly/friendly_home_screen.dart';
import '../local/local_ride_screen.dart';
import '../notifications/notifications_screen.dart';
import '../profile/profile_screen.dart';
import '../support/sos_screen.dart';
import '../support/support_home_screen.dart';

/// Main screen after login. Customer mode: Home, Trips, Alerts, Profile.
/// Driver mode replaces Home and Trips with the driver dashboard.
class HomeShell extends StatefulWidget {
  const HomeShell({super.key});
  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  int _tab = 0;

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final driver = s.driverMode;
    final pages = driver
        ? const [DriverHomeScreen(), NotificationsScreen(), ProfileScreen()]
        : const [CustomerHome(), MyTripsScreen(), NotificationsScreen(), ProfileScreen()];
    if (_tab >= pages.length) _tab = 0;
    return Scaffold(
      body: IndexedStack(index: _tab, children: pages),
      floatingActionButton: _tab == 0 ? const SosButton() : null,
      bottomNavigationBar: NavigationBar(
        selectedIndex: _tab,
        onDestinationSelected: (i) => setState(() => _tab = i),
        destinations: [
          NavigationDestination(
              icon: Icon(driver ? Icons.speed_outlined : Icons.home_outlined),
              selectedIcon: Icon(driver ? Icons.speed : Icons.home_rounded),
              label: context.tr(driver ? 'nav_drive' : 'nav_home')),
          if (!driver)
            NavigationDestination(
                icon: const Icon(Icons.confirmation_number_outlined),
                selectedIcon: const Icon(Icons.confirmation_number),
                label: context.tr('nav_trips')),
          NavigationDestination(
              icon: const Icon(Icons.notifications_none_rounded),
              selectedIcon: const Icon(Icons.notifications_rounded),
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

class CustomerHome extends StatelessWidget {
  const CustomerHome({super.key});

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final first = s.user?.fullName.split(' ').first ?? '';
    return SafeArea(
      child: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Row(children: [
          const BrandMark(size: 40),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(context.tr('hello_name', {'name': first}), style: Theme.of(context).textTheme.titleLarge),
              Text(context.tr('where_today'), style: Theme.of(context).textTheme.bodyMedium),
            ]),
          ),
          IconButton(
            tooltip: context.tr('support'),
            icon: const Icon(Icons.support_agent_rounded),
            onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SupportHomeScreen())),
          ),
        ]),
        const SizedBox(height: RbSpace.lg),
        _ServiceCard(
          title: 'BookTheBus',
          subtitle: context.tr('bus_tagline'),
          icon: Icons.directions_bus_filled_rounded,
          colors: const [Color(0xFF0E1A2B), Color(0xFF26415F)],
          onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const BusSearchScreen())),
        ),
        const SizedBox(height: RbSpace.md),
        Row(children: [
          Expanded(
            child: _ServiceCard(
              title: 'FriendlyRide',
              subtitle: context.tr('friendly_tagline'),
              icon: Icons.groups_2_rounded,
              compact: true,
              colors: [s.accent.color, Color.lerp(s.accent.color, Colors.black, 0.35)!],
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const FriendlyHomeScreen())),
            ),
          ),
          const SizedBox(width: RbSpace.md),
          Expanded(
            child: _ServiceCard(
              title: 'LocalRide',
              subtitle: context.tr('local_tagline'),
              icon: Icons.two_wheeler_rounded,
              compact: true,
              colors: const [Color(0xFF7A4B12), Color(0xFFB7791F)],
              onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const LocalRideScreen())),
            ),
          ),
        ]),
        const SizedBox(height: RbSpace.lg),
        Card(
          child: ListTile(
            leading: const Icon(Icons.verified_user_outlined),
            title: Text(context.tr('safety_title')),
            subtitle: Text(context.tr('safety_subtitle')),
            onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const SosScreen())),
          ),
        ),
      ]),
    );
  }
}

class _ServiceCard extends StatelessWidget {
  const _ServiceCard({
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.colors,
    required this.onTap,
    this.compact = false,
  });
  final String title;
  final String subtitle;
  final IconData icon;
  final List<Color> colors;
  final VoidCallback onTap;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: '$title. $subtitle',
      child: Material(
        borderRadius: BorderRadius.circular(22),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onTap,
          child: Ink(
            height: compact ? 150 : 170,
            decoration: BoxDecoration(gradient: LinearGradient(colors: colors, begin: Alignment.topLeft, end: Alignment.bottomRight)),
            child: Padding(
              padding: const EdgeInsets.all(RbSpace.md + 2),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Icon(icon, color: Colors.white, size: compact ? 30 : 38),
                const Spacer(),
                Text(title, style: TextStyle(color: Colors.white, fontSize: compact ? 18 : 24, fontWeight: FontWeight.w800)),
                const SizedBox(height: 2),
                Text(subtitle, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Color(0xFFE2E8F0))),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}

/// Trips tab: bus bookings plus ride lists.
class MyTripsScreen extends StatelessWidget {
  const MyTripsScreen({super.key});
  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      length: 3,
      child: Scaffold(
        appBar: AppBar(
          title: Text(context.tr('nav_trips')),
          bottom: TabBar(tabs: [
            Tab(text: context.tr('tab_bus')),
            Tab(text: 'FriendlyRide'),
            Tab(text: 'LocalRide'),
          ]),
        ),
        body: const TabBarView(children: [
          MyBookingsList(),
          MyFriendlyRequests(),
          MyLocalRides(),
        ]),
      ),
    );
  }
}
