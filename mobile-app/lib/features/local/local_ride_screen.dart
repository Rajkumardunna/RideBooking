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
import 'road_line.dart';
import '../rides/ride_common.dart';
import '../rides/ride_contact.dart';
import '../support/sos_screen.dart';
import '../home/launch_home.dart' show FirstRideNote;
import 'place_search.dart';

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

/// LocalRide booking: search or pick pickup and drop (address search, current location, saved places, or the map),
/// see the route, distance and fares for BIKE/AUTO/CAB from the backend, then book.
class LocalRideScreen extends StatefulWidget {
  const LocalRideScreen({super.key, this.vehicleType, this.askDrop = false});

  /// Vehicle chosen on the home card (BIKE, AUTO, CAB): selected in the fare list when it is running now.
  final String? vehicleType;

  /// Open the "Where to?" search straight away (home card); pickup is the phone's location meanwhile.
  final bool askDrop;
  @override
  State<LocalRideScreen> createState() => _LocalRideScreenState();
}

class _LocalRideScreenState extends State<LocalRideScreen> {
  final _map = MapController();
  bool _mapReady = false;
  PickedPlace? _pickup;
  PickedPlace? _drop;
  /// Which point a tap on the map sets: null = map taps do nothing (both chosen by search).
  bool? _mapSets;
  /// Road line between pickup and drop, once the server gave it (kept to show all of it on the map).
  List<LatLng> _road = const [];
  Map<String, dynamic>? _estimate;
  String? _estimateError;
  String? _type;
  String _payment = 'CASH';
  bool _busy = false;
  bool _locating = false;

  @override
  void initState() {
    super.initState();
    _type = widget.vehicleType;
    _locate();
    if (widget.askDrop) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _search(false);
      });
    }
  }

  void _move(LatLng p, double zoom) {
    if (_mapReady) _map.move(p, zoom);
  }

  void _fit() {
    if (!_mapReady) return;
    if (_pickup != null && _drop != null) {
      _map.fitCamera(CameraFit.coordinates(
          coordinates: [_pickup!.point, _drop!.point, ..._road], padding: const EdgeInsets.fromLTRB(60, 245, 60, 70), maxZoom: 16));
    } else if ((_pickup ?? _drop) != null) {
      _move((_pickup ?? _drop)!.point, 15);
    }
  }

  Future<void> _locate() async {
    setState(() => _locating = true);
    final p = await currentPosition();
    if (!mounted) return;
    if (p == null) {
      setState(() {
        _locating = false;
        _mapSets ??= true;
      });
      return;
    }
    final here = LatLng(p.latitude, p.longitude);
    final place = await describePoint(context, here);
    if (!mounted) return;
    setState(() {
      _locating = false;
      _pickup = PickedPlace(name: context.tr('current_location'), address: place.address, point: here);
      if (_mapSets == true) _mapSets = null; // keep "tap the map for the drop" when that was just chosen
    });
    _changed();
  }

  /// Opens the address search for pickup ([pickup] = true) or drop.
  Future<void> _search(bool pickup) async {
    final s = context.read<AppState>();
    final here = s.lat == null || s.lng == null ? null : LatLng(s.lat!, s.lng!);
    final picked = await Navigator.push<PickedPlace>(
      context,
      MaterialPageRoute(
        builder: (_) => PlaceSearchScreen(
          title: context.tr(pickup ? 'pickup_where' : 'drop_where'),
          near: (_pickup ?? _drop)?.point ?? here,
        ),
      ),
    );
    if (picked == null || !mounted) return;
    if (picked.name == PlaceSearchScreen.chooseOnMap) {
      setState(() => _mapSets = pickup);
      showInfo(context, context.tr(pickup ? 'tap_map_pickup' : 'tap_map_drop'));
      return;
    }
    setState(() {
      if (pickup) {
        _pickup = picked;
      } else {
        _drop = picked;
      }
      _mapSets = null;
    });
    _changed();
  }

  Future<void> _tap(LatLng p) async {
    final which = _mapSets ?? (_pickup == null ? true : (_drop == null ? false : null));
    if (which == null) return;
    final temp = PickedPlace(name: context.tr('dropped_pin'), address: '', point: p);
    setState(() {
      if (which) {
        _pickup = temp;
      } else {
        _drop = temp;
      }
      _mapSets = which && _drop == null ? false : null;
    });
    _changed(fit: false);
    final named = await describePoint(context, p);
    if (!mounted) return;
    setState(() {
      if (which && _pickup?.point == p) _pickup = named;
      if (!which && _drop?.point == p) _drop = named;
    });
  }

  void _swap() {
    setState(() {
      final t = _pickup;
      _pickup = _drop;
      _drop = t;
    });
    _changed();
  }

  void _changed({bool fit = true}) {
    setState(() {
      _estimate = null;
      _estimateError = null;
      _road = const [];
    });
    if (fit) _fit();
    if (_pickup != null && _drop != null) _getEstimate();
  }

  Future<void> _getEstimate() async {
    final pickup = _pickup!, drop = _drop!;
    setState(() => _busy = true);
    try {
      final st = context.read<AppState>();
      final r = await st.api.post(st.loggedIn ? '/api/localride/estimate' : '/api/public/localride/estimate', {
        'pickupLat': pickup.point.latitude,
        'pickupLng': pickup.point.longitude,
        'dropLat': drop.point.latitude,
        'dropLng': drop.point.longitude,
      });
      if (!mounted || _pickup != pickup || _drop != drop) return;
      setState(() {
        _estimate = r as Map<String, dynamic>;
        final opts = (_estimate!['options'] as List).cast<Map<String, dynamic>>();
        // Keep the chosen vehicle type if it is running now, else the first one that is
        // (outside service hours a type is shown but cannot be chosen).
        final open = opts.where((o) => o['open'] != false).map((o) => '${o['vehicleType']}').toList();
        if (!open.contains(_type)) _type = open.isEmpty ? null : open.first;
      });
    } catch (e) {
      if (mounted) setState(() => _estimateError = errorText(context, e));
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
        'pickupLat': _pickup!.point.latitude,
        'pickupLng': _pickup!.point.longitude,
        'dropLat': _drop!.point.latitude,
        'dropLng': _drop!.point.longitude,
        'pickupAddress': _addressText(_pickup!),
        'dropAddress': _addressText(_drop!),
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
    final cs = Theme.of(context).colorScheme;
    return Scaffold(
      appBar: AppBar(title: const Text('LocalRide')),
      body: Column(children: [
        Expanded(
          child: Stack(children: [
            FlutterMap(
              mapController: _map,
              options: MapOptions(
                initialCenter: _pickup?.point ?? _hyderabad,
                initialZoom: 13,
                onMapReady: () {
                  _mapReady = true;
                  _fit();
                },
                onTap: (_, p) => _tap(p),
              ),
              children: [
                osmTiles(),
                if (_pickup != null && _drop != null)
                  RoadLineLayer(
                    from: _pickup!.point,
                    to: _drop!.point,
                    onRoad: (road) {
                      _road = road;
                      _fit();
                    },
                  ),
                MarkerLayer(markers: [
                  if (_pickup != null) pin(_pickup!.point, RbColors.success, Icons.trip_origin_rounded, context.tr('pickup')),
                  if (_drop != null) pin(_drop!.point, RbColors.danger, Icons.place_rounded, context.tr('drop')),
                ]),
                const MapCredit(),
              ],
            ),
            Positioned(
              left: 12,
              right: 12,
              top: 12,
              child: Card(
                elevation: 3,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(4, 4, 4, 4),
                  child: Row(children: [
                    Expanded(
                      child: Column(children: [
                        _AddressField(
                          key: const Key('pickup_field'),
                          dotColor: RbColors.success,
                          label: context.tr('pickup'),
                          place: _pickup,
                          hint: context.tr(_locating ? 'finding_location' : 'pickup_where'),
                          picking: _mapSets == true,
                          onTap: () => _search(true),
                        ),
                        const Divider(height: 1, indent: 40),
                        _AddressField(
                          key: const Key('drop_field'),
                          dotColor: RbColors.danger,
                          label: context.tr('drop'),
                          place: _drop,
                          hint: context.tr('drop_where'),
                          picking: _mapSets == false,
                          onTap: () => _search(false),
                        ),
                      ]),
                    ),
                    IconButton(
                      tooltip: context.tr('swap'),
                      onPressed: _pickup == null && _drop == null ? null : _swap,
                      icon: const Icon(Icons.swap_vert_rounded),
                    ),
                  ]),
                ),
              ),
            ),
            if (_mapSets != null)
              Positioned(
                left: 24,
                right: 24,
                top: 150,
                child: Material(
                  color: RbColors.ink.withValues(alpha: 0.85),
                  borderRadius: BorderRadius.circular(99),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                    child: Text(context.tr(_mapSets! ? 'tap_map_pickup' : 'tap_map_drop'),
                        textAlign: TextAlign.center, style: const TextStyle(color: Colors.white)),
                  ),
                ),
              ),
            Positioned(
              right: 12,
              bottom: 12,
              child: FloatingActionButton.small(
                heroTag: 'locate',
                tooltip: context.tr('use_my_location'),
                onPressed: _locating ? null : _locate,
                child: _locating
                    ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Icon(Icons.my_location),
              ),
            ),
          ]),
        ),
        SafeArea(
          top: false,
          child: ConstrainedBox(
            constraints: BoxConstraints(maxHeight: MediaQuery.sizeOf(context).height * 0.5),
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(RbSpace.md),
              child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                if (_pickup == null || _drop == null)
                  Text(context.tr(_pickup == null ? 'choose_pickup_help' : 'choose_drop_help'), textAlign: TextAlign.center)
                else if (_estimateError != null) ...[
                  Text(_estimateError!, textAlign: TextAlign.center, style: TextStyle(color: cs.error)),
                  const SizedBox(height: 8),
                  OutlinedButton.icon(onPressed: _busy ? null : _getEstimate, icon: const Icon(Icons.refresh_rounded), label: Text(context.tr('retry'))),
                ] else if (_estimate == null)
                  const Padding(padding: EdgeInsets.all(12), child: Center(child: CircularProgressIndicator()))
                else ...[
                  Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                    const Icon(Icons.route_rounded, size: 18),
                    const SizedBox(width: 6),
                    Flexible(
                      child: Text(
                          '${_estimate!['cityName']} · ${toDouble(_estimate!['distanceKm']).toStringAsFixed(1)} km · ${Fmt.duration(toInt(_estimate!['tripMinutes']))}',
                          key: const Key('route_summary'),
                          textAlign: TextAlign.center,
                          style: const TextStyle(fontWeight: FontWeight.w700)),
                    ),
                  ]),
                  const SizedBox(height: 8),
                  FirstRideNote(text: _estimate?['firstRideText']),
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
                      onInfo: () => showFareBreakdown(context, o['fare'] as Map<String, dynamic>, rates: o['rates'] as Map<String, dynamic>?),
                    ),
                  Padding(
                    padding: const EdgeInsets.only(top: 2, bottom: 6),
                    child: Text(context.tr('fare_estimate_note'), textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
                  ),
                  SegmentedButton<String>(
                    segments: [
                      ButtonSegment(value: 'CASH', icon: const Icon(Icons.payments_outlined), label: Text(context.tr('pay_CASH'))),
                      ButtonSegment(value: 'UPI', icon: const Icon(Icons.qr_code_2), label: Text(context.tr('pay_online'))),
                    ],
                    selected: {_payment},
                    onSelectionChanged: (s) => setState(() => _payment = s.first),
                  ),
                  const SizedBox(height: 8),
                  FilledButton(
                      key: const Key('book_local_ride'),
                      onPressed: _busy || _type == null ? null : _book,
                      child: Text(_type == null ? context.tr('no_vehicle_available') : context.tr('book_ride'))),
                ],
              ]),
            ),
          ),
        ),
      ]),
    );
  }
}

/// One line of the pickup/drop card: coloured dot, the chosen place (or a hint) and its address.
/// Address sent with the booking (the backend keeps up to 250 characters).
String _addressText(PickedPlace p) {
  final a = p.address.isEmpty ? p.name : p.address;
  return a.length > 250 ? a.substring(0, 250) : a;
}

class _AddressField extends StatelessWidget {
  const _AddressField(
      {super.key, required this.dotColor, required this.label, required this.place, required this.hint, required this.picking, required this.onTap});
  final Color dotColor;
  final String label;
  final PickedPlace? place;
  final String hint;
  final bool picking;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).textTheme;
    final p = place;
    return Semantics(
      button: true,
      label: '$label: ${p?.name ?? hint}',
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(12),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
          child: Row(children: [
            Container(width: 12, height: 12, decoration: BoxDecoration(color: dotColor, shape: BoxShape.circle)),
            const SizedBox(width: 16),
            Expanded(
              child: ExcludeSemantics(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(picking ? '$label · ${context.tr('tap_on_map')}' : label, style: t.labelSmall),
                  Text(p?.name ?? hint,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: p == null ? t.bodyLarge?.copyWith(color: Theme.of(context).hintColor) : t.bodyLarge?.copyWith(fontWeight: FontWeight.w600)),
                  if (p != null && p.address.isNotEmpty && p.address != p.name)
                    Text(p.address, maxLines: 1, overflow: TextOverflow.ellipsis, style: t.bodySmall),
                ]),
              ),
            ),
          ]),
        ),
      ),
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
void showFareBreakdown(BuildContext context, Map<String, dynamic> f, {Map<String, dynamic>? rates}) {
  String m(String k) => Fmt.money(toDouble(f[k]));
  showModalBottomSheet<void>(
    context: context,
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(RbSpace.lg),
        child: SingleChildScrollView(child: Column(mainAxisSize: MainAxisSize.min, children: [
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
          if (toDouble(f['firstRideDiscount']) > 0) KeyValueRow(ctx.tr('first_ride_free'), '− ${m('firstRideDiscount')}'),
          const Divider(),
          KeyValueRow(ctx.tr('total'), m('total'), bold: true),
          if (rates != null) ...[
            const SizedBox(height: 12),
            Align(alignment: Alignment.centerLeft, child: Text(ctx.tr('rate_card'), style: Theme.of(ctx).textTheme.titleSmall)),
            KeyValueRow(ctx.tr('base_fare'), Fmt.money(toDouble(rates['baseFare']))),
            KeyValueRow(ctx.tr('per_km'), Fmt.money(toDouble(rates['perKm']))),
            KeyValueRow(ctx.tr('per_minute'), Fmt.money(toDouble(rates['perMinute']))),
            KeyValueRow(ctx.tr('minimum_fare'), Fmt.money(toDouble(rates['minimumFare']))),
          ],
        ])),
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
              RoadLineLayer(from: pickup, to: drop),
              MarkerLayer(markers: [
                pin(pickup, RbColors.success, Icons.trip_origin_rounded, context.tr('pickup')),
                pin(drop, RbColors.danger, Icons.place_rounded, context.tr('drop')),
                if (driver != null) pin(driver, Theme.of(context).colorScheme.primary, vehicleIcon('${r['vehicleType']}'), context.tr('driver')),
              ]),
              const MapCredit(),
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
            if (person != null && const {'ACCEPTED', 'ARRIVED', 'STARTED'}.contains(st)) ...[
              RideContactBar(rideId: widget.rideId, phone: person['phone'] as String?, name: '${person['name'] ?? ''}', driverSide: false),
              const SizedBox(height: 8),
            ],
            FirstRideNote(text: _view!['firstRideText']),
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
            if (person?['userId'] != null && st != 'SEARCHING')
              TextButton.icon(
                  onPressed: () => reportUser(context, userId: toInt(person!['userId']), rideType: 'LOCAL_RIDE', rideId: widget.rideId),
                  icon: const Icon(Icons.report_gmailerrorred_rounded),
                  label: Text(context.tr('report_block'))),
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
