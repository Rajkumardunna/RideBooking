import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/city_picker.dart';
import '../../ui/auth_gate.dart';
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
  DateTime _date = DateTime.now();
  int _pax = 1;

  void _go({City? from, City? to}) {
    final f = from ?? _from;
    final t = to ?? _to;
    if (f == null || t == null) {
      showInfo(context, context.tr('choose_both_cities'));
      return;
    }
    if (f.id == t.id) {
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
        CityField(label: context.tr('from'), city: _from, onChanged: (c) => setState(() => _from = c)),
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
        CityField(label: context.tr('to'), city: _to, icon: Icons.flag_outlined, onChanged: (c) => setState(() => _to = c)),
        const SizedBox(height: RbSpace.md),
        Wrap(spacing: 8, children: [
          for (final d in [0, 1, 2])
            ChoiceChip(
              label: Text(context.tr(['today', 'tomorrow', 'day_after'][d])),
              selected: DateUtils.isSameDay(_date, DateTime.now().add(Duration(days: d))),
              onSelected: (_) => setState(() => _date = DateTime.now().add(Duration(days: d))),
            ),
          ActionChip(
            avatar: const Icon(Icons.event, size: 18),
            label: Text(Fmt.date(_date)),
            onPressed: () async {
              final d = await showDatePicker(
                  context: context, initialDate: _date, firstDate: DateTime.now(), lastDate: DateTime.now().add(const Duration(days: 90)));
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
  const BusResultsScreen({super.key, required this.from, required this.to, required this.date, required this.passengers});
  final City from;
  final City to;
  final DateTime date;
  final int passengers;
  @override
  State<BusResultsScreen> createState() => _BusResultsScreenState();
}

class _BusResultsScreenState extends State<BusResultsScreen> {
  late DateTime _date = widget.date;
  String _sort = 'EARLIEST';
  bool? _ac;
  String? _seatType;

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
            isEmpty: (l) => l.isEmpty,
            emptyText: context.tr('no_buses_found'),
            emptyIcon: Icons.directions_bus_outlined,
            builder: (context, list, reload) => RefreshIndicator(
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

class BusTripCard extends StatelessWidget {
  const BusTripCard({super.key, required this.card, required this.passengers});
  final Map<String, dynamic> card;
  final int passengers;

  @override
  Widget build(BuildContext context) {
    final c = card;
    final left = toInt(c['availableSeats']);
    final amenities = ((c['amenities'] as List?) ?? const []).map((e) => '$e').toList();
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
            Text(' ${toDouble(c['operatorRating']).toStringAsFixed(1)} (${c['ratingCount'] ?? 0})'),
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
