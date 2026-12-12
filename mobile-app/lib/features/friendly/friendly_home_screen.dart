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
import '../rides/ride_common.dart';

/// FriendlyRide (passenger): intercity carpool search. Free; passengers pay the driver directly.
class FriendlyHomeScreen extends StatefulWidget {
  const FriendlyHomeScreen({super.key});
  @override
  State<FriendlyHomeScreen> createState() => _FriendlyHomeScreenState();
}

class _FriendlyHomeScreenState extends State<FriendlyHomeScreen> {
  City? _from;
  City? _to;
  DateTime _date = DateTime.now().add(const Duration(days: 1));
  int _seats = 1;

  void _search() {
    if (_from == null || _to == null) {
      showInfo(context, context.tr('choose_both_cities'));
      return;
    }
    if (_from!.id == _to!.id) {
      showInfo(context, context.tr('same_city_error'));
      return;
    }
    Navigator.push(context, MaterialPageRoute(builder: (_) => FriendlyResultsScreen(from: _from!, to: _to!, date: _date, seats: _seats)));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('FriendlyRide')),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        Text(context.tr('friendly_intro')),
        const SizedBox(height: RbSpace.lg),
        CityField(label: context.tr('from'), city: _from, onChanged: (c) => setState(() => _from = c)),
        const SizedBox(height: RbSpace.md),
        CityField(label: context.tr('to'), city: _to, icon: Icons.flag_outlined, onChanged: (c) => setState(() => _to = c)),
        const SizedBox(height: RbSpace.md),
        Row(children: [
          Expanded(
            child: InkWell(
              onTap: () async {
                final d = await showDatePicker(
                    context: context, firstDate: DateTime.now(), lastDate: DateTime.now().add(const Duration(days: 60)), initialDate: _date);
                if (d != null) setState(() => _date = d);
              },
              child: InputDecorator(
                decoration: InputDecoration(labelText: context.tr('date'), prefixIcon: const Icon(Icons.event)),
                child: Text(Fmt.date(_date)),
              ),
            ),
          ),
          const SizedBox(width: 12),
          SeatStepper(value: _seats, min: 1, max: 6, onChanged: (v) => setState(() => _seats = v)),
        ]),
        const SizedBox(height: RbSpace.lg),
        FilledButton.icon(onPressed: _search, icon: const Icon(Icons.search), label: Text(context.tr('search'))),
      ]),
    );
  }
}

class SeatStepper extends StatelessWidget {
  const SeatStepper({super.key, required this.value, required this.min, required this.max, required this.onChanged});
  final int value;
  final int min;
  final int max;
  final ValueChanged<int> onChanged;
  @override
  Widget build(BuildContext context) => Row(mainAxisSize: MainAxisSize.min, children: [
        IconButton(
            tooltip: context.tr('less'), onPressed: value > min ? () => onChanged(value - 1) : null, icon: const Icon(Icons.remove_circle_outline)),
        Semantics(label: context.tr('seats'), child: Text('$value', style: Theme.of(context).textTheme.titleLarge)),
        IconButton(
            tooltip: context.tr('more'), onPressed: value < max ? () => onChanged(value + 1) : null, icon: const Icon(Icons.add_circle_outline)),
      ]);
}

class FriendlyResultsScreen extends StatelessWidget {
  const FriendlyResultsScreen({super.key, required this.from, required this.to, required this.date, required this.seats});
  final City from;
  final City to;
  final DateTime date;
  final int seats;

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text('${from.name} → ${to.name}')),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ((await api.get(context.read<AppState>().loggedIn ? '/api/friendlyride/search' : '/api/public/friendlyride/search',
                auth: context.read<AppState>().loggedIn,
                query: {'fromCityId': from.id, 'toCityId': to.id, 'date': Fmt.apiDate(date), 'seats': seats})) as List)
            .cast<Map<String, dynamic>>(),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_trips_found'),
        emptyIcon: Icons.directions_car_outlined,
        builder: (context, list, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            for (final v in list) TripCard(view: v, onTap: () => _open(context, v)),
          ]),
        ),
      ),
    );
  }

  void _open(BuildContext context, Map<String, dynamic> v) =>
      Navigator.push(context, MaterialPageRoute(builder: (_) => FriendlyTripScreen(view: v, seats: seats)));
}

class TripCard extends StatelessWidget {
  const TripCard({super.key, required this.view, this.onTap});
  final Map<String, dynamic> view;
  final VoidCallback? onTap;
  @override
  Widget build(BuildContext context) {
    final t = view['trip'] as Map<String, dynamic>;
    final veh = view['vehicle'] as Map<String, dynamic>?;
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: InfoCard(
        onTap: onTap,
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            Text(Fmt.time(toDate(t['departureAt'])), style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(width: 8),
            Text(Fmt.date(toDate(t['departureAt']))),
            const Spacer(),
            Text(Fmt.money(toDouble(t['seatPrice'])), style: Theme.of(context).textTheme.titleLarge),
          ]),
          const SizedBox(height: 4),
          Text('${view['fromCity']} → ${view['toCity']}'),
          const SizedBox(height: 6),
          Row(children: [
            const Icon(Icons.person_outline, size: 18),
            const SizedBox(width: 4),
            Expanded(
              child: Text('${view['driverName'] ?? ''} · ★ ${toDouble(view['driverRating']).toStringAsFixed(1)} (${view['driverRatingCount'] ?? 0})'),
            ),
            Text(context.tr('seats_left', {'count': t['availableSeats']})),
          ]),
          if (veh != null) Text('${veh['make'] ?? ''} ${veh['model'] ?? ''} · ${veh['color'] ?? ''}'.trim(), style: Theme.of(context).textTheme.bodySmall),
        ]),
      ),
    );
  }
}

class FriendlyTripScreen extends StatefulWidget {
  const FriendlyTripScreen({super.key, required this.view, required this.seats});
  final Map<String, dynamic> view;
  final int seats;
  @override
  State<FriendlyTripScreen> createState() => _FriendlyTripScreenState();
}

class _FriendlyTripScreenState extends State<FriendlyTripScreen> {
  late int _seats = widget.seats;
  late final _price = TextEditingController(text: toDouble((widget.view['trip'] as Map)['seatPrice']).toStringAsFixed(0));
  bool _busy = false;

  Future<void> _request() async {
    final p = double.tryParse(_price.text.trim());
    final max = toDouble(widget.view['maxSeatPrice']);
    if (p == null || p <= 0) {
      showInfo(context, context.tr('validation_price'));
      return;
    }
    if (max > 0 && p > max) {
      showInfo(context, context.tr('price_above_cap', {'max': Fmt.money(max)}));
      return;
    }
    if (!await requireLogin(context, reasonKey: 'signin_reason_book')) return;
    if (!mounted) return;
    setState(() => _busy = true);
    try {
      final t = widget.view['trip'] as Map<String, dynamic>;
      await context.read<AppState>().api.post('/api/friendlyride/trips/${t['id']}/requests', {'seats': _seats, 'pricePerSeat': p});
      if (!mounted) return;
      showInfo(context, context.tr('request_sent'));
      Navigator.pop(context);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = widget.view['trip'] as Map<String, dynamic>;
    final max = toDouble(widget.view['maxSeatPrice']);
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('trip_details'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
        TripCard(view: widget.view),
        if ((t['fromText'] ?? '').toString().isNotEmpty) KeyValueRow(context.tr('pickup'), '${t['fromText']}'),
        if ((t['toText'] ?? '').toString().isNotEmpty) KeyValueRow(context.tr('drop'), '${t['toText']}'),
        if ((t['notes'] ?? '').toString().isNotEmpty) KeyValueRow(context.tr('notes'), '${t['notes']}'),
        KeyValueRow(context.tr('max_cost_share'), Fmt.money(max)),
        const SizedBox(height: RbSpace.md),
        Text(context.tr('friendly_pay_driver_note'), style: Theme.of(context).textTheme.bodySmall),
        const SizedBox(height: RbSpace.md),
        Row(children: [
          Text(context.tr('seats')),
          const Spacer(),
          SeatStepper(value: _seats, min: 1, max: toInt(t['availableSeats']).clamp(1, 7), onChanged: (v) => setState(() => _seats = v)),
        ]),
        TextField(
          controller: _price,
          keyboardType: TextInputType.number,
          decoration: InputDecoration(labelText: context.tr('your_price_per_seat'), prefixText: '₹ '),
        ),
        const SizedBox(height: RbSpace.lg),
        FilledButton(onPressed: _busy ? null : _request, child: Text(context.tr('request_seats'))),
      ]),
    );
  }
}

/// Passenger's seat requests with negotiation actions.
class MyFriendlyRequests extends StatefulWidget {
  const MyFriendlyRequests({super.key});
  @override
  State<MyFriendlyRequests> createState() => _MyFriendlyRequestsState();
}

class _MyFriendlyRequestsState extends State<MyFriendlyRequests> {
  int _v = 0;

  Future<void> _act(String path, [Object? body]) async {
    try {
      await context.read<AppState>().api.post(path, body);
      setState(() => _v++);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return AsyncView<List<Map<String, dynamic>>>(
      key: ValueKey(_v),
      load: () async => ((await api.get('/api/friendlyride/requests')) as List).cast<Map<String, dynamic>>(),
      isEmpty: (l) => l.isEmpty,
      emptyText: context.tr('no_friendly_requests'),
      builder: (context, list, reload) => RefreshIndicator(
        onRefresh: reload,
        child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final r in list)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: InfoCard(
                onTap: () => Navigator.push(context,
                    MaterialPageRoute(builder: (_) => NegotiationHistoryScreen(path: '/api/friendlyride/requests/${r['id']}/history'))),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    Expanded(
                      child: Text(context.tr('request_summary',
                          {'seats': r['seats'], 'price': Fmt.money(toDouble(r['agreedPricePerSeat'] ?? r['currentPricePerSeat']))})),
                    ),
                    StatusChip('${r['status']}'),
                  ]),
                  if (r['status'] == 'PENDING') Text(context.tr('waiting_for_driver'), style: Theme.of(context).textTheme.bodySmall),
                  if (r['status'] == 'COUNTERED') Text(context.tr('driver_countered'), style: Theme.of(context).textTheme.bodySmall),
                  Wrap(spacing: 8, children: [
                    if (r['status'] == 'COUNTERED') ...[
                      FilledButton.tonal(onPressed: () => _act('/api/friendlyride/requests/${r['id']}/accept'), child: Text(context.tr('accept'))),
                      OutlinedButton(
                        onPressed: () async {
                          final p = await promptText(context, title: context.tr('your_price_per_seat'), keyboard: TextInputType.number);
                          final v = double.tryParse(p ?? '');
                          if (v != null) await _act('/api/friendlyride/requests/${r['id']}/counter', {'pricePerSeat': v});
                        },
                        child: Text(context.tr('counter_offer')),
                      ),
                    ],
                    if (['PENDING', 'COUNTERED', 'ACCEPTED'].contains(r['status']))
                      TextButton(
                        onPressed: () async {
                          if (await confirm(context, context.tr('cancel_request'), context.tr('are_you_sure'))) {
                            await _act('/api/friendlyride/requests/${r['id']}/cancel');
                          }
                        },
                        child: Text(context.tr('cancel')),
                      ),
                    if (r['status'] == 'ACCEPTED') ...[
                      TextButton(onPressed: () => shareTrip(context, 'FRIENDLY', toInt(r['tripId'])), child: Text(context.tr('share_trip'))),
                      TextButton(onPressed: () => rateRide(context, 'FRIENDLY', toInt(r['tripId'])), child: Text(context.tr('rate'))),
                    ],
                  ]),
                ]),
              ),
            ),
        ]),
      ),
    );
  }
}

class NegotiationHistoryScreen extends StatelessWidget {
  const NegotiationHistoryScreen({super.key, required this.path});
  final String path;
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('negotiation_history'))),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ((await api.get(path)) as List).cast<Map<String, dynamic>>(),
        builder: (context, list, _) => ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final n in list)
            ListTile(
              leading: Icon(n['byRole'] == 'DRIVER' ? Icons.local_taxi_outlined : Icons.person_outline),
              title: Text('${context.tr('role_${n['byRole']}')} · ${context.tr('neg_${n['action']}')}'),
              subtitle: Text(Fmt.dateTime(toDate(n['createdAt']))),
              trailing: n['pricePerSeat'] == null ? null : Text(Fmt.money(toDouble(n['pricePerSeat']))),
            ),
        ]),
      ),
    );
  }
}
