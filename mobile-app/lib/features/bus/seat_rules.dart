import '../../core/models.dart';

/// One seat from GET /api/bus/trips/{id}/seats.
class BusSeat {
  BusSeat({
    required this.number,
    required this.deck,
    required this.row,
    required this.col,
    required this.type,
    required this.position,
    required this.ladiesOnly,
    required this.status,
    required this.lockedByMe,
    required this.price,
    this.bookedGender,
    this.genderOnly,
  });

  final String number;
  final String deck;
  final int row;
  final int col;
  final String type;
  final String? position;
  final bool ladiesOnly;
  final String status;
  final bool lockedByMe;
  final double price;
  final String? bookedGender;

  /// Set when the seat is next to another customer's booked seat: FEMALE or MALE only, or NONE (a woman on one side, a man on the other).
  final String? genderOnly;

  factory BusSeat.fromJson(Map<String, dynamic> j) => BusSeat(
        number: '${j['seatNumber']}',
        deck: '${j['deck'] ?? 'LOWER'}',
        row: toInt(j['row']),
        col: toInt(j['col']),
        type: '${j['seatType'] ?? 'SEATER'}',
        position: str(j['position']),
        ladiesOnly: j['ladiesOnly'] == true,
        status: '${j['status'] ?? 'AVAILABLE'}',
        lockedByMe: j['lockedByMe'] == true,
        price: toDouble(j['price']),
        bookedGender: str(j['bookedGender']),
        genderOnly: str(j['genderOnly']),
      );

  /// A seat can be chosen if it is free, or already held by this user.
  bool get selectable => genderOnly != 'NONE' && (status == 'AVAILABLE' || (status == 'LOCKED' && lockedByMe));

  /// Free seat that only a lady may take (ladies seat, or next to a lady from another booking).
  bool get forWomen => ladiesOnly || genderOnly == 'FEMALE';

  /// Free seat that only a man may take (next to a man from another booking).
  bool get forMen => !ladiesOnly && genderOnly == 'MALE';
}

enum SeatPick { added, removed, notAvailable, limitReached }

/// Seat selection rules used by the seat map (the server checks them again).
class SeatRules {
  SeatRules({this.maxSeats = 6});
  final int maxSeats;

  SeatPick toggle(Set<String> selected, BusSeat seat) {
    if (selected.contains(seat.number)) {
      selected.remove(seat.number);
      return SeatPick.removed;
    }
    if (!seat.selectable) return SeatPick.notAvailable;
    if (selected.length >= maxSeats) return SeatPick.limitReached;
    selected.add(seat.number);
    return SeatPick.added;
  }

  /// Sum of seat prices shown before the server quote.
  static double total(Iterable<BusSeat> seats, Set<String> selected) =>
      seats.where((s) => selected.contains(s.number)).fold(0.0, (a, s) => a + s.price);

  /// Next to another customer's seat a lady sits next to a lady and a man next to a man. Returns the seat numbers that break the rule.
  static List<String> neighbourViolations(Map<String, String?> genderBySeat, Map<String, String?> onlyBySeat) => [
        for (final e in genderBySeat.entries)
          if (onlyBySeat[e.key] != null && e.value != null && (onlyBySeat[e.key] == 'NONE' || onlyBySeat[e.key] != e.value)) e.key,
      ];

  /// A ladies-only seat needs a female passenger. Returns the seat numbers that break the rule.
  static List<String> ladiesViolations(Map<String, String?> genderBySeat, Map<String, bool> ladiesBySeat) => [
        for (final e in genderBySeat.entries)
          if ((ladiesBySeat[e.key] ?? false) && e.value != 'FEMALE') e.key,
      ];
}

/// How the seat map is drawn: a sleeper berth is two seat rows long when the place below it is free,
/// walkway columns are inner columns with no seat except a back-row seat, and prices are grouped for the price buttons.
class SeatGeometry {
  static int rowSpan(BusSeat s, List<BusSeat> deck) {
    if (s.type != 'SLEEPER') return 1;
    return deck.any((o) => o.col == s.col && o.row == s.row + 1) ? 1 : 2;
  }

  static List<int> walkways(List<BusSeat> deck) {
    if (deck.isEmpty) return const [];
    final cols = deck.map((s) => s.col).reduce((a, b) => a > b ? a : b) + 1;
    final lastRow = deck.map((s) => s.row).reduce((a, b) => a > b ? a : b);
    // Empty inner column, or (on a longer bus) one whose only seat is the back-row seat.
    return [
      for (var c = 1; c < cols - 1; c++)
        if (deck.where((s) => s.col == c).isEmpty ||
            (lastRow >= 2 && deck.where((s) => s.col == c).length == 1 && deck.any((s) => s.col == c && s.row == lastRow)))
          c,
    ];
  }

  /// Rows of the deck on screen, counting the second row of a berth.
  static int rows(List<BusSeat> deck) =>
      deck.isEmpty ? 0 : deck.map((s) => s.row + rowSpan(s, deck)).reduce((a, b) => a > b ? a : b);

  static int cols(List<BusSeat> deck) => deck.isEmpty ? 0 : deck.map((s) => s.col).reduce((a, b) => a > b ? a : b) + 1;

  /// Every price (rounded) with the number of seats still free at that price, cheapest first.
  static List<MapEntry<int, int>> priceGroups(List<BusSeat> seats) {
    final m = <int, int>{};
    for (final s in seats) {
      final p = s.price.round();
      m[p] = (m[p] ?? 0) + (s.selectable ? 1 : 0);
    }
    return m.entries.toList()..sort((a, b) => a.key.compareTo(b.key));
  }

  /// Lower deck first, then upper, then any other.
  static List<String> deckOrder(Iterable<BusSeat> seats) {
    final d = seats.map((s) => s.deck).toSet();
    return [
      if (d.contains('LOWER')) 'LOWER',
      if (d.contains('UPPER')) 'UPPER',
      ...d.where((x) => x != 'LOWER' && x != 'UPPER'),
    ];
  }
}
