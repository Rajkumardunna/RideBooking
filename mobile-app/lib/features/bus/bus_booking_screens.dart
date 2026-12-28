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
  int? _price; // price button chosen above the map; null = all prices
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
    } on ApiException catch (e) {
      if (!mounted) return;
      final unpaid = toInt(e.details?['bookingId']);
      if (e.code == 'UNPAID_BOOKING_EXISTS' && unpaid > 0) {
        await _unpaidBooking(unpaid);
      } else {
        showError(context, e);
      }
      if (mounted) setState(() => _v++);
    } catch (e) {
      if (mounted) {
        showError(context, e);
        setState(() => _v++);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// A chosen seat is still held by the customer's own unpaid booking: pay for it, or cancel it and choose again.
  Future<void> _unpaidBooking(int bookingId) async {
    final api = context.read<AppState>().api;
    final pay = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(ctx.tr('unpaid_booking_title')),
        content: Text(ctx.tr('unpaid_booking_text')),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(ctx.tr('cancel_unpaid_booking'))),
          FilledButton(
              style: FilledButton.styleFrom(minimumSize: const Size(88, 44)),
              onPressed: () => Navigator.pop(ctx, true),
              child: Text(ctx.tr('pay_now'))),
        ],
      ),
    );
    if (pay == null || !mounted) return;
    if (pay) {
      await Navigator.push(context, MaterialPageRoute(builder: (_) => BookingDetailScreen(bookingId: bookingId)));
      return;
    }
    try {
      await api.post('/api/bus/bookings/$bookingId/release');
      if (mounted) showInfo(context, context.tr('unpaid_booking_cancelled'));
    } catch (e) {
      if (mounted) showError(context, e);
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
          final decks = SeatGeometry.deckOrder(seats);
          final anyFree = seats.any((s) => s.selectable);
          final groups = SeatGeometry.priceGroups(seats);
          return Column(children: [
            if (groups.length > 1)
              _PriceChips(groups: groups, chosen: _price, onChoose: (p) => setState(() => _price = p)),
            Expanded(
              child: ListView(padding: const EdgeInsets.all(RbSpace.md), children: [
                LayoutBuilder(builder: (context, box) {
                  final totalCols = decks.fold<int>(0, (a, d) => a + SeatGeometry.cols(seats.where((s) => s.deck == d).toList()));
                  // Seat width so that both decks fit side by side on a phone, never wider than 50.
                  final unit = ((box.maxWidth - decks.length * 28 - (decks.length - 1) * 10) / (totalCols == 0 ? 1 : totalCols)).clamp(34.0, 50.0);
                  return SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      for (var i = 0; i < decks.length; i++) ...[
                        if (i > 0) const SizedBox(width: 10),
                        _DeckGrid(
                          deck: decks[i],
                          title: decks.length > 1 ? context.tr('deck_${decks[i]}') : context.tr('choose_seats'),
                          seats: seats.where((s) => s.deck == decks[i]).toList(),
                          selected: _selected,
                          price: _price,
                          unit: unit,
                          onTap: _tap,
                        ),
                      ],
                    ]),
                  );
                }),
                const _Legend(),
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
                      Text(Fmt.money(SeatRules.total(seats, _selected)), key: const Key('seat_total'), style: Theme.of(context).textTheme.titleLarge),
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

/// Price buttons above the map: "All" and every price with how many seats are still free at it.
class _PriceChips extends StatelessWidget {
  const _PriceChips({required this.groups, required this.chosen, required this.onChoose});
  final List<MapEntry<int, int>> groups;
  final int? chosen;
  final void Function(int?) onChoose;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    Widget chip({required bool on, required String text, String? top, required VoidCallback onTap, Key? key}) => Padding(
          padding: const EdgeInsets.only(right: 8),
          child: Semantics(
            button: true,
            selected: on,
            child: InkWell(
              key: key,
              onTap: onTap,
              borderRadius: BorderRadius.circular(10),
              child: Container(
                constraints: const BoxConstraints(minWidth: 64),
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                decoration: BoxDecoration(
                  color: on ? cs.onSurface : cs.surface,
                  border: Border.all(color: on ? cs.onSurface : cs.outlineVariant, width: 1.5),
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  if (top != null)
                    Text(top, style: TextStyle(fontSize: 10.5, fontWeight: FontWeight.w600, color: on ? cs.surface : Colors.green.shade700)),
                  Text(text, style: TextStyle(fontWeight: FontWeight.w800, color: on ? cs.surface : cs.onSurface)),
                ]),
              ),
            ),
          ),
        );
    return SizedBox(
      height: 58,
      child: ListView(scrollDirection: Axis.horizontal, padding: const EdgeInsets.fromLTRB(RbSpace.md, 6, RbSpace.md, 0), children: [
        chip(on: chosen == null, text: context.tr('seat_all_prices'), onTap: () => onChoose(null), key: const Key('price_all')),
        for (final g in groups)
          chip(
            key: Key('price_${g.key}'),
            on: chosen == g.key,
            top: context.tr('seat_count', {'n': g.value}),
            text: Fmt.money(g.key.toDouble()),
            onTap: () => onChoose(chosen == g.key ? null : g.key),
          ),
      ]),
    );
  }
}

class _Legend extends StatelessWidget {
  const _Legend();
  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    Widget item(String k, {Color? fill, Color border = Colors.grey, Color bar = const Color(0xFFD5DBE3)}) => Row(mainAxisSize: MainAxisSize.min, children: [
          Container(
            width: 18,
            height: 20,
            alignment: Alignment.bottomCenter,
            padding: const EdgeInsets.fromLTRB(3, 0, 3, 3),
            decoration: BoxDecoration(color: fill ?? cs.surface, border: Border.all(color: border, width: 1.5), borderRadius: BorderRadius.circular(4)),
            child: Container(height: 3, decoration: BoxDecoration(color: bar, borderRadius: BorderRadius.circular(2))),
          ),
          const SizedBox(width: 6),
          Text(context.tr(k), style: Theme.of(context).textTheme.bodySmall),
        ]);
    final booked = Colors.grey.shade300;
    return Padding(
      padding: const EdgeInsets.only(top: RbSpace.md),
      child: Wrap(spacing: 14, runSpacing: 8, children: [
        item('seat_available'),
        item('seat_for_women', border: Colors.pink, bar: Colors.pink),
        item('seat_for_men', border: Colors.blue, bar: Colors.blue),
        item('seat_selected', fill: cs.primary, border: cs.primary, bar: Colors.white70),
        item('seat_booked_woman', fill: booked, border: booked, bar: Colors.pink),
        item('seat_booked_man', fill: booked, border: booked, bar: Colors.blue),
        item('seat_booked', fill: booked, border: booked),
        item('seat_held', fill: RbColors.warning.withValues(alpha: 0.3), border: RbColors.warning),
      ]),
    );
  }
}

/// One deck: title (and steering wheel on the lower deck), the walkway, seats placed on a grid where a sleeper
/// berth is two rows long. Each seat shows its price inside and its number (or "Sold out") under it.
class _DeckGrid extends StatelessWidget {
  const _DeckGrid({
    required this.deck,
    required this.title,
    required this.seats,
    required this.selected,
    required this.price,
    required this.unit,
    required this.onTap,
  });
  final String deck;
  final String title;
  final List<BusSeat> seats;
  final Set<String> selected;
  final int? price;
  final double unit;
  final void Function(BusSeat) onTap;

  @override
  Widget build(BuildContext context) {
    if (seats.isEmpty) return const SizedBox();
    final cs = Theme.of(context).colorScheme;
    final rows = SeatGeometry.rows(seats);
    final cols = SeatGeometry.cols(seats);
    final rowH = unit + 18; // seat plus its number
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: cs.surface,
        border: Border.all(color: cs.outlineVariant),
        borderRadius: BorderRadius.circular(18),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        SizedBox(
          width: cols * unit,
          height: 34,
          child: Row(children: [
            Expanded(child: Text(title, style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 16), overflow: TextOverflow.ellipsis)),
            if (deck == 'LOWER') Semantics(label: 'Driver', child: CustomPaint(size: const Size(26, 26), painter: _WheelPainter(cs.outline))),
          ]),
        ),
        const SizedBox(height: 6),
        SizedBox(
          width: cols * unit,
          height: rows * rowH,
          child: Stack(children: [
            for (final c in SeatGeometry.walkways(seats))
              Positioned(
                left: c * unit + 4,
                top: 0,
                width: unit - 8,
                height: rows * rowH,
                child: _Walkway(label: context.tr('seat_walkway')),
              ),
            for (final s in seats)
              Positioned(
                left: s.col * unit,
                top: s.row * rowH,
                width: unit,
                height: SeatGeometry.rowSpan(s, seats) * rowH,
                child: _SeatBox(
                  seat: s,
                  selected: selected.contains(s.number),
                  dim: price != null && s.price.round() != price,
                  onTap: onTap,
                ),
              ),
          ]),
        ),
      ]),
    );
  }
}

class _Walkway extends StatelessWidget {
  const _Walkway({required this.label});
  final String label;
  @override
  Widget build(BuildContext context) {
    final c = Theme.of(context).colorScheme.outline;
    return ExcludeSemantics(
      child: CustomPaint(
        painter: _HatchPainter(c.withValues(alpha: 0.25)),
        child: Center(
          child: RotatedBox(
            quarterTurns: 3,
            child: Text(label, style: TextStyle(fontSize: 10, letterSpacing: 3, color: c)),
          ),
        ),
      ),
    );
  }
}

/// Steering wheel at the front of the lower deck.
class _WheelPainter extends CustomPainter {
  _WheelPainter(this.color);
  final Color color;
  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.shortestSide / 2 - 1.5;
    final p = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.2;
    canvas.drawCircle(c, r, p);
    canvas.drawCircle(c, r * 0.28, p);
    canvas.drawLine(Offset(c.dx - r, c.dy - r * 0.1), Offset(c.dx - r * 0.28, c.dy - r * 0.1), p);
    canvas.drawLine(Offset(c.dx + r * 0.28, c.dy - r * 0.1), Offset(c.dx + r, c.dy - r * 0.1), p);
    canvas.drawLine(Offset(c.dx, c.dy + r * 0.28), Offset(c.dx, c.dy + r), p);
  }

  @override
  bool shouldRepaint(_WheelPainter old) => old.color != color;
}

class _HatchPainter extends CustomPainter {
  _HatchPainter(this.color);
  final Color color;
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..strokeWidth = 1.5;
    canvas.save();
    canvas.clipRect(Offset.zero & size);
    for (double x = -size.height; x < size.width; x += 7) {
      canvas.drawLine(Offset(x, size.height), Offset(x + size.height, 0), p);
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_HatchPainter old) => old.color != color;
}

class _SeatBox extends StatelessWidget {
  const _SeatBox({required this.seat, required this.selected, required this.dim, required this.onTap});
  final BusSeat seat;
  final bool selected;
  final bool dim;
  final void Function(BusSeat) onTap;

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final p = cs.primary;
    final booked = seat.status == 'BOOKED' || seat.status == 'BLOCKED' || (seat.genderOnly == 'NONE' && !selected);
    final heldByOther = seat.status == 'LOCKED' && !seat.lockedByMe;
    final taken = booked || heldByOther;
    final grey = Colors.grey.shade300;
    final border = selected ? p : booked ? grey : heldByOther ? RbColors.warning : seat.forWomen ? Colors.pink : seat.forMen ? Colors.blue : Colors.grey.shade500;
    final fill = selected ? p : booked ? grey : heldByOther ? RbColors.warning.withValues(alpha: 0.3) : cs.surface;
    final bar = selected
        ? Colors.white70
        : (seat.forWomen && !booked) || (booked && seat.bookedGender == 'FEMALE')
            ? Colors.pink
            : (seat.forMen && !booked) || (booked && seat.bookedGender == 'MALE')
                ? Colors.blue
                : const Color(0xFFD5DBE3);
    final label = [
      context.tr('seat'),
      seat.number,
      if (seat.forWomen) context.tr('seat_ladies'),
      if (seat.forMen) context.tr('seat_men'),
      if (seat.position != null) seat.position!,
      booked ? context.tr('seat_booked') : selected ? context.tr('seat_selected') : Fmt.money(seat.price),
      if (seat.bookedGender == 'FEMALE') context.tr('booked_by_woman'),
      if (seat.bookedGender == 'MALE') context.tr('booked_by_man'),
    ].join(', ');
    return Semantics(
      button: true,
      selected: selected,
      label: label,
      excludeSemantics: true,
      child: Opacity(
        opacity: dim ? 0.35 : 1,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 2, vertical: 2),
          child: Column(children: [
            Expanded(
              child: InkWell(
                key: Key('seat_${seat.number}'),
                onTap: () => onTap(seat),
                borderRadius: BorderRadius.circular(9),
                child: Container(
                  width: double.infinity,
                  padding: const EdgeInsets.fromLTRB(2, 2, 2, 4),
                  decoration: BoxDecoration(color: fill, border: Border.all(color: border, width: 1.5), borderRadius: BorderRadius.circular(9)),
                  child: Column(children: [
                    Expanded(
                      child: Center(
                        child: taken
                            ? Icon(Icons.close, size: 20, color: Colors.grey.shade500)
                            : FittedBox(
                                child: Text(Fmt.money(seat.price),
                                    style: TextStyle(fontSize: 10, fontWeight: FontWeight.w600, color: selected ? cs.onPrimary : cs.onSurface)),
                              ),
                      ),
                    ),
                    Container(height: 3, decoration: BoxDecoration(color: bar, borderRadius: BorderRadius.circular(2))),
                  ]),
                ),
              ),
            ),
            const SizedBox(height: 2),
            SizedBox(
              height: 12,
              child: FittedBox(
                child: Text(booked ? context.tr('seat_sold_out') : seat.number,
                    style: TextStyle(fontSize: 9.5, color: cs.onSurfaceVariant)),
              ),
            ),
          ]),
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
    final near = SeatRules.neighbourViolations(
        {for (final p in _pax) p.seat.number: p.gender}, {for (final p in _pax) p.seat.number: p.seat.genderOnly});
    if (near.isNotEmpty) {
      final only = _pax.firstWhere((p) => p.seat.number == near.first).seat.genderOnly;
      final key = only == 'FEMALE' ? 'neighbour_rule_female' : only == 'MALE' ? 'neighbour_rule_male' : 'neighbour_rule_none';
      showInfo(context, context.tr(key, {'seats': near.join(', ')}));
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
              if (p.seat.forWomen) ...[const SizedBox(width: 8), StatusChip(context.tr('seat_ladies'))],
              if (p.seat.forMen) ...[const SizedBox(width: 8), StatusChip(context.tr('seat_men'))],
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
        ...birthdayRow(context, q),
        if (toDouble(q['loyaltyDiscount']) > 0) KeyValueRow(context.tr('loyalty_discount'), '− ${m('loyaltyDiscount')}'),
        if (toInt(q['cashbackPoints']) > 0) KeyValueRow(context.tr('cashback_points'), '${q['cashbackPoints']}'),
        ...feeRows(q),
        const Divider(),
        KeyValueRow(context.tr('total'), m('totalAmount'), bold: true),
        if (q['feeNote'] != null && toDouble(q['convenienceFee']) > 0)
          Align(alignment: Alignment.centerLeft, child: Text('${q['feeNote']}', style: Theme.of(context).textTheme.bodySmall)),
        for (final n in notes) Align(alignment: Alignment.centerLeft, child: Text('• $n', style: Theme.of(context).textTheme.bodySmall)),
      ]),
    );
  }
}

/// Birthday discount line of a quote or a booking. In English it uses the name set by Super Admin; the other languages
/// use the app's own translation (Admin > Languages > Translations can change it).
List<Widget> birthdayRow(BuildContext context, Map<String, dynamic> q) {
  final off = toDouble(q['birthdayDiscount']);
  if (off <= 0) return const [];
  final own = Localizations.localeOf(context).languageCode == 'en' ? q['birthdayLabel'] : null;
  return [KeyValueRow('${own ?? context.tr('birthday_discount')}', '− ${Fmt.money(off)}')];
}

/// Convenience fee and GST lines (Admin > Settings, BUS_FEES). Empty when the fee is off.
/// The server sends ready GST lines (taxLines: CGST, SGST or IGST on the fee and the ticket fare); an older server sends one GST amount.
/// Works for a quote and a booking (same keys).
List<Widget> feeRows(Map<String, dynamic> q) {
  final fee = toDouble(q['convenienceFee']);
  final gst = toDouble(q['feeGstAmount']);
  final feeLabel = (q['feeLabel'] as String?) ?? 'Convenience fee';
  final gstLabel = (q['gstLabel'] as String?) ?? 'GST';
  final pct = toDouble(q['feeGstPercent']);
  final taxes = q['taxLines'];
  return [
    if (fee > 0) KeyValueRow(feeLabel, Fmt.money(fee)),
    if (taxes is List)
      for (final t in taxes.whereType<Map>()) KeyValueRow('${t['label']}', Fmt.money(toDouble(t['amount'])))
    else if (gst > 0) KeyValueRow('$gstLabel ${pct == pct.roundToDouble() ? pct.toStringAsFixed(0) : pct}%', Fmt.money(gst)),
  ];
}
