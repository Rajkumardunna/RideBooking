import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/city_picker.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../friendly/friendly_home_screen.dart';
import '../rides/ride_common.dart';

/// Driver's FriendlyRide trips: create, see requests, negotiate, start/complete/cancel.
class DriverFriendlyTripsScreen extends StatefulWidget {
  const DriverFriendlyTripsScreen({super.key});
  @override
  State<DriverFriendlyTripsScreen> createState() => _DriverFriendlyTripsScreenState();
}

class _DriverFriendlyTripsScreenState extends State<DriverFriendlyTripsScreen> {
  int _v = 0;
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('friendly_trips'))),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () async {
          final ok = await Navigator.push<bool>(context, MaterialPageRoute(builder: (_) => const CreateTripScreen()));
          if (ok == true) setState(() => _v++);
        },
        icon: const Icon(Icons.add),
        label: Text(context.tr('new_trip')),
      ),
      body: AsyncView<List<Map<String, dynamic>>>(
        key: ValueKey(_v),
        load: () async => ((await api.get('/api/driver/friendlyride/trips')) as List).cast<Map<String, dynamic>>(),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_trips_yet'),
        builder: (context, list, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            for (final t in list)
              Card(
                child: ListTile(
                  title: Text('${t['fromText'] ?? ''} → ${t['toText'] ?? ''}'.trim().length > 3
                      ? '${t['fromText']} → ${t['toText']}'
                      : Fmt.dateTime(toDate(t['departureAt']))),
                  subtitle: Text('${Fmt.dateTime(toDate(t['departureAt']))} · ${Fmt.money(toDouble(t['seatPrice']))} · '
                      '${context.tr('seats_left', {'count': t['availableSeats']})}'),
                  trailing: StatusChip('${t['status']}'),
                  onTap: () async {
                    await Navigator.push(context, MaterialPageRoute(builder: (_) => DriverTripScreen(trip: t)));
                    setState(() => _v++);
                  },
                ),
              ),
          ]),
        ),
      ),
    );
  }
}

class CreateTripScreen extends StatefulWidget {
  const CreateTripScreen({super.key});
  @override
  State<CreateTripScreen> createState() => _CreateTripScreenState();
}

class _CreateTripScreenState extends State<CreateTripScreen> {
  City? _from;
  City? _to;
  final _fromText = TextEditingController();
  final _toText = TextEditingController();
  final _price = TextEditingController(text: '450');
  final _notes = TextEditingController();
  DateTime _when = DateTime.now().add(const Duration(days: 1, hours: 1));
  int _seats = 3;
  int? _vehicleId;
  bool _busy = false;

  Future<List<Map<String, dynamic>>> _vehicles() async =>
      ((await context.read<AppState>().api.get('/api/driver/vehicles')) as List)
          .cast<Map<String, dynamic>>()
          .where((v) => v['status'] == 'APPROVED' && (v['vehicleType'] == 'CAR' || v['vehicleType'] == 'CAB'))
          .toList();

  late final Future<List<Map<String, dynamic>>> _vf = _vehicles();

  Future<void> _save() async {
    final price = double.tryParse(_price.text.trim());
    if (_from == null || _to == null || _vehicleId == null || price == null) {
      showInfo(context, context.tr('fill_all_fields'));
      return;
    }
    setState(() => _busy = true);
    try {
      await context.read<AppState>().api.post('/api/driver/friendlyride/trips', {
        'vehicleId': _vehicleId,
        'fromCityId': _from!.id,
        'toCityId': _to!.id,
        'fromText': _fromText.text.trim(),
        'toText': _toText.text.trim(),
        'departureAt': _when.toUtc().toIso8601String(),
        'seats': _seats,
        'seatPrice': price,
        'notes': _notes.text.trim(),
      });
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('new_trip'))),
        body: ListView(padding: const EdgeInsets.all(RbSpace.lg), children: [
          FutureBuilder<List<Map<String, dynamic>>>(
            future: _vf,
            builder: (context, snap) {
              if (!snap.hasData) return const LinearProgressIndicator();
              if (snap.data!.isEmpty) return Text(context.tr('need_approved_car'));
              return DropdownButtonFormField<int>(
                initialValue: _vehicleId,
                decoration: InputDecoration(labelText: context.tr('vehicle')),
                items: [
                  for (final v in snap.data!) DropdownMenuItem(value: toInt(v['id']), child: Text('${v['registrationNumber']}')),
                ],
                onChanged: (v) => setState(() => _vehicleId = v),
              );
            },
          ),
          const SizedBox(height: RbSpace.md),
          CityField(label: context.tr('from'), city: _from, onChanged: (c) => setState(() => _from = c)),
          const SizedBox(height: 8),
          TextField(controller: _fromText, decoration: InputDecoration(labelText: context.tr('pickup_point'))),
          const SizedBox(height: RbSpace.md),
          CityField(label: context.tr('to'), city: _to, icon: Icons.flag_outlined, onChanged: (c) => setState(() => _to = c)),
          const SizedBox(height: 8),
          TextField(controller: _toText, decoration: InputDecoration(labelText: context.tr('drop_point'))),
          const SizedBox(height: RbSpace.md),
          InkWell(
            onTap: () async {
              final d = await showDatePicker(
                  context: context, initialDate: _when, firstDate: DateTime.now(), lastDate: DateTime.now().add(const Duration(days: 60)));
              if (d == null || !context.mounted) return;
              final t = await showTimePicker(context: context, initialTime: TimeOfDay.fromDateTime(_when));
              if (t == null) return;
              setState(() => _when = DateTime(d.year, d.month, d.day, t.hour, t.minute));
            },
            child: InputDecorator(
              decoration: InputDecoration(labelText: context.tr('departure'), prefixIcon: const Icon(Icons.schedule)),
              child: Text(Fmt.dateTime(_when)),
            ),
          ),
          const SizedBox(height: RbSpace.md),
          Row(children: [
            Expanded(child: Text(context.tr('seats'))),
            SeatStepper(value: _seats, min: 1, max: 7, onChanged: (v) => setState(() => _seats = v)),
          ]),
          TextField(
            controller: _price,
            keyboardType: TextInputType.number,
            decoration: InputDecoration(labelText: context.tr('price_per_seat'), prefixText: '₹ ', helperText: context.tr('cost_share_help')),
          ),
          const SizedBox(height: RbSpace.md),
          TextField(controller: _notes, maxLength: 500, decoration: InputDecoration(labelText: context.tr('notes'))),
          FilledButton(onPressed: _busy ? null : _save, child: Text(context.tr('publish_trip'))),
        ]),
      );
}

class DriverTripScreen extends StatefulWidget {
  const DriverTripScreen({super.key, required this.trip});
  final Map<String, dynamic> trip;
  @override
  State<DriverTripScreen> createState() => _DriverTripScreenState();
}

class _DriverTripScreenState extends State<DriverTripScreen> {
  int _v = 0;
  late Map<String, dynamic> _t = widget.trip;

  Future<void> _act(String path, [Object? body]) async {
    try {
      final r = await context.read<AppState>().api.post(path, body);
      if (r is Map<String, dynamic> && r.containsKey('departureAt')) _t = r;
      setState(() => _v++);
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    final id = _t['id'];
    final st = '${_t['status']}';
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('trip_details'))),
      body: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
        InfoCard(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Row(children: [Expanded(child: Text(Fmt.dateTime(toDate(_t['departureAt'])))), StatusChip(st)]),
            Text('${_t['fromText'] ?? ''} → ${_t['toText'] ?? ''}'),
            Text('${Fmt.money(toDouble(_t['seatPrice']))} · ${context.tr('seats_left', {'count': _t['availableSeats']})}'),
          ]),
        ),
        Wrap(spacing: 8, children: [
          if (st == 'OPEN' || st == 'FULL')
            FilledButton(onPressed: () => _act('/api/driver/friendlyride/trips/$id/start'), child: Text(context.tr('start_trip'))),
          if (st == 'STARTED')
            FilledButton(onPressed: () => _act('/api/driver/friendlyride/trips/$id/complete'), child: Text(context.tr('complete_trip'))),
          if (st == 'OPEN' || st == 'FULL')
            OutlinedButton(
              onPressed: () async {
                final r = await promptText(context, title: context.tr('cancel_reason'));
                if (r != null) await _act('/api/driver/friendlyride/trips/$id/cancel', {'reason': r});
              },
              child: Text(context.tr('cancel_trip')),
            ),
          if (st == 'STARTED') TextButton(onPressed: () => shareTrip(context, 'FRIENDLY', toInt(id)), child: Text(context.tr('share_trip'))),
        ]),
        SectionTitle(context.tr('seat_requests')),
        AsyncView<List<Map<String, dynamic>>>(
          key: ValueKey(_v),
          embedded: true,
          load: () async => ((await api.get('/api/driver/friendlyride/trips/$id/requests')) as List).cast<Map<String, dynamic>>(),
          isEmpty: (l) => l.isEmpty,
          emptyText: context.tr('no_requests_yet'),
          builder: (context, list, _) => Column(children: [
            for (final r in list)
              InfoCard(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    Expanded(
                      child: Text(context.tr('request_summary',
                          {'seats': r['seats'], 'price': Fmt.money(toDouble(r['agreedPricePerSeat'] ?? r['currentPricePerSeat']))})),
                    ),
                    StatusChip('${r['status']}'),
                  ]),
                  Wrap(spacing: 8, children: [
                    if (r['status'] == 'PENDING') ...[
                      FilledButton.tonal(
                          onPressed: () => _act('/api/driver/friendlyride/requests/${r['id']}/accept'), child: Text(context.tr('accept'))),
                      OutlinedButton(
                        onPressed: () async {
                          final p = await promptText(context, title: context.tr('your_price_per_seat'), keyboard: TextInputType.number);
                          final v = double.tryParse(p ?? '');
                          if (v != null) await _act('/api/driver/friendlyride/requests/${r['id']}/counter', {'pricePerSeat': v});
                        },
                        child: Text(context.tr('counter_offer')),
                      ),
                      TextButton(
                          onPressed: () => _act('/api/driver/friendlyride/requests/${r['id']}/reject'), child: Text(context.tr('reject'))),
                    ],
                    if (r['status'] == 'ACCEPTED' && st == 'COMPLETED')
                      TextButton(
                          onPressed: () => rateRide(context, 'FRIENDLY', toInt(id), toUserId: toInt(r['passengerUserId'])),
                          child: Text(context.tr('rate_passenger'))),
                    TextButton(
                      onPressed: () => Navigator.push(context,
                          MaterialPageRoute(builder: (_) => NegotiationHistoryScreen(path: '/api/friendlyride/requests/${r['id']}/history'))),
                      child: Text(context.tr('negotiation_history')),
                    ),
                  ]),
                ]),
              ),
          ]),
        ),
      ]),
    );
  }
}
