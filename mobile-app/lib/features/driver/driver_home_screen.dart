import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/api_client.dart';
import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../rides/ride_common.dart';
import '../support/sos_screen.dart';
import 'driver_friendly.dart';
import 'driver_money.dart';
import 'driver_onboarding.dart';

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

class _DriverDashboardState extends State<DriverDashboard> {
  Timer? _offerTimer;
  Timer? _locTimer;
  Timer? _tick;
  Map<String, dynamic>? _offer;
  Map<String, dynamic>? _current;
  bool _busy = false;
  List<String> _problems = const [];

  Map<String, dynamic> get _p => widget.view['profile'] as Map<String, dynamic>;
  bool get _online => _p['online'] == true;

  @override
  void initState() {
    super.initState();
    _startLoops();
    _checkProblems();
  }

  @override
  void didUpdateWidget(covariant DriverDashboard old) {
    super.didUpdateWidget(old);
    _startLoops();
  }

  @override
  void dispose() {
    _stopLoops();
    super.dispose();
  }

  void _stopLoops() {
    _offerTimer?.cancel();
    _locTimer?.cancel();
    _tick?.cancel();
    _offerTimer = _locTimer = _tick = null;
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
      if (_offer != null && mounted) setState(() {});
    });
    _sendLocation();
    _pollRide();
  }

  Future<void> _checkProblems() async {
    try {
      final r = await context.read<AppState>().api.get('/api/driver/online/check') as Map<String, dynamic>;
      if (mounted) setState(() => _problems = ((r['problems'] as List?) ?? const []).map((e) => '$e').toList());
    } catch (_) {}
  }

  Future<void> _sendLocation() async {
    final pos = await currentPosition();
    if (pos == null || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/driver/location', {'lat': pos.latitude, 'lng': pos.longitude});
    } catch (_) {}
  }

  Future<void> _pollRide() async {
    final api = context.read<AppState>().api;
    try {
      final cur = await api.get('/api/driver/localride/current') as Map<String, dynamic>;
      final off = _online ? await api.get('/api/driver/localride/offer') as Map<String, dynamic> : <String, dynamic>{};
      if (!mounted) return;
      setState(() {
        _current = cur.isEmpty ? null : cur;
        _offer = off.isEmpty ? null : off;
      });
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
      await widget.reload();
      await _checkProblems();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _act(String path, [Object? body]) async {
    try {
      await context.read<AppState>().api.post(path, body);
      await _pollRide();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final sub = widget.view['activeSubscription'] as Map<String, dynamic>?;
    return RefreshIndicator(
      onRefresh: () async {
        await widget.reload();
        await _pollRide();
        await _checkProblems();
      },
      child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
        Card(
          color: _online ? RbColors.success.withValues(alpha: 0.15) : null,
          child: SwitchListTile(
            key: const Key('driver_online'),
            secondary: Icon(_online ? Icons.wifi_tethering : Icons.wifi_tethering_off, size: 32),
            title: Text(context.tr(_online ? 'you_are_online' : 'you_are_offline'), style: Theme.of(context).textTheme.titleMedium),
            subtitle: Text('★ ${toDouble(_p['ratingAvg']).toStringAsFixed(1)} (${_p['ratingCount'] ?? 0})'),
            value: _online,
            onChanged: _busy ? null : _toggleOnline,
          ),
        ),
        if (!_online && _problems.isNotEmpty)
          InfoCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(context.tr('cannot_go_online'), style: const TextStyle(fontWeight: FontWeight.w700)),
              for (final p in _problems) Text('• $p'),
            ]),
          ),
        if (sub != null)
          Padding(
            padding: const EdgeInsets.only(top: 8),
            child: Text(context.tr('subscription_until', {'kind': sub['kind'], 'date': Fmt.date(toDate(sub['endAt']))}),
                style: Theme.of(context).textTheme.bodySmall),
          ),
        if (_offer != null) _offerCard(_offer!),
        if (_current != null) _rideCard(_current!),
        if (_offer == null && _current == null && _online)
          Padding(padding: const EdgeInsets.all(RbSpace.lg), child: Text(context.tr('waiting_for_requests'), textAlign: TextAlign.center)),
        SectionTitle(context.tr('menu')),
        _menu(Icons.alt_route_rounded, context.tr('friendly_trips'), () => const DriverFriendlyTripsScreen()),
        _menu(Icons.account_balance_wallet_outlined, context.tr('earnings'), () => const EarningsScreen()),
        _menu(Icons.workspace_premium_outlined, context.tr('subscription'), () => const SubscriptionScreen()),
        _menu(Icons.emoji_events_outlined, context.tr('bonuses'), () => const BonusesScreen()),
        _menu(Icons.event_repeat_outlined, context.tr('settlement_cycle'), () => SettlementCycleScreen(current: '${_p['settlementCycle']}')),
        _menu(Icons.history_rounded, context.tr('ride_history'), () => const DriverRideHistory()),
        _menu(Icons.folder_open_outlined, context.tr('vehicles_documents'), () => const _DocsPage()),
        const SizedBox(height: 80),
      ]),
    );
  }

  Widget _menu(IconData i, String t, Widget Function() page) => Card(
        child: ListTile(
          leading: Icon(i),
          title: Text(t),
          trailing: const Icon(Icons.chevron_right),
          onTap: () async {
            await Navigator.push(context, MaterialPageRoute(builder: (_) => page()));
            await widget.reload();
          },
        ),
      );

  Widget _offerCard(Map<String, dynamic> o) {
    final left = (toDate(o['expiresAt'])?.difference(DateTime.now()).inSeconds ?? 0).clamp(0, 999);
    final pickup = o['pickup'] as Map? ?? {};
    final drop = o['drop'] as Map? ?? {};
    return Card(
      color: Theme.of(context).colorScheme.primaryContainer,
      child: Padding(
        padding: const EdgeInsets.all(RbSpace.md),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            Expanded(child: Text(context.tr('new_ride_request'), style: Theme.of(context).textTheme.titleLarge)),
            Semantics(
              label: context.tr('seconds_left', {'s': left}),
              child: CircleAvatar(radius: 22, child: Text('$left', style: const TextStyle(fontWeight: FontWeight.w800))),
            ),
          ]),
          const SizedBox(height: 8),
          KeyValueRow(context.tr('estimated_fare'), Fmt.money(toDouble(o['estFare'])), bold: true),
          KeyValueRow(context.tr('to_pickup'), '${toDouble(o['distanceToPickupKm']).toStringAsFixed(1)} km'),
          KeyValueRow(context.tr('trip_distance'), '${toDouble(o['estDistanceKm']).toStringAsFixed(1)} km'),
          KeyValueRow(context.tr('payment'), context.tr('pay_${o['paymentMethod']}')),
          if ('${pickup['address']}' != 'null') Text('${context.tr('pickup')}: ${pickup['address']}'),
          if ('${drop['address']}' != 'null') Text('${context.tr('drop')}: ${drop['address']}'),
          const SizedBox(height: 12),
          Row(children: [
            Expanded(
              child: OutlinedButton(
                  onPressed: left == 0 ? null : () => _act('/api/driver/localride/offers/${o['offerId']}/reject'),
                  child: Text(context.tr('reject'))),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: FilledButton(
                  onPressed: left == 0 ? null : () => _act('/api/driver/localride/offers/${o['offerId']}/accept'),
                  child: Text(context.tr('accept'))),
            ),
          ]),
        ]),
      ),
    );
  }

  Widget _rideCard(Map<String, dynamic> v) {
    final r = v['ride'] as Map<String, dynamic>;
    final id = r['id'];
    final st = '${r['status']}';
    final person = v['person'] as Map<String, dynamic>?;
    return InfoCard(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          Expanded(child: Text('${r['rideRef']}', style: Theme.of(context).textTheme.titleMedium)),
          StatusChip(st),
        ]),
        if (person != null) Text('${context.tr('customer')}: ${person['name'] ?? ''}'),
        KeyValueRow(context.tr('estimated_fare'), Fmt.money(toDouble(r['estFare']))),
        KeyValueRow(context.tr('payment'), context.tr('pay_${r['paymentMethod']}')),
        const SizedBox(height: 8),
        if (st == 'ACCEPTED') FilledButton(onPressed: () => _act('/api/driver/localride/rides/$id/arrived'), child: Text(context.tr('i_have_arrived'))),
        if (st == 'ARRIVED')
          FilledButton(
            onPressed: () async {
              final otp = await promptText(context, title: context.tr('enter_ride_otp'), keyboard: TextInputType.number);
              if (otp != null) await _act('/api/driver/localride/rides/$id/start', {'otp': otp});
            },
            child: Text(context.tr('start_ride')),
          ),
        if (st == 'STARTED')
          FilledButton(
            onPressed: () async {
              if (await confirm(context, context.tr('complete_ride'), context.tr('are_you_sure'))) {
                await _act('/api/driver/localride/rides/$id/complete');
                if (mounted) _afterComplete(toInt(id), '${r['paymentMethod']}');
              }
            },
            child: Text(context.tr('complete_ride')),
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

  Future<void> _afterComplete(int id, String method) async {
    if (method == 'CASH' &&
        await confirm(context, context.tr('cash_collected'), context.tr('cash_collected_question'))) {
      await _act('/api/driver/localride/rides/$id/cash-collected');
    }
    if (mounted) await rateRide(context, 'LOCAL', id);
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
              child: ListTile(
                title: Text('${r['rideRef']} · ${Fmt.money(toDouble(r['finalFare'] ?? r['estFare']))}'),
                subtitle: Text(Fmt.dateTime(toDate(r['requestedAt']))),
                trailing: StatusChip('${r['status']}'),
              ),
            ),
        ]),
      ),
    );
  }
}
