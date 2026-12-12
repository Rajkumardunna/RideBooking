import 'dart:async';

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
import '../payment/payment_screens.dart';
import '../rides/ride_common.dart';
import '../support/sos_screen.dart';

const _hyderabad = LatLng(17.385, 78.4867);

/// OpenStreetMap layer. Tiles come from the public OSM server (fine for testing; a Live build needs a tile provider agreement).
TileLayer osmTiles() => TileLayer(
      urlTemplate: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
      userAgentPackageName: 'com.ridebokking.test',
    );

Marker pin(LatLng p, Color c, IconData icon, String label) => Marker(
      point: p,
      width: 44,
      height: 44,
      child: Semantics(label: label, child: Icon(icon, color: c, size: 40)),
    );

IconData vehicleIcon(String t) => switch (t) {
      'BIKE' => Icons.two_wheeler_rounded,
      'AUTO' => Icons.electric_rickshaw_rounded,
      _ => Icons.local_taxi_rounded,
    };

/// LocalRide booking: choose pickup + drop on the map, see fares for BIKE/AUTO/CAB, book.
class LocalRideScreen extends StatefulWidget {
  const LocalRideScreen({super.key});
  @override
  State<LocalRideScreen> createState() => _LocalRideScreenState();
}

class _LocalRideScreenState extends State<LocalRideScreen> {
  final _map = MapController();
  LatLng? _pickup;
  LatLng? _drop;
  bool _settingPickup = true;
  Map<String, dynamic>? _estimate;
  String? _type;
  String _payment = 'CASH';
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _locate();
  }

  Future<void> _locate() async {
    final p = await currentPosition();
    if (p == null || !mounted) return;
    setState(() {
      _pickup = LatLng(p.latitude, p.longitude);
      _settingPickup = false;
      _estimate = null;
    });
    _map.move(_pickup!, 14);
  }

  void _tap(LatLng p) => setState(() {
        if (_settingPickup) {
          _pickup = p;
          _settingPickup = false;
        } else {
          _drop = p;
        }
        _estimate = null;
      });

  Future<void> _getEstimate() async {
    setState(() => _busy = true);
    try {
      final st = context.read<AppState>();
      final r = await st.api.post(st.loggedIn ? '/api/localride/estimate' : '/api/public/localride/estimate', {
        'pickupLat': _pickup!.latitude,
        'pickupLng': _pickup!.longitude,
        'dropLat': _drop!.latitude,
        'dropLng': _drop!.longitude,
      });
      setState(() {
        _estimate = r as Map<String, dynamic>;
        final opts = (_estimate!['options'] as List).cast<Map<String, dynamic>>();
        // Pick the first vehicle type that is running now (outside service hours a type is shown but cannot be chosen).
        final open = opts.where((o) => o['open'] != false).toList();
        _type = open.isEmpty ? null : '${open.first['vehicleType']}';
      });
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _book() async {
    if (!await requireLogin(context, reasonKey: 'signin_reason_book')) return;
    if (!mounted) return;
    setState(() => _busy = true);
    try {
      final r = await context.read<AppState>().api.post('/api/localride/rides', {
        'vehicleType': _type,
        'pickupLat': _pickup!.latitude,
        'pickupLng': _pickup!.longitude,
        'dropLat': _drop!.latitude,
        'dropLng': _drop!.longitude,
        'paymentMethod': _payment,
      }) as Map<String, dynamic>;
      if (!mounted) return;
      final id = toInt((r['ride'] as Map)['id']);
      Navigator.pushReplacement(context, MaterialPageRoute(builder: (_) => LocalRideTrackScreen(rideId: id)));
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final opts = ((_estimate?['options'] as List?) ?? const []).cast<Map<String, dynamic>>();
    return Scaffold(
      appBar: AppBar(title: const Text('LocalRide')),
      body: Column(children: [
        Expanded(
          child: Stack(children: [
            FlutterMap(
              mapController: _map,
              options: MapOptions(initialCenter: _pickup ?? _hyderabad, initialZoom: 13, onTap: (_, p) => _tap(p)),
              children: [
                osmTiles(),
                MarkerLayer(markers: [
                  if (_pickup != null) pin(_pickup!, RbColors.success, Icons.trip_origin_rounded, context.tr('pickup')),
                  if (_drop != null) pin(_drop!, RbColors.danger, Icons.place_rounded, context.tr('drop')),
                ]),
              ],
            ),
            const Positioned(
              left: 8,
              bottom: 8,
              child: Text('© OpenStreetMap contributors', style: TextStyle(fontSize: 10, backgroundColor: Color(0xCCFFFFFF))),
            ),
            Positioned(
              left: 12,
              right: 12,
              top: 12,
              child: Card(
                child: Padding(
                  padding: const EdgeInsets.all(8),
                  child: SegmentedButton<bool>(
                    segments: [
                      ButtonSegment(value: true, icon: const Icon(Icons.trip_origin), label: Text(context.tr('set_pickup'))),
                      ButtonSegment(value: false, icon: const Icon(Icons.place), label: Text(context.tr('set_drop'))),
                    ],
                    selected: {_settingPickup},
                    onSelectionChanged: (s) => setState(() => _settingPickup = s.first),
                  ),
                ),
              ),
            ),
            Positioned(
              right: 12,
              bottom: 12,
              child: FloatingActionButton.small(
                heroTag: 'locate',
                tooltip: context.tr('use_my_location'),
                onPressed: _locate,
                child: const Icon(Icons.my_location),
              ),
            ),
          ]),
        ),
        SafeArea(
          top: false,
          child: Padding(
            padding: const EdgeInsets.all(RbSpace.md),
            child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              if (_pickup == null || _drop == null)
                Text(context.tr(_pickup == null ? 'tap_map_pickup' : 'tap_map_drop'), textAlign: TextAlign.center)
              else if (_estimate == null)
                FilledButton(onPressed: _busy ? null : _getEstimate, child: Text(context.tr('see_prices')))
              else ...[
                Text('${_estimate!['cityName']} · ${toDouble(_estimate!['distanceKm']).toStringAsFixed(1)} km · ${Fmt.duration(toInt(_estimate!['tripMinutes']))}',
                    textAlign: TextAlign.center),
                const SizedBox(height: 8),
                for (final o in opts)
                  RadioListTileLike(
                    selected: _type == o['vehicleType'],
                    onTap: o['open'] == false ? null : () => setState(() => _type = '${o['vehicleType']}'),
                    icon: vehicleIcon('${o['vehicleType']}'),
                    title: context.tr('vehicle_${o['vehicleType']}'),
                    subtitle: o['open'] == false
                        ? context.tr('not_running_now', {'hours': '${o['serviceHours'] ?? '-'}'.replaceAll('-', ' - ')})
                        : toInt(o['availableDrivers']) == 0
                        ? context.tr('no_drivers_nearby')
                        : context.tr('drivers_eta', {'count': o['availableDrivers'], 'min': o['pickupEtaMinutes'] ?? '-'}),
                    trailing: Fmt.money(toDouble((o['fare'] as Map?)?['total'])),
                    onInfo: () => showFareBreakdown(context, o['fare'] as Map<String, dynamic>),
                  ),
                const SizedBox(height: 8),
                SegmentedButton<String>(
                  segments: [
                    ButtonSegment(value: 'CASH', icon: const Icon(Icons.payments_outlined), label: Text(context.tr('pay_CASH'))),
                    ButtonSegment(value: 'UPI', icon: const Icon(Icons.qr_code_2), label: Text(context.tr('pay_online'))),
                  ],
                  selected: {_payment},
                  onSelectionChanged: (s) => setState(() => _payment = s.first),
                ),
                const SizedBox(height: 8),
                FilledButton(onPressed: _busy || _type == null ? null : _book, child: Text(context.tr('book_ride'))),
              ],
            ]),
          ),
        ),
      ]),
    );
  }
}

class RadioListTileLike extends StatelessWidget {
  const RadioListTileLike(
      {super.key,
      required this.selected,
      this.onTap,
      required this.icon,
      required this.title,
      required this.subtitle,
      required this.trailing,
      this.onInfo});
  final bool selected;
  /// null = this option cannot be chosen now (shown greyed out).
  final VoidCallback? onTap;
  final IconData icon;
  final String title;
  final String subtitle;
  final String trailing;
  final VoidCallback? onInfo;
  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Semantics(
      selected: selected,
      button: true,
      child: Card(
        color: selected ? scheme.primaryContainer : null,
        child: ListTile(
          onTap: onTap,
          enabled: onTap != null,
          leading: Icon(icon, size: 32),
          title: Text(title),
          subtitle: Text(subtitle),
          trailing: Row(mainAxisSize: MainAxisSize.min, children: [
            Text(trailing, style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16)),
            if (onInfo != null) IconButton(tooltip: context.tr('fare_details'), onPressed: onInfo, icon: const Icon(Icons.info_outline)),
          ]),
        ),
      ),
    );
  }
}

/// Shows the FareCalculator breakdown returned by the backend.
void showFareBreakdown(BuildContext context, Map<String, dynamic> f) {
  String m(String k) => Fmt.money(toDouble(f[k]));
  showModalBottomSheet<void>(
    context: context,
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(RbSpace.lg),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Text(ctx.tr('fare_details'), style: Theme.of(ctx).textTheme.titleMedium),
          const SizedBox(height: 8),
          KeyValueRow(ctx.tr('base_fare'), m('baseFare')),
          KeyValueRow(ctx.tr('distance_charge'), m('distanceCharge')),
          KeyValueRow(ctx.tr('time_charge'), m('timeCharge')),
          if (toDouble(f['multiplier']) > 1) KeyValueRow('${ctx.tr('multiplier')} (${f['multiplierReason'] ?? ''})', '×${f['multiplier']}'),
          if (f['minimumApplied'] == true) KeyValueRow(ctx.tr('minimum_fare_applied'), m('tripFare')),
          if (toDouble(f['waitingCharge']) > 0) KeyValueRow(ctx.tr('waiting_charge'), m('waitingCharge')),
          KeyValueRow(ctx.tr('booking_fee'), m('bookingFee')),
          if (toDouble(f['discount']) > 0) KeyValueRow(ctx.tr('discount'), '− ${m('discount')}'),
          if (toDouble(f['previousDues']) > 0) KeyValueRow(ctx.tr('previous_dues'), m('previousDues')),
          const Divider(),
          KeyValueRow(ctx.tr('total'), m('total'), bold: true),
        ]),
      ),
    ),
  );
}

/// Live ride status. Polls GET /api/localride/rides/{id} every 4 seconds while the ride is active.
class LocalRideTrackScreen extends StatefulWidget {
  const LocalRideTrackScreen({super.key, required this.rideId});
  final int rideId;
  @override
  State<LocalRideTrackScreen> createState() => _LocalRideTrackScreenState();
}

class _LocalRideTrackScreenState extends State<LocalRideTrackScreen> {
  Map<String, dynamic>? _view;
  Object? _error;
  Timer? _timer;
  static const _active = {'SEARCHING', 'ACCEPTED', 'ARRIVED', 'STARTED'};

  @override
  void initState() {
    super.initState();
    _load();
    _timer = Timer.periodic(const Duration(seconds: 4), (_) {
      final st = (_view?['ride'] as Map?)?['status'];
      if (st == null || _active.contains(st)) _load();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final v = await context.read<AppState>().api.get('/api/localride/rides/${widget.rideId}');
      if (mounted) {
        setState(() {
          _view = v as Map<String, dynamic>;
          _error = null;
        });
      }
    } catch (e) {
      if (mounted) setState(() => _error = e);
    }
  }

  Future<void> _cancel() async {
    final reason = await promptText(context, title: context.tr('cancel_reason'), requiredField: false);
    if (reason == null || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/localride/rides/${widget.rideId}/cancel', {'reason': reason});
      await _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _pay(Map<String, dynamic> ride) async {
    final s = context.read<AppState>();
    try {
      final p = await s.api.post('/api/localride/rides/${widget.rideId}/pay', {'method': 'UPI'},
          {'Idempotency-Key': newIdempotencyKey('lr${widget.rideId}')});
      if (!mounted) return;
      await completeOnlinePayment(context, p as Map<String, dynamic>, '${ride['rideRef']}');
      await _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_view == null) {
      return Scaffold(
        appBar: AppBar(title: Text(context.tr('your_ride'))),
        body: _error == null ? const LoadingView() : ErrorView(message: errorText(context, _error!), onRetry: _load),
      );
    }
    final r = _view!['ride'] as Map<String, dynamic>;
    final person = _view!['person'] as Map<String, dynamic>?;
    final veh = _view!['vehicle'] as Map<String, dynamic>?;
    final st = '${r['status']}';
    final pickup = LatLng(toDouble(r['pickupLat']), toDouble(r['pickupLng']));
    final drop = LatLng(toDouble(r['dropLat']), toDouble(r['dropLng']));
    final driver = person?['driverLat'] == null ? null : LatLng(toDouble(person!['driverLat']), toDouble(person['driverLng']));
    return Scaffold(
      appBar: AppBar(title: Text('${r['rideRef']}')),
      floatingActionButton: _active.contains(st) ? SosButton(rideType: 'LOCAL', rideId: widget.rideId) : null,
      body: ListView(padding: EdgeInsets.zero, children: [
        SizedBox(
          height: 260,
          child: FlutterMap(
            options: MapOptions(initialCenter: driver ?? pickup, initialZoom: 14),
            children: [
              osmTiles(),
              MarkerLayer(markers: [
                pin(pickup, RbColors.success, Icons.trip_origin_rounded, context.tr('pickup')),
                pin(drop, RbColors.danger, Icons.place_rounded, context.tr('drop')),
                if (driver != null) pin(driver, Theme.of(context).colorScheme.primary, vehicleIcon('${r['vehicleType']}'), context.tr('driver')),
              ]),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.all(RbSpace.md),
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Row(children: [
              Expanded(child: Text(context.tr('ride_status_$st'), style: Theme.of(context).textTheme.titleLarge)),
              StatusChip(st),
            ]),
            if (st == 'SEARCHING') const Padding(padding: EdgeInsets.symmetric(vertical: 12), child: LinearProgressIndicator()),
            if (_view!['rideOtp'] != null)
              InfoCard(
                child: Column(children: [
                  Text(context.tr('ride_otp_hint')),
                  Text('${_view!['rideOtp']}', style: Theme.of(context).textTheme.displaySmall?.copyWith(letterSpacing: 8)),
                ]),
              ),
            if (person != null)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: Icon(vehicleIcon('${r['vehicleType']}'), size: 36),
                title: Text('${person['name'] ?? ''}  ★ ${toDouble(person['rating']).toStringAsFixed(1)}'),
                subtitle: veh == null ? null : Text('${veh['registrationNumber']} · ${veh['model']} · ${veh['color']}'),
                trailing: _view!['etaMinutes'] == null ? null : Text(context.tr('eta_min', {'min': _view!['etaMinutes']})),
              ),
            KeyValueRow(context.tr('estimated_fare'), Fmt.money(toDouble(r['estFare']))),
            if (r['finalFare'] != null) KeyValueRow(context.tr('final_fare'), Fmt.money(toDouble(r['finalFare'])), bold: true),
            if (toDouble(r['cancellationFee']) > 0) KeyValueRow(context.tr('cancellation_fee'), Fmt.money(toDouble(r['cancellationFee']))),
            KeyValueRow(context.tr('payment'), '${context.tr('pay_${r['paymentMethod']}')} · ${r['paymentStatus']}'),
            const SizedBox(height: 12),
            if (const {'SEARCHING', 'ACCEPTED', 'ARRIVED'}.contains(st))
              OutlinedButton(onPressed: _cancel, child: Text(context.tr('cancel_ride'))),
            if (_active.contains(st) && st != 'SEARCHING')
              TextButton.icon(
                  onPressed: () => shareTrip(context, 'LOCAL', widget.rideId),
                  icon: const Icon(Icons.share_location),
                  label: Text(context.tr('share_trip'))),
            if (st == 'COMPLETED') ...[
              if (r['paymentMethod'] != 'CASH' && r['paymentStatus'] != 'PAID')
                FilledButton(onPressed: () => _pay(r), child: Text(context.tr('pay_now'))),
              if (r['paymentMethod'] == 'CASH' && r['paymentStatus'] != 'PAID') Text(context.tr('pay_driver_cash'), textAlign: TextAlign.center),
              OutlinedButton(onPressed: () => rateRide(context, 'LOCAL', widget.rideId), child: Text(context.tr('rate_driver'))),
            ],
            const SizedBox(height: 80),
          ]),
        ),
      ]),
    );
  }
}

/// Customer's LocalRide history.
class MyLocalRides extends StatelessWidget {
  const MyLocalRides({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return AsyncView<List<Map<String, dynamic>>>(
      load: () async => ApiClient.items(await api.get('/api/localride/rides')),
      isEmpty: (l) => l.isEmpty,
      emptyText: context.tr('no_local_rides'),
      builder: (context, list, reload) => RefreshIndicator(
        onRefresh: reload,
        child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final r in list)
            Card(
              child: ListTile(
                leading: Icon(vehicleIcon('${r['vehicleType']}')),
                title: Text('${r['rideRef']} · ${Fmt.money(toDouble(r['finalFare'] ?? r['estFare']))}'),
                subtitle: Text(Fmt.dateTime(toDate(r['requestedAt']))),
                trailing: StatusChip('${r['status']}'),
                onTap: () => Navigator.push(context, MaterialPageRoute(builder: (_) => LocalRideTrackScreen(rideId: toInt(r['id'])))),
              ),
            ),
        ]),
      ),
    );
  }
}
