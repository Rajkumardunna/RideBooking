import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/bus_place_picker.dart';
import '../../ui/theme.dart';
import '../bus/bus_search_screen.dart';
import '../friendly/friendly_home_screen.dart';
import '../local/local_ride_screen.dart';
import '../support/sos_screen.dart';

// Bus-first customer home (Dec 2026): the bus search card comes first, then recent searches, then the LocalRide
// card and a small FriendlyRide tile. Every text is a translation key, so Admin >
// Languages > Translations can change it. Shown only while BookTheBus is on for some city (Admin > Cities).

/// A home section heading with an optional action on the right ("Clear", "Open map", "View all").
class HomeSectionHead extends StatelessWidget {
  const HomeSectionHead(this.title, {super.key, this.action, this.onAction, this.actionKey});
  final String title;
  final String? action;
  final VoidCallback? onAction;
  final Key? actionKey;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: RbSpace.lg, bottom: RbSpace.sm),
        child: Row(children: [
          Expanded(child: Semantics(header: true, child: Text(title, style: Theme.of(context).textTheme.titleMedium))),
          if (action != null) TextButton(key: actionKey, onPressed: onAction, child: Text(action!)),
        ]),
      );
}

/// City stored as "id|name" in the phone's settings.
String encodeCity(City c) => '${c.id}|${c.name}';
City? decodeCity(String? v) {
  if (v == null) return null;
  final i = v.indexOf('|');
  if (i <= 0) return null;
  final id = int.tryParse(v.substring(0, i));
  return id == null ? null : City(id, v.substring(i + 1), '', '', 0, 0);
}

/// The big "Bus tickets" card: From, To, swap, five day chips plus a calendar, quick filters and "Search buses".
class HomeBusCard extends StatefulWidget {
  const HomeBusCard({super.key});
  @override
  State<HomeBusCard> createState() => _HomeBusCardState();
}

class _HomeBusCardState extends State<HomeBusCard> {
  static const days = 5;
  City? _from;
  City? _to;
  bool _fromTouched = false;
  DateTime _date = DateUtils.dateOnly(Fmt.istNow());
  int _pax = 1;
  bool? _ac;
  String? _seatType;

  @override
  void initState() {
    super.initState();
    final p = context.read<AppState>().prefs;
    _from = decodeCity(p.lastBusFrom);
    _to = decodeCity(p.lastBusTo);
    _fromTouched = _from != null;
  }

  /// From: what the person chose, else the last search, else the bus city nearest to the phone.
  City? _fromShown(AppState s) {
    if (_fromTouched) return _from;
    final n = s.nearestCity;
    return n != null && n.busEnabled ? n : null;
  }

  Future<void> _pick(bool from) async {
    final c = await pickBusPlace(context, title: context.tr(from ? 'from' : 'to'));
    if (c == null || !mounted) return;
    setState(() {
      if (from) {
        _from = c;
        _fromTouched = true;
      } else {
        _to = c;
      }
    });
  }

  void _swap(AppState s) => setState(() {
        final f = _fromShown(s);
        _from = _to;
        _to = f;
        _fromTouched = true;
      });

  Future<void> _calendar() async {
    final today = DateUtils.dateOnly(Fmt.istNow());
    final d = await showDatePicker(
        context: context, initialDate: _date.isBefore(today) ? today : _date, firstDate: today, lastDate: today.add(const Duration(days: 90)));
    if (d != null && mounted) setState(() => _date = DateUtils.dateOnly(d));
  }

  void _search(AppState s) {
    final f = _fromShown(s), t = _to;
    if (f == null || t == null) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(context.tr('choose_both_cities'))));
      return;
    }
    if (sameBusPlace(f, t)) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(context.tr('same_city_error'))));
      return;
    }
    s.prefs.setLastBusRoute(encodeCity(f), encodeCity(t));
    Navigator.push(context, MaterialPageRoute(
        builder: (_) => BusResultsScreen(from: f, to: t, date: _date, passengers: _pax, ac: _ac, seatType: _seatType)));
  }

  @override
  Widget build(BuildContext context) {
    final s = context.watch<AppState>();
    final cs = Theme.of(context).colorScheme;
    final t = Theme.of(context).textTheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    final line = dark ? Colors.white.withValues(alpha: 0.12) : const Color(0xFFE3E6EA);
    final today = DateUtils.dateOnly(Fmt.istNow());
    final inStrip = !_date.isBefore(today) && _date.difference(today).inDays < days;
    final lang = Localizations.localeOf(context).toLanguageTag();
    String fmt(String pattern, DateTime d) {
      try {
        return DateFormat(pattern, lang).format(d);
      } catch (_) {
        return DateFormat(pattern).format(d);
      }
    }

    return Container(
      key: const Key('service_bus'),
      padding: const EdgeInsets.all(RbSpace.md),
      decoration: BoxDecoration(
        color: dark ? RbColors.cardDark : Colors.white,
        borderRadius: BorderRadius.circular(24),
        border: Border.all(color: line),
        boxShadow: RbShadow.card(context),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        // ---- title
        Row(children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(color: RbService.bus, borderRadius: BorderRadius.circular(13)),
            child: const Icon(Icons.directions_bus_filled_rounded, color: Colors.white),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(context.tr('home_bus_title'), style: t.titleLarge?.copyWith(fontWeight: FontWeight.w800)),
              Text(context.tr('home_bus_sub'), maxLines: 1, overflow: TextOverflow.ellipsis, style: t.bodySmall),
            ]),
          ),
        ]),
        const SizedBox(height: RbSpace.md),

        // ---- From / To with the swap button on the line between them
        Stack(alignment: Alignment.centerRight, children: [
          Container(
            decoration: BoxDecoration(borderRadius: BorderRadius.circular(16), border: Border.all(color: line)),
            child: Column(children: [
              _PlaceRow(
                key: const Key('home_bus_from'),
                label: context.tr('from'),
                city: _fromShown(s),
                icon: Icons.radio_button_checked_rounded,
                color: cs.primary,
                onTap: () => _pick(true),
              ),
              Divider(height: 1, color: line),
              _PlaceRow(
                key: const Key('home_bus_to'),
                label: context.tr('to'),
                city: _to,
                icon: Icons.location_on_outlined,
                color: RbColors.danger,
                onTap: () => _pick(false),
              ),
            ]),
          ),
          Padding(
            padding: const EdgeInsets.only(right: 16),
            child: Material(
              color: dark ? RbColors.cardDark : Colors.white,
              shape: CircleBorder(side: BorderSide(color: line)),
              elevation: dark ? 0 : 2,
              shadowColor: const Color(0x330E1A2B),
              child: IconButton(
                key: const Key('home_bus_swap'),
                tooltip: context.tr('swap'),
                icon: const Icon(Icons.swap_vert_rounded),
                onPressed: () => _swap(s),
              ),
            ),
          ),
        ]),
        const SizedBox(height: 6),

        // ---- dates: calendar box + Today, Tomorrow and the next three days
        Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
          InkWell(
            key: const Key('home_bus_calendar'),
            borderRadius: BorderRadius.circular(12),
            onTap: _calendar,
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 8),
              decoration: inStrip ? null : BoxDecoration(color: cs.primary, borderRadius: BorderRadius.circular(12)),
              child: Row(children: [
                Icon(Icons.calendar_month_outlined, size: 22, color: inStrip ? null : Colors.white),
                const SizedBox(width: 6),
                DefaultTextStyle.merge(
                  style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5, height: 1.15, color: inStrip ? null : Colors.white),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text(inStrip ? fmt('MMM', _date).toUpperCase() : fmt('d MMM', _date)),
                    Text(inStrip ? '${_date.year}' : fmt('EEE', _date)),
                  ]),
                ),
              ]),
            ),
          ),
          const SizedBox(width: 6),
          for (var i = 0; i < days; i++) ...[
            if (i > 0) const SizedBox(width: 6),
            Expanded(
              child: _DayChip(
                key: Key('home_bus_day_$i'),
                day: today.add(Duration(days: i)),
                caption: i == 0 ? context.tr('today') : (i == 1 ? context.tr('tomorrow') : null),
                selected: DateUtils.isSameDay(_date, today.add(Duration(days: i))),
                weekday: fmt('EEE', today.add(Duration(days: i))),
                onTap: () => setState(() => _date = today.add(Duration(days: i))),
              ),
            ),
          ],
        ]),
        const SizedBox(height: 12),

        // ---- quick filters (sent to the results screen, which can change them again)
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(children: [
            FilterChip(
              key: const Key('home_bus_ac'),
              avatar: const Icon(Icons.ac_unit_rounded, size: 18, color: Color(0xFF3A9AD9)),
              label: const Text('AC'),
              selected: _ac == true,
              onSelected: (v) => setState(() => _ac = v ? true : null),
            ),
            const SizedBox(width: 8),
            for (final st in const ['SLEEPER', 'SEATER']) ...[
              FilterChip(
                key: Key('home_bus_$st'),
                avatar: Icon(st == 'SLEEPER' ? Icons.bed_outlined : Icons.event_seat_outlined, size: 18),
                label: Text(context.tr('seat_$st')),
                selected: _seatType == st,
                onSelected: (v) => setState(() => _seatType = v ? st : null),
              ),
              const SizedBox(width: 8),
            ],
            PopupMenuButton<int>(
              key: const Key('home_bus_pax'),
              tooltip: context.tr('passengers'),
              initialValue: _pax,
              onSelected: (v) => setState(() => _pax = v),
              itemBuilder: (_) => [
                for (var n = 1; n <= 6; n++) PopupMenuItem(value: n, child: Text(context.tr('home_seat_count', {'count': n}))),
              ],
              child: Chip(
                avatar: const Icon(Icons.person_outline_rounded, size: 18),
                label: Text(context.tr('home_seat_count', {'count': _pax})),
              ),
            ),
          ]),
        ),
        const SizedBox(height: 12),
        SizedBox(
          height: 54,
          child: FilledButton(
            key: const Key('bus_search'),
            style: FilledButton.styleFrom(
                foregroundColor: Colors.white, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
            onPressed: () => _search(s),
            child: Text(context.tr('search_buses'), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
          ),
        ),
      ]),
    );
  }
}

class _PlaceRow extends StatelessWidget {
  const _PlaceRow({super.key, required this.label, required this.city, required this.icon, required this.color, required this.onTap});
  final String label;
  final City? city;
  final IconData icon;
  final Color color;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    return Semantics(
      button: true,
      label: '$label: ${city?.name ?? context.tr('choose_city')}',
      excludeSemantics: true,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(14, 12, 72, 12),
          child: Row(children: [
            Icon(icon, color: color),
            const SizedBox(width: 14),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(label, style: t.bodySmall),
                Text(
                  city?.name ?? context.tr('choose_city'),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: t.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                    fontSize: 18,
                    color: city == null ? Theme.of(context).colorScheme.outline : null,
                  ),
                ),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

class _DayChip extends StatelessWidget {
  const _DayChip({super.key, required this.day, required this.weekday, required this.selected, required this.onTap, this.caption});
  final DateTime day;
  final String weekday;
  final String? caption;
  final bool selected;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    final fg = selected ? Colors.white : null;
    return Semantics(
      selected: selected,
      button: true,
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        SizedBox(
          height: 16,
          child: FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(caption ?? '',
                style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600, color: selected ? cs.primary : cs.onSurfaceVariant)),
          ),
        ),
        const SizedBox(height: 2),
        Material(
          color: selected ? cs.primary : (dark ? Colors.white.withValues(alpha: 0.06) : const Color(0xFFF1F2F4)),
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            borderRadius: BorderRadius.circular(12),
            onTap: onTap,
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 7),
              child: Center(
                child: Column(children: [
                  Text('${day.day}', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: fg)),
                  FittedBox(fit: BoxFit.scaleDown, child: Text(weekday, style: TextStyle(fontSize: 11.5, color: fg))),
                ]),
              ),
            ),
          ),
        ),
      ]),
    );
  }
}

/// Signed-in person's recent bus searches as cards in a row. "Clear" hides them on this phone.
class HomeRecentSearches extends StatefulWidget {
  const HomeRecentSearches({super.key});
  @override
  State<HomeRecentSearches> createState() => _HomeRecentSearchesState();
}

class _HomeRecentSearchesState extends State<HomeRecentSearches> {
  late Future<List<Map<String, dynamic>>> _load;

  static String keyOf(Map<String, dynamic> r) => '${r['fromCityId']}-${r['toCityId']}-${r['journeyDate']}';

  @override
  void initState() {
    super.initState();
    final s = context.read<AppState>();
    _load = () async {
      try {
        final hidden = s.prefs.hiddenRecentSearches.toSet();
        final l = ((await s.api.get('/api/bus/searches/recent')) as List).cast<Map<String, dynamic>>();
        return l.where((r) => !hidden.contains(keyOf(r))).toList();
      } catch (_) {
        return <Map<String, dynamic>>[];
      }
    }();
  }

  Future<void> _clear(List<Map<String, dynamic>> list) async {
    final p = context.read<AppState>().prefs;
    final all = {...p.hiddenRecentSearches, ...list.map(keyOf)}.toList();
    // Keep the list short: the server only returns the last few searches anyway.
    await p.setHiddenRecentSearches(all.length > 60 ? all.sublist(all.length - 60) : all);
    if (mounted) {
      setState(() {
        _load = Future.value(const []);
      });
    }
  }

  void _open(Map<String, dynamic> r) {
    final today = DateUtils.dateOnly(Fmt.istNow());
    final d = toDate(r['journeyDate']);
    final from = City(toInt(r['fromCityId']), '${r['fromCity']}', '', '', 0, 0);
    final to = City(toInt(r['toCityId']), '${r['toCity']}', '', '', 0, 0);
    Navigator.push(context, MaterialPageRoute(
        builder: (_) => BusResultsScreen(from: from, to: to, date: d == null || d.isBefore(today) ? today : d, passengers: 1)));
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    return FutureBuilder<List<Map<String, dynamic>>>(
      future: _load,
      builder: (context, snap) {
        final list = snap.data ?? const [];
        if (list.isEmpty) return const SizedBox.shrink();
        return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          HomeSectionHead(context.tr('recent_searches'),
              action: context.tr('clear'), actionKey: const Key('recent_clear'), onAction: () => _clear(list)),
          SizedBox(
            height: 72,
            child: ListView.separated(
              key: const Key('recent_searches'),
              scrollDirection: Axis.horizontal,
              itemCount: list.length,
              separatorBuilder: (_, _) => const SizedBox(width: 10),
              itemBuilder: (context, i) {
                final r = list[i];
                return Card(
                  margin: EdgeInsets.zero,
                  clipBehavior: Clip.antiAlias,
                  child: InkWell(
                    onTap: () => _open(r),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                        Text('${r['fromCity']} → ${r['toCity']}', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
                        const SizedBox(height: 2),
                        Text(DateFormat('d MMM').format(toDate(r['journeyDate']) ?? Fmt.istNow()), style: t.bodySmall),
                      ]),
                    ),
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

/// Bike · Auto · Cab, only the types that have a fare near the user (Admin > Pricing).
String localKinds(BuildContext context, List<String> vehicles) =>
    vehicles.isEmpty ? context.tr('home_rides_title') : vehicles.map((v) => context.tr('vehicle_$v')).join(' · ');

/// LocalRide as a full card like the bus card (where to, vehicles, "Find a ride"), then a FriendlyRide tile.
/// Each part follows its Admin > Cities switch; with both off nothing is shown.
class HomeRidesCard extends StatelessWidget {
  const HomeRidesCard({super.key});

  @override
  Widget build(BuildContext context) {
    final sv = context.watch<AppState>().services;
    if (!sv.localRide && !sv.friendlyRide) return const SizedBox.shrink();
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      if (sv.localRide) ...[
        const SizedBox(height: RbSpace.md),
        HomeLocalRideCard(vehicles: sv.localVehicles),
        const SizedBox(height: 12),
      ] else
        HomeSectionHead(context.tr('home_rides_title')),
      if (sv.friendlyRide)
        _RideTile(
          key: const Key('service_friendly'),
          color: RbService.friendly,
          icon: Icons.groups_2_rounded,
          title: 'FriendlyRide',
          subtitle: context.tr('friendly_short'),
          onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const FriendlyHomeScreen())),
        ),
    ]);
  }
}

/// The big LocalRide card. "Where are you going?", a vehicle or "Find a ride" open the drop search with the
/// phone's location as pickup; "Open map" opens the booking map.
class HomeLocalRideCard extends StatelessWidget {
  const HomeLocalRideCard({super.key, required this.vehicles});
  final List<String> vehicles;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final t = Theme.of(context).textTheme;
    final dark = Theme.of(context).brightness == Brightness.dark;
    final line = dark ? Colors.white.withValues(alpha: 0.12) : const Color(0xFFE3E6EA);
    void open(LocalRideScreen screen) => Navigator.push(context, MaterialPageRoute(builder: (_) => screen));
    void book([String? vehicle]) => open(LocalRideScreen(askDrop: true, vehicleType: vehicle));

    return Container(
      key: const Key('service_local'),
      padding: const EdgeInsets.all(RbSpace.md),
      decoration: BoxDecoration(
        color: dark ? RbColors.cardDark : Colors.white,
        borderRadius: BorderRadius.circular(24),
        border: Border.all(color: line),
        boxShadow: RbShadow.card(context),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        // ---- title
        Row(children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(color: RbService.local, borderRadius: BorderRadius.circular(13)),
            child: const Icon(Icons.two_wheeler_rounded, color: Colors.white),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(context.tr('home_local_title'),
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: t.titleLarge?.copyWith(fontWeight: FontWeight.w800)),
              Text(context.tr('home_rides_title'), maxLines: 1, overflow: TextOverflow.ellipsis, style: t.bodySmall),
            ]),
          ),
          TextButton(key: const Key('home_local_map'), onPressed: () => open(const LocalRideScreen()), child: Text(context.tr('home_open_map'))),
        ]),
        const SizedBox(height: 12),

        // ---- where to
        Material(
          color: Colors.transparent,
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16), side: BorderSide(color: line)),
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            key: const Key('where_to'),
            onTap: book,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
              child: Row(children: [
                const Icon(Icons.location_on_outlined, color: RbColors.danger),
                const SizedBox(width: 14),
                Expanded(
                  child: Text(context.tr('where_to'),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: t.titleMedium?.copyWith(fontWeight: FontWeight.w700, fontSize: 18, color: cs.outline)),
                ),
                const Icon(Icons.search_rounded),
              ]),
            ),
          ),
        ),

        // ---- vehicles with a fare in this city
        if (vehicles.isNotEmpty) ...[
          const SizedBox(height: 10),
          Row(children: [
            for (final v in vehicles) ...[
              if (v != vehicles.first) const SizedBox(width: 10),
              Expanded(child: _VehicleTile(key: Key('home_vehicle_$v'), type: v, onTap: () => book(v))),
            ],
          ]),
        ],
        const SizedBox(height: 12),
        SizedBox(
          height: 54,
          child: FilledButton(
            key: const Key('home_find_ride'),
            style: FilledButton.styleFrom(
                foregroundColor: Colors.white, shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16))),
            onPressed: book,
            child: Text(context.tr('home_find_ride'), style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
          ),
        ),
      ]),
    );
  }
}

class _VehicleTile extends StatelessWidget {
  const _VehicleTile({super.key, required this.type, required this.onTap});
  final String type;
  final VoidCallback onTap;
  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    return Semantics(
      button: true,
      child: Material(
        color: RbService.local.withValues(alpha: dark ? 0.22 : 0.12),
        borderRadius: BorderRadius.circular(16),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 6),
            child: Column(children: [
              Icon(vehicleIcon(type), size: 32, color: RbService.local),
              const SizedBox(height: 4),
              FittedBox(
                fit: BoxFit.scaleDown,
                child: Text(context.tr('vehicle_$type'), style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 15)),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

class _RideTile extends StatelessWidget {
  const _RideTile({super.key, required this.color, required this.icon, required this.title, required this.subtitle, required this.onTap});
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
      excludeSemantics: true,
      child: Material(
        color: Colors.transparent,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: dark ? Colors.white.withValues(alpha: 0.12) : const Color(0xFFE3E6EA)),
        ),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(10),
            child: Row(children: [
              Container(
                width: 38,
                height: 38,
                decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(11)),
                child: Icon(icon, color: Colors.white, size: 22),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  FittedBox(
                    fit: BoxFit.scaleDown,
                    alignment: Alignment.centerLeft,
                    child: Text(title, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15)),
                  ),
                  FittedBox(
                    fit: BoxFit.scaleDown,
                    alignment: Alignment.centerLeft,
                    child: Text(subtitle, maxLines: 1, style: Theme.of(context).textTheme.bodySmall),
                  ),
                ]),
              ),
            ]),
          ),
        ),
      ),
    );
  }
}

/// Small line under the greeting: the nearest active city ("Eluru, Andhra Pradesh"). Nothing until known.
class HomeCityLine extends StatelessWidget {
  const HomeCityLine({super.key, this.problem, this.onFixLocation});

  /// Why there is no location (shown instead of the city; a tap fixes it), or null.
  final LocationProblem? problem;
  final VoidCallback? onFixLocation;
  @override
  Widget build(BuildContext context) {
    final c = context.watch<AppState>().nearestCity;
    final cs = Theme.of(context).colorScheme;
    if (problem != null) {
      return InkWell(
        key: const Key('home_location_problem'),
        onTap: onFixLocation,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 6),
          child: Row(children: [
            Icon(Icons.location_off_rounded, size: 16, color: cs.primary),
            const SizedBox(width: 4),
            Flexible(
              child: Text(context.tr(locationProblemKey(problem)),
                  maxLines: 2, style: TextStyle(color: cs.primary, fontWeight: FontWeight.w600)),
            ),
          ]),
        ),
      );
    }
    if (c == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 2),
      child: Row(children: [
        Icon(Icons.location_on_rounded, size: 16, color: cs.primary),
        const SizedBox(width: 4),
        Flexible(
          child: Text(c.state.isEmpty ? c.name : '${c.name}, ${c.state}',
              key: const Key('home_city_line'),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(color: cs.primary, fontWeight: FontWeight.w600)),
        ),
      ]),
    );
  }
}
