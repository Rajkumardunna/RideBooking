import 'dart:async';

import 'package:flutter_map/flutter_map.dart';
import 'package:latlong2/latlong.dart';
import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../local/local_ride_screen.dart' show osmTiles, pin;
import '../payment/payment_screens.dart';
import 'bus_booking_screens.dart' show birthdayRow, feeRows;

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

/// Status to show: the server says COMPLETED once the trip is over, while the booking itself stays CONFIRMED.
String _shownStatus(Map<String, dynamic> b) => '${b['displayStatus'] ?? b['status']}';

String tripStatusText(BuildContext context, Object? status) {
  if (status == null || '$status'.isEmpty) return '-';
  final key = 'trip_status_$status';
  return AppStrings.of(context).has(key) ? context.tr(key) : friendlyCode('$status');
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
        StatusChip(_shownStatus(b)),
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

  /// Gives up a booking that is not paid yet, so its seats are free again.
  Future<void> _releaseUnpaid(Map<String, dynamic> b) async {
    final api = context.read<AppState>().api;
    try {
      await api.post('/api/bus/bookings/${b['id']}/release');
      if (mounted) showInfo(context, context.tr('unpaid_booking_cancelled'));
    } catch (e) {
      if (mounted) showError(context, e);
    }
    if (mounted) _refresh();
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
          context.tr('refund_preview', {'amount': Fmt.money(toDouble(pv['totalRefund'])), 'hours': toDouble(pv['hoursBeforeDeparture']).round()}) +
              (toDouble(b['convenienceFee']) > 0 && !((pv['passengers'] as List?) ?? const []).any((x) => (x as Map)['feeRefunded'] == true)
                  ? '\n${context.tr('fee_not_refunded', {'fee': (b['feeLabel'] as String?) ?? 'Convenience fee'})}'
                  : ''));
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
                  KeyValueRow(context.tr('trip_status'), tripStatusText(context, t['tripStatus'])),
                  if (toInt(t['delayMinutes']) > 0) KeyValueRow(context.tr('delay'), '${t['delayMinutes']} min'),
                  ...birthdayRow(context, b),
                  ...feeRows(b),
                  if (toDouble(b['convenienceFee']) > 0 || toDouble(b['birthdayDiscount']) > 0) KeyValueRow(context.tr('total'), Fmt.money(toDouble(b['totalAmount'])), bold: true),
                  KeyValueRow(context.tr('payment'), '${b['paymentStatus'] ?? '-'}'),
                  if (toDouble(b['refundedAmount']) > 0) KeyValueRow(context.tr('refunded'), Fmt.money(toDouble(b['refundedAmount']))),
                ]),
              ),
              if (st == 'PENDING_PAYMENT') ...[
                FilledButton(onPressed: () => _pay(b), child: Text(context.tr('pay_now'))),
                TextButton(onPressed: () => _releaseUnpaid(b), child: Text(context.tr('cancel_unpaid_booking'))),
              ],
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
              if (b['ticketToken'] != null && pax.where((p) => p['status'] == 'CONFIRMED').length > 1) _bookingTicket(context, b, pax, t),
              SectionTitle(context.tr('e_tickets')),
              for (final p in pax) _ticket(context, p, !departed && st != 'PENDING_PAYMENT', t, b['displayStatus'] == 'COMPLETED'),
            ]),
          );
        },
      ),
    );
  }

  /// Ticket links: the QR link (customer site) or the PDF on the server; both open without sign-in.
  ({String link, String pdf}) _links(Map<String, dynamic> p) {
    final token = Uri.encodeComponent('${p['qrToken']}');
    final pdf = '${context.read<AppState>().api.baseUrl()}/api/public/tickets/$token/ticket.pdf';
    final qr = p['qrContent'] as String?;
    return (link: qr != null && qr.startsWith('http') ? qr : pdf, pdf: pdf);
  }

  Future<void> _open(String url) async {
    final ok = await launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication);
    if (!ok && mounted) showInfo(context, context.tr('could_not_open'));
  }

  Future<void> _shareWhatsApp(Map<String, dynamic> p, Map<String, dynamic> t) async {
    final l = _links(p);
    final text = [
      'RideBooking ${context.tr('bus_ticket')} ${p['ticketNo'] ?? ''}',
      '${t['fromCity'] ?? ''} → ${t['toCity'] ?? ''}, ${Fmt.dateTime(toDate(t['departureAt']))}, ${context.tr('seat')} ${p['seatNumber']}',
      if (l.link != l.pdf) l.link,
      'PDF: ${l.pdf}',
    ].join('\n');
    await _open('https://wa.me/?text=${Uri.encodeComponent(text)}');
  }

  /// Booking ticket links: one page (customer site) and one PDF with every seat; both open without sign-in.
  ({String link, String pdf}) _bookingLinks(Map<String, dynamic> b) {
    final token = Uri.encodeComponent('${b['ticketToken']}');
    final pdf = '${context.read<AppState>().api.baseUrl()}/api/public/booking-tickets/$token/tickets.pdf';
    final qr = b['ticketQrContent'] as String?;
    return (link: qr != null && qr.startsWith('http') ? qr : pdf, pdf: pdf);
  }

  Future<void> _shareBookingWhatsApp(Map<String, dynamic> b, List<String> seats, Map<String, dynamic> t) async {
    final l = _bookingLinks(b);
    final text = [
      'RideBooking ${context.tr('bus_tickets')} ${b['bookingRef'] ?? ''} (${seats.length})',
      '${t['fromCity'] ?? ''} → ${t['toCity'] ?? ''}, ${Fmt.dateTime(toDate(t['departureAt']))}, ${context.tr('seat')} ${seats.join(', ')}',
      if (l.link != l.pdf) l.link,
      'PDF: ${l.pdf}',
    ].join('\n');
    await _open('https://wa.me/?text=${Uri.encodeComponent(text)}');
  }

  /// All seats of the booking together: one QR (bus staff scan it once to board every seat), one PDF, one WhatsApp share.
  Widget _bookingTicket(BuildContext context, Map<String, dynamic> b, List<Map<String, dynamic>> pax, Map<String, dynamic> trip) {
    final seats = [for (final p in pax) if (p['status'] == 'CONFIRMED') '${p['seatNumber']}'];
    return Card(
      key: const Key('booking_ticket'),
      child: Padding(
        padding: const EdgeInsets.all(RbSpace.md),
        child: Column(children: [
          Text('${context.tr('all_tickets_title')} (${seats.length})', style: const TextStyle(fontWeight: FontWeight.w700)),
          Text('${context.tr('seat')} ${seats.join(', ')}'),
          const SizedBox(height: 12),
          Semantics(
            label: context.tr('all_tickets_qr'),
            child: Container(
              color: Colors.white,
              padding: const EdgeInsets.all(8),
              child: QrImageView(data: (b['ticketQrContent'] as String?) ?? 'RBB:${b['ticketToken']}', size: 200, backgroundColor: Colors.white),
            ),
          ),
          Text(context.tr('all_tickets_hint'), textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 8),
          Wrap(spacing: 8, runSpacing: 4, alignment: WrapAlignment.center, children: [
            FilledButton.icon(
              key: const Key('wa_booking'),
              onPressed: () => _shareBookingWhatsApp(b, seats, trip),
              icon: const Icon(Icons.share_rounded),
              label: Text(context.tr('share_all_whatsapp')),
            ),
            OutlinedButton.icon(
              key: const Key('pdf_booking'),
              onPressed: () => _open(_bookingLinks(b).pdf),
              icon: const Icon(Icons.picture_as_pdf_outlined),
              label: Text(context.tr('all_tickets_pdf')),
            ),
          ]),
        ]),
      ),
    );
  }

  Widget _ticket(BuildContext context, Map<String, dynamic> p, bool canResell, Map<String, dynamic> trip, bool tripOver) {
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
            StatusChip(tripOver && p['status'] == 'CONFIRMED' ? 'COMPLETED' : '${p['status']}'),
          ]),
          if (valid) ...[
            const SizedBox(height: 12),
            Semantics(
              label: context.tr('ticket_qr'),
              child: Container(
                color: Colors.white,
                padding: const EdgeInsets.all(8),
                child: QrImageView(data: (p['qrContent'] as String?) ?? 'RBT:${p['qrToken']}', size: 180, backgroundColor: Colors.white),
              ),
            ),
            Text(context.tr('show_qr_at_boarding'), style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: 8),
            Wrap(spacing: 8, runSpacing: 4, alignment: WrapAlignment.center, children: [
              FilledButton.tonalIcon(
                key: Key('wa_${p['id']}'),
                onPressed: () => _shareWhatsApp(p, trip),
                icon: const Icon(Icons.share_rounded),
                label: Text(context.tr('share_whatsapp')),
              ),
              OutlinedButton.icon(
                key: Key('pdf_${p['id']}'),
                onPressed: () => _open(_links(p).pdf),
                icon: const Icon(Icons.picture_as_pdf_outlined),
                label: Text(context.tr('ticket_pdf')),
              ),
            ]),
          ],
          if (p['listedForResale'] == true) Text(context.tr('listed_for_resale'), style: const TextStyle(color: RbColors.warning)),
          if (valid && canResell && p['listedForResale'] != true && p['boardedAt'] == null)
            TextButton(onPressed: () => _listForResale(p), child: Text(context.tr('sell_ticket'))),
        ]),
      ),
    );
  }
}

/// Where the bus is: map with the bus (from the operator's phone or GPS), refreshed every 20 seconds.
class BusTrackingScreen extends StatefulWidget {
  const BusTrackingScreen({super.key, required this.bookingId, this.refreshEvery = const Duration(seconds: 20)});
  final int bookingId;
  final Duration refreshEvery;
  @override
  State<BusTrackingScreen> createState() => _BusTrackingScreenState();
}

class _BusTrackingScreenState extends State<BusTrackingScreen> {
  Map<String, dynamic>? _t;
  Object? _error;
  Timer? _timer;
  final _map = MapController();
  bool _mapReady = false;

  @override
  void initState() {
    super.initState();
    _load();
    _timer = Timer.periodic(widget.refreshEvery, (_) => _load());
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final t = await context.read<AppState>().api.get('/api/bus/bookings/${widget.bookingId}/tracking') as Map<String, dynamic>;
      if (!mounted) return;
      setState(() {
        _t = t;
        _error = null;
      });
      if (_mapReady && t['gpsAvailable'] == true) _map.move(LatLng(toDouble(t['lat']), toDouble(t['lng'])), _map.camera.zoom);
    } catch (e) {
      if (mounted) setState(() => _error = e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = _t;
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('track_bus'))),
      body: t == null
          ? (_error == null ? const LoadingView() : ErrorView(message: errorText(context, _error!), onRetry: _load))
          : RefreshIndicator(
              onRefresh: _load,
              child: ListView(padding: EdgeInsets.zero, children: [
                if (t['gpsAvailable'] == true)
                  SizedBox(
                    height: 280,
                    child: FlutterMap(
                      mapController: _map,
                      options: MapOptions(
                        initialCenter: LatLng(toDouble(t['lat']), toDouble(t['lng'])),
                        initialZoom: 14,
                        onMapReady: () => _mapReady = true,
                      ),
                      children: [
                        osmTiles(),
                        MarkerLayer(markers: [
                          pin(LatLng(toDouble(t['lat']), toDouble(t['lng'])), Theme.of(context).colorScheme.primary, Icons.directions_bus_rounded,
                              context.tr('bus')),
                        ]),
                      ],
                    ),
                  ),
                Padding(
                  padding: const EdgeInsets.all(RbSpace.md),
                  child: InfoCard(
                    child: Column(children: [
                      KeyValueRow(context.tr('trip_status'), tripStatusText(context, t['status'])),
                      if (toInt(t['delayMinutes']) > 0) KeyValueRow(context.tr('delay'), '${t['delayMinutes']} min'),
                      if (t['statusMessage'] != null) Text('${t['statusMessage']}'),
                      KeyValueRow(context.tr('departure'), Fmt.dateTime(toDate(t['departureAt']))),
                      KeyValueRow(context.tr('expected_arrival'), Fmt.dateTime(toDate(t['expectedArrival']))),
                      const Divider(),
                      if (t['gpsAvailable'] == true)
                        Text(context.tr('bus_location_updated', {'time': Fmt.time(toDate(t['locationUpdatedAt']))}))
                      else
                        Text(context.tr('gps_not_available')),
                    ]),
                  ),
                ),
              ]),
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
