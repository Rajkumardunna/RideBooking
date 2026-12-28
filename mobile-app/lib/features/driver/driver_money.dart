import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../payment/payment_screens.dart';

/// Earnings (GET /api/driver/earnings?period=) with ledger and settlements.
class EarningsScreen extends StatefulWidget {
  const EarningsScreen({super.key});
  @override
  State<EarningsScreen> createState() => _EarningsScreenState();
}

class _EarningsScreenState extends State<EarningsScreen> {
  String _period = 'DAILY';

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('earnings'))),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.all(RbSpace.md),
          child: SegmentedButton<String>(
            segments: [
              for (final p in ['DAILY', 'WEEKLY', 'MONTHLY']) ButtonSegment(value: p, label: Text(context.tr('period_$p'))),
            ],
            selected: {_period},
            onSelectionChanged: (s) => setState(() => _period = s.first),
          ),
        ),
        Expanded(
          child: AsyncView<Map<String, dynamic>>(
            key: ValueKey(_period),
            load: () async => await api.get('/api/driver/earnings', query: {'period': _period}) as Map<String, dynamic>,
            builder: (context, e, reload) {
              String m(String k) => Fmt.money(toDouble(e[k]));
              final entries = ((e['entries'] as List?) ?? const []).cast<Map<String, dynamic>>();
              final settlements = ((e['settlements'] as List?) ?? const []).cast<Map<String, dynamic>>();
              return RefreshIndicator(
                onRefresh: reload,
                child: ListView(padding: const EdgeInsets.symmetric(horizontal: RbSpace.md), children: [
                  InfoCard(
                    child: Column(children: [
                      Text(context.tr('unsettled_balance')),
                      Text(m('unsettledBalance'), style: Theme.of(context).textTheme.headlineMedium),
                    ]),
                  ),
                  InfoCard(
                    child: Column(children: [
                      KeyValueRow(context.tr('completed_rides'), '${e['completedRides'] ?? 0}'),
                      if (toInt(e['unpaidRides']) > 0) KeyValueRow(context.tr('unpaid_rides'), '${e['unpaidRides']}'),
                      KeyValueRow(context.tr('ride_earnings'), m('rideEarnings')),
                      KeyValueRow(context.tr('cash_collected'), m('cashCollected')),
                      KeyValueRow(context.tr('online_earnings'), m('onlineEarnings')),
                      KeyValueRow(context.tr('bonuses'), m('bonuses')),
                      KeyValueRow(context.tr('subscription_paid'), m('subscriptionPaid')),
                      KeyValueRow(context.tr('penalties'), m('refundsAndPenalties')),
                      KeyValueRow(context.tr('adjustments'), m('adjustments')),
                    ]),
                  ),
                  SectionTitle(context.tr('ledger')),
                  if (entries.isEmpty) Text(context.tr('no_entries')),
                  for (final x in entries)
                    ListTile(
                      dense: true,
                      title: Text(context.tr('ledger_${x['entryType']}')),
                      subtitle: Text('${Fmt.dateTime(toDate(x['createdAt']))}${x['note'] == null ? '' : ' · ${x['note']}'}'),
                      trailing: Text(Fmt.money(toDouble(x['amount'])),
                          style: TextStyle(color: toDouble(x['amount']) < 0 ? RbColors.danger : null, fontWeight: FontWeight.w700)),
                    ),
                  SectionTitle(context.tr('settlements')),
                  if (settlements.isEmpty) Text(context.tr('no_settlements')),
                  for (final s in settlements)
                    ListTile(
                      dense: true,
                      title: Text('${Fmt.money(toDouble(s['amount']))} · ${context.tr('period_${s['cycle']}')}'),
                      subtitle: Text('${Fmt.date(toDate(s['periodEnd']))}${s['reference'] == null ? '' : ' · ${s['reference']}'}'),
                      trailing: StatusChip('${s['status']}'),
                    ),
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: RbSpace.md),
                    child: Text(context.tr('payout_manual_note'), style: Theme.of(context).textTheme.bodySmall),
                  ),
                ]),
              );
            },
          ),
        ),
      ]),
    );
  }
}

class SubscriptionScreen extends StatelessWidget {
  const SubscriptionScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('subscription'))),
      body: AsyncView<Map<String, dynamic>>(
        load: () async => await api.get('/api/driver/subscription') as Map<String, dynamic>,
        builder: (context, s, reload) {
          final active = s['active'] as Map<String, dynamic>? ?? {};
          final plans = ((s['plans'] as List?) ?? const []).cast<Map<String, dynamic>>();
          final history = ((s['history'] as List?) ?? const []).cast<Map<String, dynamic>>();
          return ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            InfoCard(
              child: active.isEmpty
                  ? Text(context.tr('no_active_subscription'))
                  : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [Expanded(child: Text('${active['kind']}')), StatusChip('${active['status']}')]),
                      Text(context.tr('valid_till', {'date': Fmt.dateTime(toDate(active['endAt']))})),
                    ]),
            ),
            SectionTitle(context.tr('plans')),
            if (plans.isEmpty) Text(context.tr('no_plans')),
            for (final p in plans)
              Card(
                child: ListTile(
                  title: Text('${p['name']}'),
                  subtitle: Text(context.tr('plan_days', {'days': p['durationDays'], 'trial': p['trialDays']})),
                  trailing: FilledButton.tonal(
                    onPressed: () => _buy(context, p, reload),
                    child: Text(Fmt.money(toDouble(p['amount']))),
                  ),
                ),
              ),
            SectionTitle(context.tr('history')),
            for (final h in history)
              ListTile(
                dense: true,
                title: Text('${h['kind']} · ${Fmt.money(toDouble(h['amount']))}'),
                subtitle: Text('${Fmt.date(toDate(h['startAt']))} – ${Fmt.date(toDate(h['endAt']))}'),
                trailing: StatusChip('${h['status']}'),
              ),
          ]);
        },
      ),
    );
  }

  Future<void> _buy(BuildContext context, Map<String, dynamic> plan, Future<void> Function() reload) async {
    try {
      final p = await context.read<AppState>().api.post('/api/driver/subscription/pay', {'planId': plan['id'], 'method': 'UPI'},
          {'Idempotency-Key': newIdempotencyKey('sub${plan['id']}')});
      if (!context.mounted) return;
      await completeOnlinePayment(context, p as Map<String, dynamic>, '${plan['name']}');
      await reload();
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }
}

class BonusesScreen extends StatelessWidget {
  const BonusesScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('bonuses'))),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ((await api.get('/api/driver/bonuses')) as List).cast<Map<String, dynamic>>(),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_bonuses'),
        builder: (context, list, reload) => ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final b in list)
            Builder(builder: (context) {
              final plan = b['plan'] as Map<String, dynamic>;
              final target = toInt(plan['rideTarget']);
              final done = toInt(b['ridesCounted']);
              return InfoCard(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Row(children: [
                    Expanded(child: Text('${plan['name']}', style: const TextStyle(fontWeight: FontWeight.w700))),
                    StatusChip('${b['status']}'),
                  ]),
                  Text(context.tr('bonus_rule', {'amount': Fmt.money(toDouble(plan['bonusAmount'])), 'rides': target})),
                  const SizedBox(height: 8),
                  LinearProgressIndicator(value: target == 0 ? 0 : (done / target).clamp(0, 1).toDouble()),
                  Text('$done / $target · ${plan['validFrom']} – ${plan['validTo']}', style: Theme.of(context).textTheme.bodySmall),
                ]),
              );
            }),
        ]),
      ),
    );
  }
}

class SettlementCycleScreen extends StatefulWidget {
  const SettlementCycleScreen({super.key, required this.current});
  final String current;
  @override
  State<SettlementCycleScreen> createState() => _SettlementCycleScreenState();
}

class _SettlementCycleScreenState extends State<SettlementCycleScreen> {
  late String _c = widget.current;
  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.tr('settlement_cycle'))),
        body: RadioGroup<String>(
          groupValue: _c,
          onChanged: (v) async {
            if (v == null) return;
            try {
              await context.read<AppState>().api.put('/api/driver/settlement-cycle', {'cycle': v});
              setState(() => _c = v);
            } catch (e) {
              if (context.mounted) showError(context, e);
            }
          },
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            Text(context.tr('settlement_help')),
            for (final c in ['DAILY', 'WEEKLY', 'MONTHLY']) RadioListTile<String>(value: c, title: Text(context.tr('period_$c'))),
          ]),
        ),
      );
}
