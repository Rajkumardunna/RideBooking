import 'package:material_ui/material_ui.dart';
import 'package:provider/provider.dart';

import '../../core/app_state.dart';
import '../../core/format.dart';
import '../../core/l10n.dart';
import '../../core/models.dart';
import '../../ui/auth_gate.dart';
import '../../ui/theme.dart';
import '../../ui/widgets.dart';
import '../payment/payment_screens.dart';
import 'my_bookings_screen.dart';
import 'seat_rules.dart';

/// Seat map for one trip. Seats are only held on the server when the user taps Continue (POST /lock).
class SeatMapScreen extends StatefulWidget {
  const SeatMapScreen({super.key, required this.tripId, required this.card});
  final int tripId;
  final Map<String, dynamic> card;
  @override
  State<SeatMapScreen> createState() => _SeatMapScreenState();
}

class _SeatMapScreenState extends State<SeatMapScreen> {
  final _selected = <String>{};
  final _rules = SeatRules();
  int _v = 0;
  bool _busy = false;

  Future<List<BusSeat>> _load() async {
    final s = context.read<AppState>();
    // Guests see the public seat map; signed-in users also see their own seat locks.
    final j = s.loggedIn
        ? await s.api.get('/api/bus/trips/${widget.tripId}/seats')
        : await s.api.get('/api/public/bus/trips/${widget.tripId}/seats', auth: false);
    final seats = (j as List).cast<Map<String, dynamic>>().map(BusSeat.fromJson).toList();
    for (final s in seats) {
      if (s.lockedByMe) _selected.add(s.number);
    }
    return seats;
  }

  void _tap(BusSeat s) {
    final r = _rules.toggle(_selected, s);
    if (r == SeatPick.limitReached) showInfo(context, context.tr('max_seats', {'max': _rules.maxSeats}));
    if (r == SeatPick.notAvailable) showInfo(context, context.tr('seat_not_available'));
    setState(() {});
  }

  Future<void> _continue(List<BusSeat> seats) async {
    if (!await requireLogin(context, reasonKey: 'signin_reason_book')) return;
    if (!mounted) return;
    setState(() => _busy = true);
    final api = context.read<AppState>().api;
    try {
      final lock = await api.post('/api/bus/trips/${widget.tripId}/lock', {'seats': _selected.toList()}) as Map<String, dynamic>;
      if (!mounted) return;
      final chosen = seats.where((s) => _selected.contains(s.number)).toList();
      await Navigator.push(
          context, MaterialPageRoute(builder: (_) => PassengersScreen(tripId: widget.tripId, card: widget.card, seats: chosen, lock: lock)));
      setState(() => _v++);
    } catch (e) {
      if (mounted) {
        showError(context, e);
        setState(() => _v++);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _waitlist() async {
    if (!await requireLogin(context, reasonKey: 'signin_reason_book')) return;
    if (!mounted) return;
    final n = await promptText(context, title: context.tr('how_many_seats'), keyboard: TextInputType.number, initial: '1');
    final seats = int.tryParse(n ?? '');
    if (seats == null || !mounted) return;
    try {
      await context.read<AppState>().api.post('/api/bus/trips/${widget.tripId}/waitlist', {'seats': seats});
      if (mounted) showInfo(context, context.tr('waitlist_joined'));
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(context.tr('choose_seats'))),
      body: AsyncView<List<BusSeat>>(
        key: ValueKey(_v),
        load: _load,
        isEmpty: (l) => l.isEmpty,
        builder: (context, seats, reload) {
          final decks = seats.map((s) => s.deck).toSet().toList()..sort();
          final anyFree = seats.any((s) => s.selectable);
          return Column(children: [
            const _Legend(),
            Expanded(
              child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
                for (final d in decks) ...[
                  if (decks.length > 1) SectionTitle(context.tr('deck_$d')),
                  _DeckGrid(seats: seats.where((s) => s.deck == d).toList(), selected: _selected, onTap: _tap),
                ],
                if (!anyFree)
                  Padding(
                    padding: const EdgeInsets.all(RbSpace.md),
                    child: OutlinedButton.icon(
                        onPressed: _waitlist, icon: const Icon(Icons.hourglass_top), label: Text(context.tr('join_waitlist'))),
                  ),
              ]),
            ),
            SafeArea(
              top: false,
              child: Padding(
                padding: const EdgeInsets.all(RbSpace.md),
                child: Row(children: [
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                      Text(_selected.isEmpty ? context.tr('no_seat_selected') : _selected.join(', ')),
                      Text(Fmt.money(SeatRules.total(seats, _selected)), style: Theme.of(context).textTheme.titleLarge),
                    ]),
                  ),
                  FilledButton(
                    key: const Key('seat_continue'),
                    onPressed: _selected.isEmpty || _busy ? null : () => _continue(seats),
                    child: Text(context.tr('continue')),
                  ),
                ]),
              ),
            ),
          ]);
        },
      ),
    );
  }
}

class _Legend extends StatelessWidget {
  const _Legend();
  @override
  Widget build(BuildContext context) {
    Widget item(Color c, String k, {bool outline = false}) => Row(mainAxisSize: MainAxisSize.min, children: [
          Container(
            width: 16,
            height: 16,
            decoration: BoxDecoration(
                color: outline ? null : c, border: Border.all(color: c, width: 2), borderRadius: BorderRadius.circular(4)),
          ),
          const SizedBox(width: 4),
          Text(context.tr(k), style: Theme.of(context).textTheme.bodySmall),
        ]);
    final p = Theme.of(context).colorScheme.primary;
    return Padding(
      padding: const EdgeInsets.all(8),
      child: Wrap(spacing: 12, runSpacing: 6, children: [
        item(p, 'seat_free', outline: true),
        item(p, 'seat_selected'),
        item(Colors.grey, 'seat_booked'),
        item(Colors.pink, 'seat_ladies', outline: true),
        item(RbColors.warning, 'seat_held'),
      ]),
    );
  }
}

class _DeckGrid extends StatelessWidget {
  const _DeckGrid({required this.seats, required this.selected, required this.onTap});
  final List<BusSeat> seats;
  final Set<String> selected;
  final void Function(BusSeat) onTap;

  @override
  Widget build(BuildContext context) {
    if (seats.isEmpty) return const SizedBox();
    final maxRow = seats.map((s) => s.row).reduce((a, b) => a > b ? a : b);
    final maxCol = seats.map((s) => s.col).reduce((a, b) => a > b ? a : b);
    final byPos = {for (final s in seats) '${s.row}:${s.col}': s};
    return Center(
      child: Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          border: Border.all(color: Theme.of(context).colorScheme.outlineVariant),
          borderRadius: BorderRadius.circular(18),
        ),
        child: Column(children: [
          for (var r = 0; r <= maxRow; r++)
            Row(mainAxisSize: MainAxisSize.min, children: [
              for (var c = 0; c <= maxCol; c++)
                byPos['$r:$c'] == null
                    ? const SizedBox(width: 50, height: 50)
                    : _SeatBox(seat: byPos['$r:$c']!, selected: selected.contains(byPos['$r:$c']!.number), onTap: onTap),
            ]),
        ]),
      ),
    );
  }
}

class _SeatBox extends StatelessWidget {
  const _SeatBox({required this.seat, required this.selected, required this.onTap});
  final BusSeat seat;
  final bool selected;
  final void Function(BusSeat) onTap;

  @override
  Widget build(BuildContext context) {
    final p = Theme.of(context).colorScheme.primary;
    final booked = seat.status == 'BOOKED' || seat.status == 'BLOCKED';
    final heldByOther = seat.status == 'LOCKED' && !seat.lockedByMe;
    final border = booked ? Colors.grey : heldByOther ? RbColors.warning : seat.ladiesOnly ? Colors.pink : p;
    final fill = selected ? p : booked ? Colors.grey.withValues(alpha: 0.35) : heldByOther ? RbColors.warning.withValues(alpha: 0.3) : null;
    final sleeper = seat.type == 'SLEEPER';
    final label = [
      context.tr('seat'),
      seat.number,
      if (seat.ladiesOnly) context.tr('seat_ladies'),
      if (seat.position != null) seat.position!,
      booked ? context.tr('seat_booked') : selected ? context.tr('seat_selected') : Fmt.money(seat.price),
      if (seat.bookedGender == 'FEMALE') context.tr('booked_by_woman'),
    ].join(', ');
    return Semantics(
      button: true,
      selected: selected,
      label: label,
      excludeSemantics: true,
      child: Padding(
        padding: const EdgeInsets.all(3),
        child: InkWell(
          key: Key('seat_${seat.number}'),
          onTap: () => onTap(seat),
          borderRadius: BorderRadius.circular(8),
          child: Container(
            width: 44,
            height: sleeper ? 72 : 44,
            alignment: Alignment.center,
            decoration: BoxDecoration(color: fill, border: Border.all(color: border, width: 2), borderRadius: BorderRadius.circular(8)),
            child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
              Text(seat.number,
                  style: TextStyle(fontSize: 11, fontWeight: FontWeight.w700, color: selected ? Theme.of(context).colorScheme.onPrimary : null)),
              if (booked && seat.bookedGender != null)
                Icon(seat.bookedGender == 'FEMALE' ? Icons.female : Icons.male, size: 14)
              else if (!booked)
                Text('${seat.price.round()}', style: TextStyle(fontSize: 9, color: selected ? Theme.of(context).colorScheme.onPrimary : null)),
            ]),
          ),
        ),
      ),
    );
  }
}

class _PaxForm {
  _PaxForm(this.seat);
  final BusSeat seat;
  final name = TextEditingController();
  final age = TextEditingController();
  String? gender;
  String? assistance;
  bool save = false;
}

/// Passengers, boarding/dropping points, offer code, fare quote, booking and payment.
class PassengersScreen extends StatefulWidget {
  const PassengersScreen({super.key, required this.tripId, required this.card, required this.seats, required this.lock});
  final int tripId;
  final Map<String, dynamic> card;
  final List<BusSeat> seats;
  final Map<String, dynamic> lock;
  @override
  State<PassengersScreen> createState() => _PassengersScreenState();
}

class _PassengersScreenState extends State<PassengersScreen> {
  final _form = GlobalKey<FormState>();
  late final _pax = widget.seats.map(_PaxForm.new).toList();
  final _offer = TextEditingController();
  final _phone = TextEditingController();
  int? _boarding;
  int? _dropping;
  bool _useLoyalty = false;
  Map<String, dynamic>? _quote;
  bool _busy = false;
  late final Future<Map<String, dynamic>> _detail = _loadDetail();

  Future<Map<String, dynamic>> _loadDetail() async {
    final d = await context.read<AppState>().api.get('/api/public/bus/trips/${widget.tripId}', auth: false) as Map<String, dynamic>;
    final b = (d['boardingPoints'] as List? ?? const []);
    final dr = (d['droppingPoints'] as List? ?? const []);
    if (mounted) {
      setState(() {
        _boarding ??= b.isEmpty ? null : toInt((b.first as Map)['id']);
        _dropping ??= dr.isEmpty ? null : toInt((dr.last as Map)['id']);
      });
    }
    return d;
  }

  @override
  void initState() {
    super.initState();
    _phone.text = context.read<AppState>().user?.phone ?? '';
  }

  Map<String, dynamic> _request() => {
        'tripId': widget.tripId,
        'passengers': [
          for (final p in _pax)
            {
              'seatNumber': p.seat.number,
              'name': p.name.text.trim(),
              'age': int.tryParse(p.age.text.trim()),
              'gender': p.gender,
              'assistance': ?p.assistance,
              'saveForLater': p.save,
            },
        ],
        'boardingStopId': _boarding,
        'droppingStopId': _dropping,
        if (_offer.text.trim().isNotEmpty) 'offerCode': _offer.text.trim().toUpperCase(),
        'useLoyaltyPoints': _useLoyalty,
        'contactPhone': _phone.text.trim(),
        'wantInsurance': false,
      };

  bool _validate() {
    if (!_form.currentState!.validate()) return false;
    final bad = SeatRules.ladiesViolations(
        {for (final p in _pax) p.seat.number: p.gender}, {for (final p in _pax) p.seat.number: p.seat.ladiesOnly});
    if (bad.isNotEmpty) {
      showInfo(context, context.tr('ladies_seat_rule', {'seats': bad.join(', ')}));
      return false;
    }
    return true;
  }

  Future<void> _getQuote() async {
    if (!_validate()) return;
    setState(() => _busy = true);
    try {
      final q = await context.read<AppState>().api.post('/api/bus/bookings/quote', _request());
      setState(() => _quote = q as Map<String, dynamic>);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _bookAndPay() async {
    if (!_validate()) return;
    final api = context.read<AppState>().api;
    setState(() => _busy = true);
    try {
      final b = await api.post('/api/bus/bookings', _request()) as Map<String, dynamic>;
      final id = toInt(b['id']);
      final pay = await api.post('/api/bus/bookings/$id/pay', {'method': 'UPI'}, {'Idempotency-Key': newIdempotencyKey('bus$id')});
      if (!mounted) return;
      await completeOnlinePayment(context, pay as Map<String, dynamic>, '${b['bookingRef']}');
      if (!mounted) return;
      Navigator.of(context).popUntil((r) => r.isFirst);
      Navigator.push(context, MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: id)));
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final lockUntil = toDate(widget.lock['lockExpiresAt']);
    return PopScope(
      onPopInvokedWithResult: (didPop, _) {
        if (didPop && _quote == null) {
          context
              .read<AppState>()
              .api
              .post('/api/bus/trips/${widget.tripId}/unlock', {'seats': widget.seats.map((s) => s.number).toList()}).catchError((_) => null);
        }
      },
      child: Scaffold(
        appBar: AppBar(title: Text(context.tr('passenger_details'))),
        body: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
            if (lockUntil != null)
              InfoCard(
                child: Row(children: [
                  const Icon(Icons.timer_outlined),
                  const SizedBox(width: 8),
                  Expanded(child: Text(context.tr('seats_held_until', {'time': Fmt.time(lockUntil)}))),
                ]),
              ),
            for (final p in _pax) _paxCard(p),
            FutureBuilder<Map<String, dynamic>>(
              future: _detail,
              builder: (context, snap) {
                if (snap.hasError) return Text(errorText(context, snap.error!));
                if (!snap.hasData) return const LinearProgressIndicator();
                final b = (snap.data!['boardingPoints'] as List).cast<Map<String, dynamic>>();
                final d = (snap.data!['droppingPoints'] as List).cast<Map<String, dynamic>>();
                return Column(children: [
                  SectionTitle(context.tr('boarding_dropping')),
                  DropdownButtonFormField<int>(
                    initialValue: _boarding,
                    isExpanded: true,
                    decoration: InputDecoration(labelText: context.tr('boarding_point')),
                    items: [for (final s in b) DropdownMenuItem(value: toInt(s['id']), child: Text('${s['name']}'))],
                    onChanged: (v) => setState(() { _boarding = v; _quote = null; }),
                  ),
                  const SizedBox(height: RbSpace.md),
                  DropdownButtonFormField<int>(
                    initialValue: _dropping,
                    isExpanded: true,
                    decoration: InputDecoration(labelText: context.tr('dropping_point')),
                    items: [for (final s in d) DropdownMenuItem(value: toInt(s['id']), child: Text('${s['name']}'))],
                    onChanged: (v) => setState(() { _dropping = v; _quote = null; }),
                  ),
                ]);
              },
            ),
            SectionTitle(context.tr('contact')),
            TextFormField(
              controller: _phone,
              keyboardType: TextInputType.phone,
              decoration: InputDecoration(labelText: context.tr('mobile_number')),
              validator: (v) => Fmt.validPhone(v ?? '') ? null : context.tr('validation_phone'),
            ),
            SectionTitle(context.tr('offers')),
            TextField(
              controller: _offer,
              textCapitalization: TextCapitalization.characters,
              decoration: InputDecoration(labelText: context.tr('offer_code'), hintText: 'FIRST10'),
              onChanged: (_) => setState(() => _quote = null),
            ),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(context.tr('use_loyalty_points')),
              value: _useLoyalty,
              onChanged: (v) => setState(() { _useLoyalty = v; _quote = null; }),
            ),
            Text(context.tr('insurance_not_available'), style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: RbSpace.md),
            if (_quote != null) _fareCard(_quote!),
            const SizedBox(height: RbSpace.md),
            if (_quote == null)
              FilledButton(onPressed: _busy ? null : _getQuote, child: Text(context.tr('see_fare')))
            else
              FilledButton(
                key: const Key('book_and_pay'),
                onPressed: _busy ? null : _bookAndPay,
                child: Text(context.tr('book_and_pay', {'amount': Fmt.money(toDouble(_quote!['totalAmount']))})),
              ),
            const SizedBox(height: 40),
          ]),
        ),
      ),
    );
  }

  Widget _paxCard(_PaxForm p) => Card(
        child: Padding(
          padding: const EdgeInsets.all(RbSpace.md),
          child: Column(children: [
            Row(children: [
              Text('${context.tr('seat')} ${p.seat.number}', style: const TextStyle(fontWeight: FontWeight.w800)),
              if (p.seat.ladiesOnly) ...[const SizedBox(width: 8), StatusChip(context.tr('seat_ladies'))],
              const Spacer(),
              Text(Fmt.money(p.seat.price)),
            ]),
            TextFormField(
              controller: p.name,
              decoration: InputDecoration(labelText: context.tr('full_name')),
              validator: (v) => (v ?? '').trim().length < 2 ? context.tr('validation_name') : null,
              onChanged: (_) => _quote = null,
            ),
            const SizedBox(height: 8),
            Row(children: [
              SizedBox(
                width: 90,
                child: TextFormField(
                  controller: p.age,
                  keyboardType: TextInputType.number,
                  decoration: InputDecoration(labelText: context.tr('age')),
                  validator: (v) {
                    final a = int.tryParse(v ?? '');
                    return a == null || a < 1 || a > 120 ? context.tr('validation_age') : null;
                  },
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: DropdownButtonFormField<String>(
                  initialValue: p.gender,
                  decoration: InputDecoration(labelText: context.tr('gender')),
                  items: ['MALE', 'FEMALE', 'OTHER'].map((g) => DropdownMenuItem(value: g, child: Text(context.tr('gender_$g')))).toList(),
                  validator: (v) => v == null ? context.tr('validation_required') : null,
                  onChanged: (v) => setState(() { p.gender = v; _quote = null; }),
                ),
              ),
            ]),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              dense: true,
              value: p.assistance != null,
              title: Text(context.tr('needs_assistance')),
              onChanged: (v) => setState(() => p.assistance = v == true ? 'SENIOR' : null),
            ),
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              dense: true,
              value: p.save,
              title: Text(context.tr('save_passenger')),
              onChanged: (v) => setState(() => p.save = v == true),
            ),
          ]),
        ),
      );

  Widget _fareCard(Map<String, dynamic> q) {
    String m(String k) => Fmt.money(toDouble(q[k]));
    final lines = ((q['seatFares'] as List?) ?? const []).cast<Map<String, dynamic>>();
    final notes = ((q['notes'] as List?) ?? const []).map((e) => '$e');
    return InfoCard(
      child: Column(children: [
        for (final l in lines) KeyValueRow('${l['label']}', Fmt.money(toDouble(l['amount']))),
        KeyValueRow(context.tr('base_fare'), m('baseAmount')),
        if (toDouble(q['offerDiscount']) > 0) KeyValueRow('${context.tr('offer')} ${q['offerCode'] ?? ''}', '− ${m('offerDiscount')}'),
        if (toDouble(q['corporateDiscount']) > 0) KeyValueRow(context.tr('corporate_discount'), '− ${m('corporateDiscount')}'),
        if (toDouble(q['birthdayDiscount']) > 0) KeyValueRow(context.tr('birthday_discount'), '− ${m('birthdayDiscount')}'),
        if (toDouble(q['loyaltyDiscount']) > 0) KeyValueRow(context.tr('loyalty_discount'), '− ${m('loyaltyDiscount')}'),
        if (toInt(q['cashbackPoints']) > 0) KeyValueRow(context.tr('cashback_points'), '${q['cashbackPoints']}'),
        const Divider(),
        KeyValueRow(context.tr('total'), m('totalAmount'), bold: true),
        for (final n in notes) Align(alignment: Alignment.centerLeft, child: Text('• $n', style: Theme.of(context).textTheme.bodySmall)),
      ]),
    );
  }
}
