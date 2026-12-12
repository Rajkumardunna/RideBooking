import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../payment/payment_screens.dart';

/// Customer's bus bookings (GET /api/bus/bookings).
class MyBookingsList extends StatelessWidget {
  const MyBookingsList({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return AsyncView<List<Map<String, dynamic>>>(
      load: () async => ((await api.get('/api/bus/bookings')) as List).cast<Map<String, dynamic>>(),
      isEmpty: (l) => l.isEmpty,
      emptyText: context.tr('no_bookings'),
      emptyIcon: Icons.confirmation_number_outlined,
      builder: (context, list, reload) => RefreshIndicator(
        onRefresh: reload,
        child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          Align(
            alignment: Alignment.centerRight,
            child: TextButton.icon(
              onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => const ResaleMarketScreen())),
              icon: const Icon(Icons.storefront_outlined),
              label: Text(context.tr('resale_market')),
            ),
          ),
          for (final b in list)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: InfoCard(
                onTap: () async {
                  await Navigator.push(context, MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: toInt(b['id']))));
                  await reload();
                },
                child: _BookingHeader(b: b),
              ),
            ),
        ]),
      ),
    );
  }
}

class _BookingHeader extends StatelessWidget {
  const _BookingHeader({required this.b});
  final Map<String, dynamic> b;
  @override
  Widget build(BuildContext context) {
    final t = b['trip'] as Map<String, dynamic>? ?? {};
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Row(children: [
        Expanded(child: Text('${t['fromCity']} → ${t['toCity']}', style: Theme.of(context).textTheme.titleMedium)),
        StatusChip('${b['status']}'),
      ]),
      Text('${Fmt.dateTime(toDate(t['departureAt']))} · ${t['operatorName'] ?? ''}'),
      Text('${b['bookingRef']} · ${Fmt.money(toDouble(b['totalAmount']))}', style: Theme.of(context).textTheme.bodySmall),
    ]);
  }
}

/// One booking: e-tickets with QR, payment, tracking, cancel (full/partial with refund preview), rating, resale.
class BookingDetailScreen extends StatefulWidget {
  const BookingDetailScreen({super.key, required this.bookingId});
  final int bookingId;
  @override
  State<BookingDetailScreen> createState() => _BookingDetailScreenState();
}

class _BookingDetailScreenState extends State<BookingDetailScreen> {
  int _v = 0;

  void _refresh() => setState(() => _v++);

  Future<void> _pay(Map<String, dynamic> b) async {
    final api = context.read<AppState>().api;
    try {
      final p = await api.post('/api/bus/bookings/${b['id']}/pay', {'method': 'UPI'}, {'Idempotency-Key': newIdempotencyKey('bus${b['id']}')});
      if (!mounted) return;
      await completeOnlinePayment(context, p as Map<String, dynamic>, '${b['bookingRef']}');
      _refresh();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _cancel(Map<String, dynamic> b) async {
    final pax = ((b['passengers'] as List?) ?? const []).cast<Map<String, dynamic>>().where((p) => p['status'] == 'CONFIRMED').toList();
    final chosen = <int>{for (final p in pax) toInt(p['id'])};
    final api = context.read<AppState>().api;
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, set) => AlertDialog(
          title: Text(ctx.tr('cancel_tickets')),
          content: Column(mainAxisSize: MainAxisSize.min, children: [
            for (final p in pax)
              CheckboxListTile(
                value: chosen.contains(toInt(p['id'])),
                title: Text('${p['seatNumber']} · ${p['name']}'),
                onChanged: (v) => set(() => v == true ? chosen.add(toInt(p['id'])) : chosen.remove(toInt(p['id']))),
              ),
          ]),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('cancel'))),
            FilledButton(
                style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
                onPressed: chosen.isEmpty ? null : () => Navigator.pop(ctx, true),
                child: Text(ctx.tr('see_refund'))),
          ],
        ),
      ),
    );
    if (ok != true || !mounted) return;
    try {
      final body = {'passengerIds': chosen.toList()};
      final pv = await api.post('/api/bus/bookings/${b['id']}/cancel/preview', body) as Map<String, dynamic>;
      if (!mounted) return;
      final sure = await confirm(context, context.tr('cancel_tickets'),
          context.tr('refund_preview', {'amount': Fmt.money(toDouble(pv['totalRefund'])), 'hours': toDouble(pv['hoursBeforeDeparture']).round()}));
      if (!sure || !mounted) return;
      final reason = await promptText(context, title: context.tr('cancel_reason'), requiredField: false);
      if (reason == null) return;
      final r = await api.post('/api/bus/bookings/${b['id']}/cancel', {...body, 'reason': reason}) as Map<String, dynamic>;
      if (mounted) showInfo(context, context.tr('refund_started', {'amount': Fmt.money(toDouble(r['totalRefund'])), 'status': r['refundStatus']}));
      _refresh();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _listForResale(Map<String, dynamic> p) async {
    final price = await promptText(context,
        title: context.tr('resale_price'), keyboard: TextInputType.number, initial: toDouble(p['fare']).toStringAsFixed(0));
    final v = double.tryParse(price ?? '');
    if (v == null || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/bus/resale', {'passengerId': p['id'], 'askingPrice': v});
      if (mounted) showInfo(context, context.tr('listed_for_resale'));
      _refresh();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  Future<void> _rate(Map<String, dynamic> b) async {
    int stars = 5;
    final c = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, set) => AlertDialog(
          title: Text(ctx.tr('rate')),
          content: Column(mainAxisSize: MainAxisSize.min, children: [
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              for (var i = 1; i <= 5; i++)
                IconButton(
                  tooltip: '$i',
                  onPressed: () => set(() => stars = i),
                  icon: Icon(i <= stars ? Icons.star_rounded : Icons.star_outline_rounded, color: Colors.amber, size: 32),
                ),
            ]),
            TextField(controller: c, decoration: InputDecoration(hintText: ctx.tr('comment_optional'))),
          ]),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('cancel'))),
            FilledButton(
                style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
                onPressed: () => Navigator.pop(ctx, true),
                child: Text(ctx.tr('submit'))),
          ],
        ),
      ),
    );
    if (ok != true || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/bus/bookings/${b['id']}/rating', {'rating': stars, 'comment': c.text.trim()});
      if (mounted) showInfo(context, context.tr('thanks_rating'));
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('booking'))),
      body: AsyncView<Map<String, dynamic>>(
        key: ValueKey(_v),
        load: () async => await api.get('/api/bus/bookings/${widget.bookingId}') as Map<String, dynamic>,
        builder: (context, b, reload) {
          final t = b['trip'] as Map<String, dynamic>? ?? {};
          final pax = ((b['passengers'] as List?) ?? const []).cast<Map<String, dynamic>>();
          final st = '${b['status']}';
          final departed = (toDate(t['departureAt']) ?? DateTime.now()).isBefore(DateTime.now());
          return RefreshIndicator(
            onRefresh: reload,
            child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
              InfoCard(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  _BookingHeader(b: b),
                  const Divider(),
                  KeyValueRow(context.tr('bus'), '${t['busName'] ?? ''} ${t['busNumber'] ?? ''}'),
                  KeyValueRow(context.tr('boarding_point'), '${t['boardingPoint'] ?? '-'}'),
                  KeyValueRow(context.tr('dropping_point'), '${t['droppingPoint'] ?? '-'}'),
                  KeyValueRow(context.tr('trip_status'), '${t['tripStatus'] ?? ''}'),
                  if (toInt(t['delayMinutes']) > 0) KeyValueRow(context.tr('delay'), '${t['delayMinutes']} min'),
                  KeyValueRow(context.tr('payment'), '${b['paymentStatus'] ?? '-'}'),
                  if (toDouble(b['refundedAmount']) > 0) KeyValueRow(context.tr('refunded'), Fmt.money(toDouble(b['refundedAmount']))),
                ]),
              ),
              if (st == 'PENDING_PAYMENT')
                FilledButton(onPressed: () => _pay(b), child: Text(context.tr('pay_now'))),
              if (st == 'CONFIRMED' || st == 'PARTIALLY_CANCELLED')
                Wrap(spacing: 8, children: [
                  OutlinedButton.icon(
                    onPressed: () => Navigator.push(context, MaterialPageRoute(builder: (_) => BusTrackingScreen(bookingId: widget.bookingId))),
                    icon: const Icon(Icons.gps_fixed),
                    label: Text(context.tr('track_bus')),
                  ),
                  if (!departed)
                    OutlinedButton.icon(onPressed: () => _cancel(b), icon: const Icon(Icons.cancel_outlined), label: Text(context.tr('cancel_tickets'))),
                  if (departed) OutlinedButton.icon(onPressed: () => _rate(b), icon: const Icon(Icons.star_outline), label: Text(context.tr('rate'))),
                ]),
              SectionTitle(context.tr('e_tickets')),
              for (final p in pax) _ticket(context, p, !departed && st != 'PENDING_PAYMENT'),
            ]),
          );
        },
      ),
    );
  }

  Widget _ticket(BuildContext context, Map<String, dynamic> p, bool canResell) {
    final valid = p['status'] == 'CONFIRMED' && p['qrValid'] == true && p['qrToken'] != null;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(RbSpace.md),
        child: Column(children: [
          Row(children: [
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text('${p['name']} (${p['age']}, ${context.tr('gender_${p['gender']}')})', style: const TextStyle(fontWeight: FontWeight.w700)),
                Text('${context.tr('seat')} ${p['seatNumber']} · ${Fmt.money(toDouble(p['fare']))}'),
                if (p['ticketNo'] != null) Text('${context.tr('ticket_no')}: ${p['ticketNo']}', style: Theme.of(context).textTheme.bodySmall),
                if (p['boardedAt'] != null) Text(context.tr('boarded_at', {'time': Fmt.dateTime(toDate(p['boardedAt']))})),
              ]),
            ),
            StatusChip('${p['status']}'),
          ]),
          if (valid) ...[
            const SizedBox(height: 12),
            Semantics(
              label: context.tr('ticket_qr'),
              child: Container(
                color: Colors.white,
                padding: const EdgeInsets.all(8),
                child: QrImageView(data: 'RBT:${p['qrToken']}', size: 180, backgroundColor: Colors.white),
              ),
            ),
            Text(context.tr('show_qr_at_boarding'), style: Theme.of(context).textTheme.bodySmall),
          ],
          if (p['listedForResale'] == true) Text(context.tr('listed_for_resale'), style: const TextStyle(color: RbColors.warning)),
          if (valid && canResell && p['listedForResale'] != true && p['boardedAt'] == null)
            TextButton(onPressed: () => _listForResale(p), child: Text(context.tr('sell_ticket'))),
        ]),
      ),
    );
  }
}

class BusTrackingScreen extends StatelessWidget {
  const BusTrackingScreen({super.key, required this.bookingId});
  final int bookingId;
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('track_bus'))),
      body: AsyncView<Map<String, dynamic>>(
        load: () async => await api.get('/api/bus/bookings/$bookingId/tracking') as Map<String, dynamic>,
        builder: (context, t, reload) => RefreshIndicator(
          onRefresh: reload,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            InfoCard(
              child: Column(children: [
                KeyValueRow(context.tr('trip_status'), '${t['status']}'),
                if (toInt(t['delayMinutes']) > 0) KeyValueRow(context.tr('delay'), '${t['delayMinutes']} min'),
                if (t['statusMessage'] != null) Text('${t['statusMessage']}'),
                KeyValueRow(context.tr('departure'), Fmt.dateTime(toDate(t['departureAt']))),
                KeyValueRow(context.tr('expected_arrival'), Fmt.dateTime(toDate(t['expectedArrival']))),
                const Divider(),
                if (t['gpsAvailable'] == true)
                  Text(context.tr('bus_location',
                      {'lat': toDouble(t['lat']).toStringAsFixed(4), 'lng': toDouble(t['lng']).toStringAsFixed(4), 'time': Fmt.time(toDate(t['locationUpdatedAt']))}))
                else
                  Text(context.tr('gps_not_available')),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

/// Resale marketplace: buy tickets that others listed (gender rule checked by the server).
class ResaleMarketScreen extends StatelessWidget {
  const ResaleMarketScreen({super.key});
  @override
  Widget build(BuildContext context) {
    final api = context.read<AppState>().api;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('resale_market'))),
      body: AsyncView<List<Map<String, dynamic>>>(
        load: () async => ((await api.get('/api/bus/resale')) as List).cast<Map<String, dynamic>>(),
        isEmpty: (l) => l.isEmpty,
        emptyText: context.tr('no_resale'),
        builder: (context, list, reload) => ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
          for (final l in list)
            Card(
              child: ListTile(
                title: Text('${l['fromCity']} → ${l['toCity']} · ${context.tr('seat')} ${l['seatNumber']}'),
                subtitle: Text('${Fmt.dateTime(toDate(l['departureAt']))} · ${l['operatorName']}'
                    '${l['genderRestriction'] == null ? '' : ' · ${context.tr('gender_${l['genderRestriction']}')}'}'),
                trailing: l['mine'] == true
                    ? TextButton(
                        onPressed: () async {
                          await api.delete('/api/bus/resale/${l['id']}');
                          await reload();
                        },
                        child: Text(context.tr('withdraw')))
                    : FilledButton.tonal(
                        onPressed: () => _buy(context, l, reload),
                        child: Text(Fmt.money(toDouble(l['askingPrice']))),
                      ),
              ),
            ),
        ]),
      ),
    );
  }

  Future<void> _buy(BuildContext context, Map<String, dynamic> l, Future<void> Function() reload) async {
    final name = await promptText(context, title: context.tr('passenger_name'));
    if (name == null || !context.mounted) return;
    final age = int.tryParse(await promptText(context, title: context.tr('age'), keyboard: TextInputType.number) ?? '');
    if (age == null || !context.mounted) return;
    try {
      final p = await context.read<AppState>().api.post('/api/bus/resale/${l['id']}/buy',
          {'passengerName': name, 'passengerAge': age, 'method': 'UPI'}, {'Idempotency-Key': newIdempotencyKey('rs${l['id']}')});
      if (!context.mounted) return;
      await completeOnlinePayment(context, p as Map<String, dynamic>, context.tr('resale_ticket'));
      await reload();
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }
}
