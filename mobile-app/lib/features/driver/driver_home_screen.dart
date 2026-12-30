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
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../home/launch_home.dart' show FirstRideNote;
import '../local/road_line.dart';
import '../local/local_ride_screen.dart' show osmTiles, pin, vehicleIcon;
import '../rides/ride_common.dart';
import '../rides/ride_contact.dart';
import '../support/sos_screen.dart';
import '../support/support_home_screen.dart';
import '../../core/push.dart' show pushMessages;
import 'driver_friendly.dart';
import 'driver_keep_alive.dart';
import 'driver_money.dart';
import 'driver_onboarding.dart';
import 'ride_ring.dart';

/// Driver mode home. Loads /api/driver/profile and shows: start registration, onboarding, or the dashboard.
class DriverHomeScreen extends StatefulWidget {
  const DriverHomeScreen({super.key});
  @override
  State<DriverHomeScreen> createState() => _DriverHomeScreenState();
}

class _DriverHomeScreenState extends State<DriverHomeScreen> {
  Map<String, dynamic>? _view;
  Object? _error;
  bool _notDriver = false;
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = _view == null);
    try {
      final v = await context.read<AppState>().api.get('/api/driver/profile');
      if (!mounted) return;
      setState(() {
        _view = v as Map<String, dynamic>;
        _notDriver = false;
        _error = null;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _notDriver = e.code == 'NOT_A_DRIVER';
        _error = _notDriver ? null : e;
      });
    } catch (e) {
      if (mounted) setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    Widget body;
    if (_loading) {
      body = const LoadingView();
    } else if (_notDriver) {
      body = DriverStartView(onDone: _load);
    } else if (_error != null) {
      body = ErrorView(message: errorText(context, _error!), onRetry: _load);
    } else if ((_view!['profile'] as Map)['status'] != 'APPROVED') {
      body = DriverOnboardingView(view: _view!, reload: _load);
    } else {
      body = DriverDashboard(view: _view!, reload: _load);
    }
    return Scaffold(appBar: AppBar(title: Text(context.tr('driver_mode'))), body: body);
  }
}

class DriverDashboard extends StatefulWidget {
  const DriverDashboard({super.key, required this.view, required this.reload});
  final Map<String, dynamic> view;
  final Future<void> Function() reload;
  @override
  State<DriverDashboard> createState() => _DriverDashboardState();
}

class _DriverDashboardState extends State<DriverDashboard> with WidgetsBindingObserver {
  Timer? _offerTimer;
  Timer? _locTimer;
  Timer? _tick;
  Map<String, dynamic>? _offer;
  Map<String, dynamic>? _current;
  bool _busy = false;
  List<String> _problems = const [];
  int _todayKey = 0;
  // The offer we are ringing for (null = silent). Ringing stops on accept / reject / expiry / leaving the screen.
  Object? _ringingFor;
  // The offer the driver already answered (or whose time is over): never ring for it again.
  Object? _silenced;
  late final _ring = RideRing(server: context.read<AppState>().api.baseUrl);
  Object? _ringSettings;
  // What the phone still blocks: notifications, full_screen, battery (see RideRing.prepare).
  List<String> _ringMissing = const [];
  Timer? _testRing;
  final _scroll = ScrollController();
  Map<String, dynamic>? _myPos;
  final _keepAlive = DriverKeepAlive();
  StreamSubscription<Map<String, dynamic>>? _pushSub;
  DateTime _lastLocSent = DateTime.fromMillisecondsSinceEpoch(0);

  Map<String, dynamic> get _p => widget.view['profile'] as Map<String, dynamic>;
  bool get _online => _p['online'] == true;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // A ride request push while the app is open: check for the offer at once instead of waiting for the next poll.
    _pushSub = pushMessages.stream.listen((d) {
      if (d['type'] == 'RIDE_OFFER' && mounted) _pollRide();
    });
    _startLoops();
    _checkProblems();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    // Back from the phone's settings: the "allow" card must be right. Also picks up a ringtone changed in Admin.
    if (state == AppLifecycleState.resumed) unawaited(_checkProblems());
  }

  @override
  void didUpdateWidget(covariant DriverDashboard old) {
    super.didUpdateWidget(old);
    _startLoops();
  }

  @override
  void dispose() {
    _pushSub?.cancel();
    _stopLoops();
    _testRing?.cancel();
    unawaited(_ring.stop());
    _scroll.dispose();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// New ride request: ring like a phone call until the driver answers, the request is gone or its time is over.
  void _updateRing() {
    final o = _offer;
    final id = o?['offerId'];
    if (id == _ringingFor) return;
    _stopRing();
    if (o == null || id == _silenced) return;
    final left = _secondsLeft(o);
    if (left <= 0) return;
    _testRing?.cancel();
    _testRing = null;
    _ringingFor = id;
    unawaited(_ring.start(
      ring: o['ring'],
      title: context.tr('new_ride_request'),
      text: '${Fmt.money(toDouble(o['estFare']))} · ${toDouble(o['distanceToPickupKm']).toStringAsFixed(1)} km · '
          '${(o['pickup'] as Map?)?['address'] ?? ''}',
      seconds: left,
    ));
    _bringToFront(left);
  }

  /// The request card must be on screen: scroll to it, or offer a way back when another page of the app is open.
  void _bringToFront(int seconds) {
    if (_scroll.hasClients) unawaited(_scroll.animateTo(0, duration: const Duration(milliseconds: 250), curve: Curves.easeOut));
    final route = ModalRoute.of(context);
    if (route == null || route.isCurrent) return;
    final nav = Navigator.of(context);
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        duration: Duration(seconds: seconds),
        content: Text(context.tr('new_ride_request')),
        action: SnackBarAction(label: context.tr('view_request'), onPressed: () => nav.popUntil((r) => r == route)),
      ));
  }

  void _stopRing() {
    if (_ringingFor == null) return;
    _ringingFor = null;
    unawaited(_ring.stop());
    ScaffoldMessenger.maybeOf(context)?.hideCurrentSnackBar();
  }

  int _secondsLeft(Map<String, dynamic> o) => toDate(o['expiresAt'])?.difference(DateTime.now()).inSeconds ?? 0;

  Future<void> _prepareRing() async {
    final missing = await _ring.prepare(_ringSettings);
    if (mounted) setState(() => _ringMissing = missing);
  }

  /// Lets the driver hear the ring: 5 seconds to lock the phone, then 10 seconds of ringing. Tap again to stop.
  void _toggleTestRing() {
    if (_testRing != null) {
      _testRing!.cancel();
      setState(() => _testRing = null);
      if (_ringingFor == null) unawaited(_ring.stop());
      return;
    }
    final title = context.tr('test_ring');
    final text = context.tr('test_ring_text');
    showInfo(context, context.tr('test_ring_hint'));
    setState(() {
      _testRing = Timer(const Duration(seconds: 5), () {
        unawaited(_ring.start(ring: _ringSettings, title: title, text: text, seconds: 10));
        _testRing = Timer(const Duration(seconds: 10), () {
          if (mounted) setState(() => _testRing = null);
        });
      });
    });
  }

  void _stopLoops() {
    _offerTimer?.cancel();
    _locTimer?.cancel();
    _tick?.cancel();
    _offerTimer = _locTimer = _tick = null;
    _keepAlive.stop();
  }

  /// While online: send location every 20 s (backend treats location older than 120 s as stale),
  /// poll for an offer / current ride every 3 s, and redraw the countdown every second.
  void _startLoops() {
    if (!_online) {
      _stopLoops();
      _pollRide();
      return;
    }
    _locTimer ??= Timer.periodic(const Duration(seconds: 20), (_) => _sendLocation());
    _offerTimer ??= Timer.periodic(const Duration(seconds: 3), (_) => _pollRide());
    _tick ??= Timer.periodic(const Duration(seconds: 1), (_) {
      if (_offer == null || !mounted) return;
      if (_secondsLeft(_offer!) <= 0) {
        _silenced = _offer!['offerId'];
        _stopRing();
      }
      setState(() {});
    });
    // Locked phone / other app open: keep location and ride requests (with ring) working.
    // (after this frame: the texts need the screen's language, not available inside initState)
    if (DriverKeepAlive.supported && !_keepAlive.running) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted || !_online) return;
        _keepAlive.start(
          title: context.tr('online_keepalive_title'),
          text: context.tr('online_keepalive_text'),
          onPosition: (p) {
            if (DateTime.now().difference(_lastLocSent).inSeconds >= 15) unawaited(_postLocation(p.latitude, p.longitude));
          },
        );
      });
    }
    _sendLocation();
    _pollRide();
  }

  Future<void> _checkProblems() async {
    try {
      final r = await context.read<AppState>().api.get('/api/driver/online/check') as Map<String, dynamic>;
      if (!mounted) return;
      _ringSettings = r['ring'];
      setState(() => _problems = ((r['problems'] as List?) ?? const []).map((e) => '$e').toList());
    } catch (_) {}
    if (mounted) await _prepareRing();
  }

  Future<void> _sendLocation() async {
    // The keep-alive stream already has a fresh position: no need to ask the GPS again.
    final streamed = _keepAlive.last;
    if (streamed != null && DateTime.now().difference(streamed.timestamp).inSeconds < 30) {
      await _postLocation(streamed.latitude, streamed.longitude);
      return;
    }
    final pos = await currentPosition(quiet: true); // every 20 s: never ask anything
    if (pos == null || !mounted) return;
    await _postLocation(pos.latitude, pos.longitude);
  }

  Future<void> _postLocation(double lat, double lng) async {
    if (!mounted) return;
    _lastLocSent = DateTime.now();
    setState(() => _myPos = {'lat': lat, 'lng': lng});
    try {
      await context.read<AppState>().api.post('/api/driver/location', {'lat': lat, 'lng': lng});
    } catch (_) {}
  }

  Future<void> _pollRide() async {
    final api = context.read<AppState>().api;
    try {
      final cur = await api.get('/api/driver/localride/current') as Map<String, dynamic>;
      final off = _online ? await api.get('/api/driver/localride/offer') as Map<String, dynamic> : <String, dynamic>{};
      if (!mounted) return;
      // Count down with this phone's clock from the seconds the server gives: the phone's time may be wrong.
      final left = off['secondsLeft'];
      if (left is num) off['expiresAt'] = DateTime.now().add(Duration(seconds: left.toInt())).toIso8601String();
      setState(() {
        _current = cur.isEmpty ? null : cur;
        _offer = off.isEmpty ? null : off;
      });
      _updateRing();
    } catch (_) {}
  }

  Future<void> _toggleOnline(bool v) async {
    setState(() => _busy = true);
    try {
      final pos = v ? await currentPosition() : null;
      if (!mounted) return;
      if (v && pos == null) {
        showInfo(context, context.tr('location_needed'));
        return;
      }
      await context.read<AppState>().api.post('/api/driver/online', {'online': v, 'lat': ?pos?.latitude, 'lng': ?pos?.longitude});
      if (v) await _ring.askNotifications();
      await widget.reload();
      await _checkProblems();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// The server's answer, or null when it failed (the error is shown).
  Future<Object?> _act(String path, [Object? body]) async {
    // Quiet at once, also when a poll that started before the tap still brings the same request.
    final answered = _offer?['offerId'];
    _silenced = answered;
    _stopRing();
    try {
      final Object? answer = await context.read<AppState>().api.post(path, body);
      await _pollRide();
      return answer;
    } catch (e) {
      if (!mounted) return null;
      // Not sent (no network): the request is still open, so ring again.
      if (answered != null && (e is! ApiException || e.status == 0) && _silenced == answered) _silenced = null;
      showError(context, e);
      return null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final sub = widget.view['activeSubscription'] as Map<String, dynamic>?;
    final t = Theme.of(context).textTheme;
    return RefreshIndicator(
      onRefresh: () async {
        await widget.reload();
        await _pollRide();
        await _checkProblems();
        if (mounted) setState(() => _todayKey++);
      },
      child: ListView(controller: _scroll, padding: const EdgeInsets.fromLTRB(RbSpace.md, RbSpace.sm, RbSpace.md, RbSpace.md), children: [
        _statusHero(),
        if (!_online && _problems.isNotEmpty) ...[
          const SizedBox(height: RbSpace.sm),
          Container(
            padding: const EdgeInsets.all(RbSpace.md),
            decoration: BoxDecoration(color: RbColors.warning.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(16)),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const Icon(Icons.error_outline_rounded, color: RbColors.warning),
                const SizedBox(width: 8),
                Expanded(child: Text(context.tr('cannot_go_online'), style: const TextStyle(fontWeight: FontWeight.w700))),
              ]),
              const SizedBox(height: 6),
              for (final p in _problems) Text('• $p'),
            ]),
          ),
        ],
        const SizedBox(height: RbSpace.md),
        _TodayStrip(key: ValueKey('today$_todayKey'), rating: toDouble(_p['ratingAvg']), ratingCount: toInt(_p['ratingCount'])),
        if (sub != null)
          Padding(
            padding: const EdgeInsets.only(top: 8, left: 4),
            child: Text(context.tr('subscription_until', {'kind': sub['kind'], 'date': Fmt.date(toDate(sub['endAt']))}), style: t.bodySmall),
          ),
        if (_offer != null) ...[const SizedBox(height: RbSpace.md), _offerCard(_offer!)],
        if (_online && _offer == null && _current == null) ...[const SizedBox(height: RbSpace.md), _ringCard()],
        if (_current != null) ...[const SizedBox(height: RbSpace.md), _rideCard(_current!)],
        if (_offer == null && _current == null && _online)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: RbSpace.lg),
            child: Column(children: [
              const SizedBox(width: 28, height: 28, child: CircularProgressIndicator(strokeWidth: 2.5)),
              const SizedBox(height: 12),
              Text(context.tr('waiting_for_requests'), textAlign: TextAlign.center, style: t.bodyLarge),
            ]),
          ),
        SectionTitle(context.tr('menu')),
        GridView.count(
          crossAxisCount: 2,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          mainAxisSpacing: 10,
          crossAxisSpacing: 10,
          childAspectRatio: 2.3,
          children: [
            _menu(Icons.account_balance_wallet_outlined, context.tr('earnings'), () => const EarningsScreen()),
            _menu(Icons.history_rounded, context.tr('ride_history'), () => const DriverRideHistory()),
            _menu(Icons.alt_route_rounded, context.tr('friendly_trips'), () => const DriverFriendlyTripsScreen()),
            _menu(Icons.folder_open_outlined, context.tr('vehicles_documents'), () => const _DocsPage()),
            _menu(Icons.workspace_premium_outlined, context.tr('subscription'), () => const SubscriptionScreen()),
            _menu(Icons.emoji_events_outlined, context.tr('bonuses'), () => const BonusesScreen()),
            _menu(Icons.event_repeat_outlined, context.tr('settlement_cycle'), () => SettlementCycleScreen(current: '${_p['settlementCycle']}')),
            _menu(Icons.support_agent_rounded, context.tr('support'), () => const SupportHomeScreen()),
          ],
        ),
        const SizedBox(height: 80),
      ]),
    );
  }

  /// Big, touch-friendly online/offline control.
  Widget _statusHero() {
    final on = _online;
    return AnimatedContainer(
      duration: const Duration(milliseconds: 300),
      padding: const EdgeInsets.all(RbSpace.md + 2),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(24),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: on ? const [Color(0xFF0F7A4C), Color(0xFF1E9E5A)] : const [RbColors.ink, RbColors.inkSoft],
        ),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          Container(
            width: 12,
            height: 12,
            decoration: BoxDecoration(
              color: on ? const Color(0xFF7CF0B0) : const Color(0xFF8A97AA),
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(context.tr(on ? 'you_are_online' : 'you_are_offline'),
                style: const TextStyle(color: Colors.white, fontSize: 20, fontWeight: FontWeight.w800)),
          ),
          Icon(on ? Icons.wifi_tethering : Icons.wifi_tethering_off, color: Colors.white, size: 28),
        ]),
        const SizedBox(height: 4),
        Text(context.tr(on ? 'driver_online_hint' : 'driver_offline_hint'), style: const TextStyle(color: Color(0xFFD5DEEA))),
        const SizedBox(height: RbSpace.md),
        SizedBox(
          height: 56,
          child: FilledButton.icon(
            key: const Key('driver_online'),
            style: FilledButton.styleFrom(
              backgroundColor: on ? Colors.white : const Color(0xFF1E9E5A),
              foregroundColor: on ? RbColors.ink : Colors.white,
            ),
            onPressed: _busy ? null : () => _toggleOnline(!on),
            icon: _busy
                ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.5))
                : Icon(on ? Icons.pause_circle_outline_rounded : Icons.power_settings_new_rounded),
            label: Text(context.tr(on ? 'go_offline' : 'go_online')),
          ),
        ),
      ]),
    );
  }

  /// Ride request ring: what the phone still blocks (with a button to allow it) and a test.
  Widget _ringCard() => InfoCard(
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          for (final kind in _ringMissing)
            Row(children: [
              const Icon(Icons.notifications_off_outlined, color: RbColors.warning),
              const SizedBox(width: 10),
              Expanded(child: Text(context.tr('ring_missing_$kind'))),
              TextButton(
                key: Key('ring_allow_$kind'),
                onPressed: () => _ring.openSettings(kind),
                child: Text(context.tr('allow')),
              ),
            ]),
          TextButton.icon(
            key: const Key('test_ring'),
            onPressed: _toggleTestRing,
            icon: Icon(_testRing == null ? Icons.notifications_active_outlined : Icons.stop_circle_outlined),
            label: Text(context.tr(_testRing == null ? 'test_ring' : 'stop_ring')),
          ),
        ]),
      );

  Widget _menu(IconData i, String t, Widget Function() page) => InfoCard(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
        onTap: () async {
          await Navigator.push(context, MaterialPageRoute(builder: (_) => page()));
          await widget.reload();
        },
        child: Row(children: [
          Icon(i, color: Theme.of(context).colorScheme.primary),
          const SizedBox(width: 10),
          Expanded(child: Text(t, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w600))),
        ]),
      );

  Widget _offerCard(Map<String, dynamic> o) {
    final left = (toDate(o['expiresAt'])?.difference(DateTime.now()).inSeconds ?? 0).clamp(0, 999);
    final total = toInt(o['timeoutSeconds']) > 0 ? toInt(o['timeoutSeconds']) : 30;
    final pickup = o['pickup'] as Map? ?? {};
    final drop = o['drop'] as Map? ?? {};
    final cs = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.all(RbSpace.md),
      decoration: BoxDecoration(
        color: Theme.of(context).cardTheme.color,
        borderRadius: BorderRadius.circular(24),
        border: Border.all(color: cs.primary, width: 2),
        boxShadow: RbShadow.raised,
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          Expanded(child: Text(context.tr('new_ride_request'), style: Theme.of(context).textTheme.titleLarge)),
          Semantics(
            label: context.tr('seconds_left', {'s': left}),
            child: SizedBox(
              width: 52,
              height: 52,
              child: Stack(alignment: Alignment.center, children: [
                CircularProgressIndicator(value: (left / total).clamp(0.0, 1.0), strokeWidth: 5),
                Text('$left', style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18)),
              ]),
            ),
          ),
        ]),
        const SizedBox(height: 4),
        Text(context.tr('estimated_fare'), style: Theme.of(context).textTheme.bodySmall),
        Text(Fmt.money(toDouble(o['estFare'])), style: Theme.of(context).textTheme.headlineMedium),
        FirstRideNote(text: o['firstRideText']),
        const SizedBox(height: 8),
        _routeLine(Icons.radio_button_checked_rounded, RbColors.success, context.tr('pickup'),
            '${pickup['address'] ?? ''}', '${toDouble(o['distanceToPickupKm']).toStringAsFixed(1)} km'),
        _routeLine(Icons.location_on_rounded, RbColors.danger, context.tr('drop'),
            '${drop['address'] ?? ''}', '${toDouble(o['estDistanceKm']).toStringAsFixed(1)} km'),
        KeyValueRow(context.tr('payment'), context.tr('pay_${o['paymentMethod']}')),
        const SizedBox(height: 12),
        Row(children: [
          Expanded(
            child: SizedBox(
              height: 56,
              child: OutlinedButton(
                  onPressed: left == 0 ? null : () => _act('/api/driver/localride/offers/${o['offerId']}/reject'),
                  child: Text(context.tr('reject'))),
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            flex: 2,
            child: SizedBox(
              height: 56,
              child: FilledButton(
                  onPressed: left == 0 ? null : () => _act('/api/driver/localride/offers/${o['offerId']}/accept'),
                  child: Text(context.tr('accept'))),
            ),
          ),
        ]),
      ]),
    );
  }

  Widget _routeLine(IconData icon, Color color, String label, String address, String km) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Icon(icon, color: color, size: 20),
          const SizedBox(width: 10),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(label, style: Theme.of(context).textTheme.bodySmall),
              Text(address.isEmpty || address == 'null' ? '—' : address, style: const TextStyle(fontWeight: FontWeight.w600)),
            ]),
          ),
          Text(km, style: const TextStyle(fontWeight: FontWeight.w700)),
        ]),
      );

  Widget _rideCard(Map<String, dynamic> v) {
    final r = v['ride'] as Map<String, dynamic>;
    final id = r['id'];
    final st = '${r['status']}';
    final person = v['person'] as Map<String, dynamic>?;
    const steps = ['ACCEPTED', 'ARRIVED', 'STARTED', 'COMPLETED'];
    final at = steps.indexOf(st);
    final cs = Theme.of(context).colorScheme;
    return InfoCard(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          Expanded(child: Text(context.tr('current_trip'), style: Theme.of(context).textTheme.titleMedium)),
          StatusChip(st),
        ]),
        Text('${r['rideRef']}', style: Theme.of(context).textTheme.bodySmall),
        const SizedBox(height: 12),
        Row(children: [
          for (var i = 0; i < steps.length; i++) ...[
            Expanded(
              child: Column(children: [
                Container(
                  height: 6,
                  decoration: BoxDecoration(
                    color: i <= at ? cs.primary : cs.primary.withValues(alpha: 0.15),
                    borderRadius: BorderRadius.circular(99),
                  ),
                ),
                const SizedBox(height: 4),
                Text(context.tr('step_${steps[i]}'), style: Theme.of(context).textTheme.bodySmall, textAlign: TextAlign.center),
              ]),
            ),
            if (i < steps.length - 1) const SizedBox(width: 4),
          ],
        ]),
        const SizedBox(height: 12),
        _tripMap(r, person),
        const SizedBox(height: 8),
        _routeLine(Icons.radio_button_checked_rounded, RbColors.success, context.tr('pickup'), '${r['pickupAddress'] ?? ''}', ''),
        _routeLine(Icons.location_on_rounded, RbColors.danger, context.tr('drop'), '${r['dropAddress'] ?? ''}', ''),
        const SizedBox(height: 8),
        SizedBox(
          height: 48,
          child: FilledButton.tonalIcon(
            key: const Key('driver_navigate'),
            onPressed: () => st == 'STARTED'
                ? navigateTo(context, toDouble(r['dropLat']), toDouble(r['dropLng']))
                : navigateTo(context, toDouble(r['pickupLat']), toDouble(r['pickupLng'])),
            icon: const Icon(Icons.navigation_rounded),
            label: Text(context.tr(st == 'STARTED' ? 'navigate_to_drop' : 'navigate_to_pickup')),
          ),
        ),
        const SizedBox(height: 12),
        if (person != null) KeyValueRow(context.tr('customer'), '${person['name'] ?? ''}'),
        if (person != null) ...[
          const SizedBox(height: 4),
          RideContactBar(rideId: toInt(id), phone: person['phone'] as String?, name: '${person['name'] ?? ''}', driverSide: true),
        ],
        if (person?['userId'] != null)
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: TextButton.icon(
                onPressed: () => reportUser(context, userId: toInt(person!['userId']), rideType: 'LOCAL_RIDE', rideId: toInt(id)),
                icon: const Icon(Icons.report_gmailerrorred_rounded),
                label: Text(context.tr('report_block'))),
          ),
        FirstRideNote(text: v['firstRideText']),
        KeyValueRow(context.tr('estimated_fare'), Fmt.money(toDouble(r['estFare']))),
        KeyValueRow(context.tr('payment'), context.tr('pay_${r['paymentMethod']}')),
        const SizedBox(height: 8),
        if (st == 'ACCEPTED')
          SizedBox(
            height: 56,
            child: FilledButton(onPressed: () => _act('/api/driver/localride/rides/$id/arrived'), child: Text(context.tr('i_have_arrived'))),
          ),
        if (st == 'ARRIVED')
          SizedBox(
            height: 56,
            child: FilledButton(
              onPressed: () async {
                final otp = await promptText(context, title: context.tr('enter_ride_otp'), keyboard: TextInputType.number);
                if (otp != null) await _act('/api/driver/localride/rides/$id/start', {'otp': otp});
              },
              child: Text(context.tr('start_ride')),
            ),
          ),
        if (st == 'STARTED')
          SizedBox(
            height: 56,
            child: FilledButton(
              onPressed: () async {
                if (await confirm(context, context.tr('complete_ride'), context.tr('are_you_sure'))) {
                  final done = await _act('/api/driver/localride/rides/$id/complete');
                  // A free first ride is already settled: no cash to confirm.
                  final paid = done is Map && done['paymentStatus'] == 'PAID';
                  if (mounted) _afterComplete(toInt(id), paid ? 'PAID' : '${r['paymentMethod']}');
                }
              },
              child: Text(context.tr('complete_ride')),
            ),
          ),
        if (st == 'ACCEPTED' || st == 'ARRIVED')
          TextButton(
            onPressed: () async {
              final reason = await promptText(context, title: context.tr('cancel_reason'));
              if (reason != null) await _act('/api/driver/localride/rides/$id/cancel', {'reason': reason});
            },
            child: Text(context.tr('cancel_ride_penalty')),
          ),
      ]),
    );
  }

  /// Small live map: the driver (this phone), pickup and drop.
  Widget _tripMap(Map<String, dynamic> r, Map<String, dynamic>? person) {
    final pickup = LatLng(toDouble(r['pickupLat']), toDouble(r['pickupLng']));
    final drop = LatLng(toDouble(r['dropLat']), toDouble(r['dropLng']));
    LatLng? me;
    if (_myPos != null) {
      me = LatLng(toDouble(_myPos!['lat']), toDouble(_myPos!['lng']));
    } else if (person?['driverLat'] != null) {
      me = LatLng(toDouble(person!['driverLat']), toDouble(person['driverLng']));
    }
    final started = r['status'] == 'STARTED';
    final pts = [?me, started ? drop : pickup];
    final fit = pts.length > 1 && (pts[0].latitude != pts[1].latitude || pts[0].longitude != pts[1].longitude);
    return ClipRRect(
      borderRadius: BorderRadius.circular(16),
      child: SizedBox(
        height: 200,
        child: FlutterMap(
          key: ValueKey('trip_map_${r['id']}_${r['status']}'),
          options: MapOptions(
            initialCenter: me ?? pickup,
            initialZoom: 15,
            initialCameraFit: fit ? CameraFit.coordinates(coordinates: pts, padding: const EdgeInsets.all(40), maxZoom: 17) : null,
          ),
          children: [
            osmTiles(),
            RoadLineLayer(from: pickup, to: drop),
            MarkerLayer(markers: [
              pin(pickup, RbColors.success, Icons.trip_origin_rounded, context.tr('pickup')),
              pin(drop, RbColors.danger, Icons.place_rounded, context.tr('drop')),
              if (me != null) pin(me, Theme.of(context).colorScheme.primary, vehicleIcon('${r['vehicleType']}'), context.tr('you')),
            ]),
            const MapCredit(),
          ],
        ),
      ),
    );
  }

  Future<void> _afterComplete(int id, String method) async {
    if (method == 'CASH' &&
        await confirm(context, context.tr('cash_collected'), context.tr('cash_collected_question'))) {
      await _act('/api/driver/localride/rides/$id/cash-collected');
    }
    if (mounted) await rateRide(context, 'LOCAL', id);
  }
}

/// Today's earnings and rating at a glance.
class _TodayStrip extends StatelessWidget {
  const _TodayStrip({super.key, required this.rating, required this.ratingCount});
  final double rating;
  final int ratingCount;
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return FutureBuilder<dynamic>(
      future: api.get('/api/driver/earnings', query: {'period': 'DAILY'}).catchError((_) => null),
      builder: (context, snap) {
        final e = snap.data is Map ? snap.data as Map : const {};
        Widget tile(IconData icon, String label, String value) => Expanded(
              child: InfoCard(
                padding: const EdgeInsets.all(12),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Icon(icon, size: 20, color: Theme.of(context).colorScheme.primary),
                  const SizedBox(height: 6),
                  FittedBox(
                    fit: BoxFit.scaleDown,
                    alignment: Alignment.centerLeft,
                    child: Text(value, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                  ),
                  Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: Theme.of(context).textTheme.bodySmall),
                ]),
              ),
            );
        return Row(children: [
          tile(Icons.currency_rupee_rounded, context.tr('today_earnings'), Fmt.money(toDouble(e['rideEarnings']))),
          const SizedBox(width: 10),
          tile(Icons.flag_outlined, context.tr('today_rides'), '${e['completedRides'] ?? 0}'),
          const SizedBox(width: 10),
          tile(Icons.star_rounded, context.tr('rating'), ratingCount == 0 ? '—' : rating.toStringAsFixed(1)),
        ]);
      },
    );
  }
}

class _DocsPage extends StatelessWidget {
  const _DocsPage();
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('vehicles_documents'))),
      body: AsyncView<Map<String, dynamic>>(
        load: () async => await api.get('/api/driver/profile') as Map<String, dynamic>,
        builder: (context, v, reload) => ListView(
          padding: const EdgeInsets.all(RbSpace.md),
          children: [DriverDocsAndVehicles(view: v, reload: reload)],
        ),
      ),
    );
  }
}

class DriverRideHistory extends StatelessWidget {
  const DriverRideHistory({super.key});

  /// Finished, but no payment is recorded: such a ride is not in the earnings yet.
  static bool _unpaid(Map<String, dynamic> r) => r['status'] == 'COMPLETED' && r['paymentStatus'] != 'PAID';

  /// For a driver who closed the cash question at the end of the ride.
  Future<void> _cashCollected(BuildContext context, Map<String, dynamic> r, Future<void> Function() reload) async {
    final api = context.read<AppState>().api;
    if (!await confirm(context, context.tr('cash_collected'), context.tr('cash_collected_question'))) return;
    try {
      await api.post('/api/driver/localride/rides/${r['id']}/cash-collected');
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
    await reload();
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('ride_history'))),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ApiClient.items(await api.get('/api/driver/localride/rides')),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_local_rides'),
        builder: (context, list, reload) => ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final r in list)
            Card(
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                ListTile(
                  title: Text('${r['rideRef']} · ${Fmt.money(toDouble(r['finalFare'] ?? r['estFare']))}'),
                  // The final fare uses the real distance and time, so it can differ from the one in the ride alert.
                  subtitle: Text([
                    Fmt.dateTime(toDate(r['requestedAt'])),
                    if (r['finalFare'] != null && toDouble(r['finalFare']) != toDouble(r['estFare']))
                      '${context.tr('estimated_fare')}: ${Fmt.money(toDouble(r['estFare']))}',
                    if (_unpaid(r)) context.tr('not_paid_yet'),
                  ].join('\n')),
                  trailing: StatusChip('${r['status']}'),
                ),
                if (_unpaid(r))
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
                    child: OutlinedButton(onPressed: () => _cashCollected(context, r, reload), child: Text(context.tr('cash_collected'))),
                  ),
              ]),
            ),
        ]),
      ),
    );
  }
}
