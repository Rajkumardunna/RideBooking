import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/bus_place_picker.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../friendly/friendly_home_screen.dart' show SeatStepper;
import 'bus_booking_screens.dart';

/// BookTheBus search: from, to, date, passengers. Shows popular routes and recent searches.
class BusSearchScreen extends StatefulWidget {
  const BusSearchScreen({super.key});
  @override
  State<BusSearchScreen> createState() => _BusSearchScreenState();
}

class _BusSearchScreenState extends State<BusSearchScreen> {
  City? _from;
  City? _to;
  DateTime _date = Fmt.istNow();
  int _pax = 1;

  void _go({City? from, City? to}) {
    final f = from ?? _from;
    final t = to ?? _to;
    if (f == null || t == null) {
      showInfo(context, context.tr('choose_both_cities'));
      return;
    }
    if (sameBusPlace(f, t)) {
      showInfo(context, context.tr('same_city_error'));
      return;
    }
    Navigator.push(context, MaterialPageRoute(builder: (_) => BusResultsScreen(from: f, to: t, date: _date, passengers: _pax)));
  }

  City _city(dynamic id, dynamic name) => City(toInt(id), '$name', '', '', 0, 0);

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: const Text('BookTheBus')),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        BusPlaceField(label: context.tr('from'), place: _from, onChanged: (c) => setState(() => _from = c)),
        Align(
          alignment: Alignment.centerRight,
          child: IconButton(
            tooltip: context.tr('swap'),
            icon: const Icon(Icons.swap_vert_rounded),
            onPressed: () => setState(() {
              final x = _from;
              _from = _to;
              _to = x;
            }),
          ),
        ),
        BusPlaceField(label: context.tr('to'), place: _to, icon: Icons.flag_outlined, onChanged: (c) => setState(() => _to = c)),
        const SizedBox(height: RbSpace.md),
        Wrap(spacing: 8, children: [
          for (final d in [0, 1, 2])
            ChoiceChip(
              label: Text(context.tr(['today', 'tomorrow', 'day_after'][d])),
              selected: DateUtils.isSameDay(_date, Fmt.istNow().add(Duration(days: d))),
              onSelected: (_) => setState(() => _date = Fmt.istNow().add(Duration(days: d))),
            ),
          ActionChip(
            avatar: const Icon(Icons.event, size: 18),
            label: Text(Fmt.date(_date)),
            onPressed: () async {
              final d = await showDatePicker(
                  context: context, initialDate: _date, firstDate: Fmt.istNow(), lastDate: Fmt.istNow().add(const Duration(days: 90)));
              if (d != null) setState(() => _date = d);
            },
          ),
        ]),
        const SizedBox(height: RbSpace.md),
        Row(children: [
          Expanded(child: Text(context.tr('passengers'))),
          SeatStepper(value: _pax, min: 1, max: 6, onChanged: (v) => setState(() => _pax = v)),
        ]),
        const SizedBox(height: RbSpace.md),
        FilledButton.icon(key: const Key('bus_search'), onPressed: _go, icon: const Icon(Icons.search), label: Text(context.tr('search_buses'))),
        if (context.watch<AppState>().loggedIn) SectionTitle(context.tr('recent_searches')),
        if (context.watch<AppState>().loggedIn) AsyncView<List<Map<String, dynamic>>>(
          embedded: true,
          load: () async => ((await api.get('/api/bus/searches/recent')) as List).cast<Map<String, dynamic>>(),
          isEmpty: (l) => l.isEmpty,
          emptyText: context.tr('no_recent_searches'),
          builder: (context, list, _) => Wrap(spacing: 8, runSpacing: 4, children: [
            for (final r in list.take(6))
              ActionChip(
                label: Text('${r['fromCity']} → ${r['toCity']}'),
                onPressed: () => _go(from: _city(r['fromCityId'], r['fromCity']), to: _city(r['toCityId'], r['toCity'])),
              ),
          ]),
        ),
        SectionTitle(context.tr('popular_routes')),
        AsyncView<List<Map<String, dynamic>>>(
          embedded: true,
          load: () async => ((await api.get('/api/public/bus/popular-routes', auth: false)) as List).cast<Map<String, dynamic>>(),
          isEmpty: (l) => l.isEmpty,
          builder: (context, list, _) => Wrap(spacing: 8, runSpacing: 4, children: [
            for (final r in list.take(8))
              ActionChip(
                avatar: const Icon(Icons.directions_bus_outlined, size: 18),
                label: Text('${r['fromCity']} → ${r['toCity']}'),
                onPressed: () => _go(from: _city(r['fromCityId'], r['fromCity']), to: _city(r['toCityId'], r['toCity'])),
              ),
          ]),
        ),
        SectionTitle(context.tr('offers')),
        AsyncView<List<Map<String, dynamic>>>(
          embedded: true,
          load: () async => ((await api.get('/api/public/bus/offers', auth: false)) as List).cast<Map<String, dynamic>>(),
          isEmpty: (l) => l.isEmpty,
          emptyText: context.tr('no_offers'),
          builder: (context, list, _) => Column(children: [
            for (final o in list)
              Card(
                child: ListTile(
                  leading: const Icon(Icons.local_offer_outlined),
                  title: Text('${o['code']} · ${o['title'] ?? ''}'),
                  subtitle: Text('${o['description'] ?? ''}'),
                ),
              ),
          ]),
        ),
      ]),
    );
  }
}

class BusResultsScreen extends StatefulWidget {
  const BusResultsScreen(
      {super.key, required this.from, required this.to, required this.date, required this.passengers, this.ac, this.seatType});
  final City from;
  final City to;
  final DateTime date;
  final int passengers;

  /// Filters already picked on the home bus card (AC only; SEATER or SLEEPER). Null = no filter.
  final bool? ac;
  final String? seatType;
  @override
  State<BusResultsScreen> createState() => _BusResultsScreenState();
}

class _BusResultsScreenState extends State<BusResultsScreen> {
  late DateTime _date = widget.date;
  String _sort = 'EARLIEST';
  late bool? _ac = widget.ac;
  late String? _seatType = widget.seatType;

  Future<List<Map<String, dynamic>>> _load() async {
    final s = context.read<AppState>();
    final r = await s.api.post(s.loggedIn ? '/api/bus/search' : '/api/public/bus/search', {
      'fromCityId': widget.from.id,
      'toCityId': widget.to.id,
      'date': Fmt.apiDate(_date),
      'passengers': widget.passengers,
      'ac': ?_ac,
      'seatType': ?_seatType,
      'sort': _sort,
    });
    return (r as List).cast<Map<String, dynamic>>();
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    if (isUnlistedPlace(widget.from) || isUnlistedPlace(widget.to)) {
      // a town or village with no RideBooking city: no bus can run there yet, so there is nothing to ask the server
      return Scaffold(
        appBar: AppBar(title: Text('${widget.from.name} → ${widget.to.name}')),
        body: NoRouteView(from: widget.from, to: widget.to),
      );
    }
    return Scaffold(
      appBar: AppBar(title: Text('${widget.from.name} → ${widget.to.name}')),
      body: Column(children: [
        SizedBox(
          height: 64,
          child: FutureBuilder<dynamic>(
            future: api.get('/api/public/bus/alternative-dates',
                query: {'fromCityId': widget.from.id, 'toCityId': widget.to.id, 'date': Fmt.apiDate(widget.date)}, auth: false),
            builder: (context, snap) {
              final days = snap.data is List ? (snap.data as List).cast<Map<String, dynamic>>() : <Map<String, dynamic>>[];
              if (days.isEmpty) return Center(child: Text(Fmt.date(_date)));
              return ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.all(8), children: [
                for (final d in days)
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: ChoiceChip(
                      label: Text('${Fmt.date(toDate(d['date']))}${toInt(d['trips']) > 0 ? ' · ${Fmt.money(toDouble(d['lowestPrice']))}' : ''}'),
                      selected: DateUtils.isSameDay(toDate(d['date']), _date),
                      onSelected: (_) => setState(() => _date = toDate(d['date']) ?? _date),
                    ),
                  ),
              ]);
            },
          ),
        ),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          child: Row(children: [
            DropdownButton<String>(
              value: _sort,
              items: [
                for (final s in ['EARLIEST', 'LOWEST_PRICE', 'SHORTEST', 'HIGHEST_RATED'])
                  DropdownMenuItem(value: s, child: Text(context.tr('sort_$s'))),
              ],
              onChanged: (v) => setState(() => _sort = v ?? 'EARLIEST'),
            ),
            const SizedBox(width: 8),
            FilterChip(label: const Text('AC'), selected: _ac == true, onSelected: (v) => setState(() => _ac = v ? true : null)),
            const SizedBox(width: 8),
            for (final t in ['SEATER', 'SLEEPER'])
              Padding(
                padding: const EdgeInsets.only(right: 8),
                child: FilterChip(
                  label: Text(context.tr('seat_$t')),
                  selected: _seatType == t,
                  onSelected: (v) => setState(() => _seatType = v ? t : null),
                ),
              ),
          ]),
        ),
        Expanded(
          child: AsyncView<List<Map<String, dynamic>>>(
            key: ValueKey('$_date$_sort$_ac$_seatType'),
            load: _load,
            builder: (context, list, reload) => list.isEmpty
                ? NoBusesView(
                    from: widget.from,
                    to: widget.to,
                    date: _date,
                    filtered: _ac != null || _seatType != null,
                    onDate: (d) => setState(() => _date = d),
                    onClearFilters: () => setState(() {
                      _ac = null;
                      _seatType = null;
                    }),
                  )
                : RefreshIndicator(
              onRefresh: reload,
              child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
                for (final t in list) BusTripCard(card: t, passengers: widget.passengers),
              ]),
            ),
          ),
        ),
      ]),
    );
  }
}

/// Shown when From or To is a town or village where no bus operator runs a bus on RideBooking yet.
class NoRouteView extends StatelessWidget {
  const NoRouteView({super.key, required this.from, required this.to});
  final City from;
  final City to;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    return ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
      const Icon(Icons.directions_bus_outlined, size: 56, color: RbService.bus),
      const SizedBox(height: RbSpace.sm),
      Text(context.tr('no_route_title'), key: const Key('no_route'), textAlign: TextAlign.center, style: t.titleMedium),
      const SizedBox(height: 6),
      Text(context.tr('no_route_help', {'from': from.name, 'to': to.name}), textAlign: TextAlign.center, style: t.bodyMedium),
      const SizedBox(height: RbSpace.lg),
      OutlinedButton.icon(
        onPressed: () => Navigator.pop(context),
        icon: const Icon(Icons.edit_location_alt_outlined),
        label: Text(context.tr('change_places')),
      ),
    ]);
  }
}

/// Shown when no bus runs on the chosen day: says so plainly, then offers the next day that has buses
/// (from GET /api/public/bus/next-available), clearing filters, or another date. Never shows made-up buses.
class NoBusesView extends StatelessWidget {
  const NoBusesView(
      {super.key, required this.from, required this.to, required this.date, required this.filtered, required this.onDate, required this.onClearFilters});
  final City from;
  final City to;
  final DateTime date;
  final bool filtered;
  final ValueChanged<DateTime> onDate;
  final VoidCallback onClearFilters;

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    final t = Theme.of(context).textTheme;
    return ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
      const Icon(Icons.directions_bus_outlined, size: 56, color: RbService.bus),
      const SizedBox(height: RbSpace.sm),
      Text(context.tr('no_buses_on_date', {'date': Fmt.date(date)}), key: const Key('no_buses'), textAlign: TextAlign.center, style: t.titleMedium),
      const SizedBox(height: 6),
      Text(context.tr(filtered ? 'no_buses_filtered_help' : 'no_buses_help', {'from': from.name, 'to': to.name}),
          textAlign: TextAlign.center, style: t.bodyMedium),
      const SizedBox(height: RbSpace.lg),
      FutureBuilder<dynamic>(
        future: api.get('/api/public/bus/next-available',
            query: {'fromCityId': from.id, 'toCityId': to.id, 'date': Fmt.apiDate(date)}, auth: false),
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: Padding(padding: EdgeInsets.all(8), child: CircularProgressIndicator()));
          }
          final next = snap.data is Map ? snap.data as Map : const {};
          final d = toDate(next['date']);
          if (d == null) {
            return Text(context.tr('no_upcoming_buses'), textAlign: TextAlign.center, style: t.bodySmall);
          }
          return FilledButton.icon(
            key: const Key('next_buses'),
            onPressed: () => onDate(d),
            icon: const Icon(Icons.event_available_rounded),
            label: Text(context.tr('next_buses_on', {
              'date': Fmt.date(d),
              'count': toInt(next['trips']),
              'price': Fmt.money(toDouble(next['lowestPrice'])),
            })),
          );
        },
      ),
      const SizedBox(height: RbSpace.sm),
      if (filtered)
        OutlinedButton.icon(onPressed: onClearFilters, icon: const Icon(Icons.filter_alt_off_outlined), label: Text(context.tr('clear_filters'))),
      OutlinedButton.icon(
        onPressed: () async {
          final today = DateUtils.dateOnly(Fmt.istNow());
          final d = await showDatePicker(
              context: context, initialDate: date.isBefore(today) ? today : date, firstDate: today, lastDate: today.add(const Duration(days: 90)));
          if (d != null) onDate(d);
        },
        icon: const Icon(Icons.calendar_month_outlined),
        label: Text(context.tr('choose_another_date')),
      ),
    ]);
  }
}

/// Name of a bus facility. A name Super Admin changed wins; otherwise the app's own translation.
String amenityName(BuildContext context, String code) {
  final name = context.read<AppState>().config.amenityLabels[code];
  final key = 'amenity_$code';
  final strings = AppStrings.of(context);
  if (!strings.has(key)) return name ?? friendlyCode(code);
  return name == null || name == strings.english(key) ? context.tr(key) : name;
}

class BusTripCard extends StatelessWidget {
  const BusTripCard({super.key, required this.card, required this.passengers});
  final Map<String, dynamic> card;
  final int passengers;

  @override
  Widget build(BuildContext context) {
    final c = card;
    final left = toInt(c['availableSeats']);
    final amenities = ((c['amenities'] as List?) ?? const []).map((e) => amenityName(context, '$e')).toList();
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: InfoCard(
        onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => SeatMapScreen(tripId: toInt(c['tripId']), card: c))),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            Expanded(child: Text('${c['operatorName']}', style: Theme.of(context).textTheme.titleMedium)),
            Text(Fmt.money(toDouble(c['fromPrice'])), style: Theme.of(context).textTheme.titleLarge),
          ]),
          Text('${c['busName'] ?? ''} · ${c['ac'] == true ? 'AC' : context.tr('non_ac')} · ${context.tr('seat_${c['seatType']}')}',
              style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 8),
          Row(children: [
            Text(Fmt.time(toDate(c['departureAt'])), style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
            Expanded(
              child: Column(children: [
                Text(Fmt.duration(toInt(c['durationMinutes'])), style: Theme.of(context).textTheme.bodySmall),
                const Divider(indent: 12, endIndent: 12),
              ]),
            ),
            Text(Fmt.time(toDate(c['arrivalAt'])), style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
          ]),
          const SizedBox(height: 6),
          Row(children: [
            const Icon(Icons.star_rounded, size: 18, color: Colors.amber),
            Text(toInt(c['ratingCount']) > 0
                ? ' ${toDouble(c['operatorRating']).toStringAsFixed(1)} (${c['ratingCount']})'
                : ' ${context.tr('rating_new')}'),
            const Spacer(),
            Text(context.tr('seats_left', {'count': left}),
                style: TextStyle(color: left < passengers ? RbColors.danger : null, fontWeight: FontWeight.w600)),
          ]),
          if (toInt(c['delayMinutes']) > 0)
            Text(context.tr('delayed_min', {'min': c['delayMinutes']}), style: const TextStyle(color: RbColors.warning)),
          if (amenities.isNotEmpty) Text(amenities.join(' · '), style: Theme.of(context).textTheme.bodySmall),
        ]),
      ),
    );
  }
}
